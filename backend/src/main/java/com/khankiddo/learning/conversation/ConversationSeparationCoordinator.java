package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.ConversationMessageDto;
import com.khankiddo.learning.ai.conversation.model.SeparationResult;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.llm.ConcurrentBatchExecutor;
import com.khankiddo.learning.llm.LlmErrorClassifier;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.LlmTaskRoles;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredLlmCall;
import com.khankiddo.learning.llm.StructuredLlmInvoker;
import com.khankiddo.learning.llm.StructuredOutputContract;
import com.khankiddo.learning.conversation.ConversationTranscriptSupport.Turn;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import com.khankiddo.learning.prompt.PromptLoader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Stage 1 分离：有明确角色标签时走确定性切轮（不调用 LLM）；
 * 无标签长文本按行切批并发分离（统一走 {@link StructuredLlmInvoker} + {@link ConcurrentBatchExecutor}）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationSeparationCoordinator {

    private static final int SEPARATION_MAX_WAVES = 2;

    private final StructuredLlmInvoker structuredLlmInvoker;
    private final LlmModelCatalog modelCatalog;
    private final PromptLoader promptLoader;
    private final ConversationAnalysisProperties properties;

    public void validateContent(String rawContent) {
        if (!StringUtils.hasText(rawContent)) {
            throw new BadRequestException("对话内容不能为空");
        }
        int len = rawContent.trim().length();
        if (len < properties.getMinContentLength()) {
            throw new BadRequestException("对话内容长度需大于 " + properties.getMinContentLength() + " 个字符");
        }
        if (len > properties.getMaxContentLength()) {
            throw new BadRequestException("对话内容长度不能超过 " + properties.getMaxContentLength() + " 个字符");
        }
    }

    public Outcome separate(String rawContent, Consumer<ConversationAnalysisProgress> onProgress) {
        String content = StringUtils.hasText(rawContent) ? rawContent.trim() : "";
        Consumer<ConversationAnalysisProgress> progress = onProgress == null ? ignored -> { } : onProgress;
        List<Turn> turns = ConversationTranscriptSupport.parseTurns(content);
        if (ConversationTranscriptSupport.hasExplicitSpeakerLabels(turns)) {
            return separateDeterministic(turns, progress);
        }
        return separateWithModel(content, progress);
    }

    private Outcome separateDeterministic(List<Turn> turns, Consumer<ConversationAnalysisProgress> progress) {
        List<ConversationMessageDto> messages = new ArrayList<>();
        List<String> userSentences = new ArrayList<>();
        for (Turn turn : turns) {
            if (ConversationTranscriptSupport.isInjectedCoachPromptTurn(turn)
                    || !StringUtils.hasText(turn.text())) {
                continue;
            }
            String role = "Assistant".equalsIgnoreCase(turn.speaker()) ? "assistant" : "user";
            messages.add(ConversationMessageDto.builder()
                    .role(role)
                    .content(turn.text())
                    .build());
            if ("user".equals(role)) {
                userSentences.addAll(UserUtteranceSplitSupport.split(turn.text()));
            }
        }
        if (CollectionUtils.isEmpty(messages)) {
            throw new BadRequestException("未能从字幕中分离出有效对话");
        }
        int aiCount = countAiMessages(messages);
        emitSeparated(progress, messages.size(), messages.size() - aiCount, aiCount);
        log.info("Stage1 separation mode=deterministic, messages={}, userSentences={}",
                messages.size(), userSentences.size());
        return new Outcome(messages, userSentences, aiCount);
    }

    private Outcome separateWithModel(String content, Consumer<ConversationAnalysisProgress> progress) {
        ResolvedLlmModel model = modelCatalog.resolveForTask(LlmTaskRoles.SEPARATION);
        List<String> chunks = content.length() > properties.getSeparationBatchCharThreshold()
                ? splitByLineBudget(content, properties.getSeparationBatchTargetChars())
                : List.of(content);
        List<ConversationMessageDto> messages = chunks.size() <= 1
                ? separateSingle(chunks.isEmpty() ? content : chunks.get(0), model)
                : separateInBatches(chunks, model, progress);
        if (CollectionUtils.isEmpty(messages)) {
            throw new BadRequestException("未能从字幕中分离出有效对话");
        }
        List<String> userSentences = userContents(messages);
        int aiCount = countAiMessages(messages);
        emitSeparated(progress, messages.size(), messages.size() - aiCount, aiCount);
        return new Outcome(messages, userSentences, aiCount);
    }

    private List<ConversationMessageDto> separateSingle(String content, ResolvedLlmModel model) {
        SeparationResult result = structuredLlmInvoker.invoke(
                StructuredLlmCall.<SeparationResult>builder()
                        .stage(ConversationAnalysisCallLog.STAGE_SEPARATION)
                        .contract(StructuredOutputContract.CONVERSATION_SEPARATION)
                        .model(model)
                        .baseSystemPrompt(promptLoader.getSystemPromptConversationSeparation())
                        .userPrompt(buildUserPrompt(promptLoader.getConversationSeparationTemplate(), content))
                        .responseType(SeparationResult.class)
                        .mode(ConversationAnalysisCallLog.MODE_CHAT)
                        .build());
        return messagesOf(result);
    }

    private List<ConversationMessageDto> separateInBatches(
            List<String> chunks,
            ResolvedLlmModel model,
            Consumer<ConversationAnalysisProgress> progress) {
        int total = chunks.size();
        progress.accept(ConversationAnalysisProgress.of(
                ConversationAnalysisProgress.STATUS_SEPARATING,
                "正在分离对话（共 " + total + " 批）..."));
        String systemPrompt = promptLoader.getSystemPromptConversationSeparation();
        String template = promptLoader.getConversationSeparationTemplate();

        List<SeparationResult> ordered = ConcurrentBatchExecutor.execute(
                "stage1-separation",
                chunks,
                properties.getBatchConcurrentLimit(),
                SEPARATION_MAX_WAVES,
                error -> LlmErrorClassifier.classify(error).isBatchRetryable(),
                failure -> {
                    log.warn("Stage1 分离仍有失败批次 batchNum={}/{}",
                            failure.failedBatchNum(), failure.totalBatches(), failure.cause());
                    if (failure.cause() instanceof RuntimeException runtime) {
                        return runtime;
                    }
                    return new BadRequestException(ConversationAnalysisErrorMessages.toUserMessage(failure.cause()));
                },
                (chunk, index, batchNum, batchTotal, attempt) -> {
                    SeparationResult result = structuredLlmInvoker.invoke(
                            StructuredLlmCall.<SeparationResult>builder()
                                    .stage(ConversationAnalysisCallLog.STAGE_SEPARATION)
                                    .contract(StructuredOutputContract.CONVERSATION_SEPARATION)
                                    .model(model)
                                    .baseSystemPrompt(systemPrompt)
                                    .userPrompt(buildUserPrompt(template, chunk))
                                    .responseType(SeparationResult.class)
                                    .attempt(attempt)
                                    .batchNum(batchNum)
                                    .totalBatches(batchTotal)
                                    .mode(ConversationAnalysisCallLog.MODE_CHAT)
                                    .build());
                    if (isEmptySeparation(result) && !ConversationTranscriptSupport.looksLikePastedCoachPrompt(chunk)) {
                        log.warn("Stage1 分离批次返回空结果 batchNum={}/{}, attempt={}",
                                batchNum, batchTotal, attempt);
                        throw new BadRequestException("分离批次未返回有效对话");
                    }
                    log.info("Stage1 分离第 {}/{} 批完成 attempt={}", batchNum, batchTotal, attempt);
                    return result == null ? SeparationResult.builder().build() : result;
                });

        List<ConversationMessageDto> merged = new ArrayList<>();
        for (SeparationResult result : ordered) {
            merged.addAll(messagesOf(result));
        }
        return merged;
    }

    static String buildUserPrompt(String template, String rawContent) {
        return template + "\n\n---\nRaw subtitles:\n" + rawContent;
    }

    private static boolean isEmptySeparation(SeparationResult result) {
        return result == null || CollectionUtils.isEmpty(result.getMessages());
    }

    private static void emitSeparated(
            Consumer<ConversationAnalysisProgress> progress,
            int totalMessages,
            int userMessages,
            int aiMessages) {
        progress.accept(ConversationAnalysisProgress.builder()
                .status(ConversationAnalysisProgress.STATUS_SEPARATING)
                .message("对话分离完成")
                .messageStats(ConversationAnalysisProgress.MessageStats.builder()
                        .totalMessages(totalMessages)
                        .userMessages(userMessages)
                        .aiMessages(aiMessages)
                        .build())
                .build());
    }

    private static int countAiMessages(List<ConversationMessageDto> messages) {
        int userRoles = 0;
        for (ConversationMessageDto message : messages) {
            if (message != null && "user".equalsIgnoreCase(message.getRole())) {
                userRoles++;
            }
        }
        return messages.size() - userRoles;
    }

    private static List<String> userContents(List<ConversationMessageDto> messages) {
        List<String> sentences = new ArrayList<>();
        for (ConversationMessageDto message : messages) {
            if (message != null && "user".equalsIgnoreCase(message.getRole())) {
                sentences.addAll(UserUtteranceSplitSupport.split(message.getContent()));
            }
        }
        return sentences;
    }

    private static List<ConversationMessageDto> messagesOf(SeparationResult result) {
        if (result == null || CollectionUtils.isEmpty(result.getMessages())) {
            return List.of();
        }
        return result.getMessages();
    }

    static List<String> splitByLineBudget(String content, int targetChars) {
        int budget = Math.max(1, targetChars);
        String normalized = content == null ? "" : content.replace("\r\n", "\n");
        if (normalized.length() <= budget) {
            return List.of(normalized);
        }
        String[] lines = normalized.split("\n", -1);
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : lines) {
            int addition = current.isEmpty() ? line.length() : line.length() + 1;
            if (!current.isEmpty() && current.length() + addition > budget) {
                chunks.add(current.toString());
                current = new StringBuilder();
            }
            if (!current.isEmpty()) {
                current.append('\n');
            }
            current.append(line);
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString());
        }
        return chunks.isEmpty() ? List.of(normalized) : chunks;
    }

    public record Outcome(
            List<ConversationMessageDto> messages,
            List<String> userSentences,
            int aiCount
    ) {
    }
}
