package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.llm.ConcurrentBatchExecutor;
import com.khankiddo.learning.llm.LlmErrorClassifier;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 用户句数超过阈值时，按 {@link ConversationAnalysisProperties#getBatchSize()} 均分切批并发分析。
 * 分批一律非流式（chat），并发与重试预算由 {@link ConcurrentBatchExecutor} 统一管控。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationBatchGrammarAnalyzer {

    private static final int GRAMMAR_CHAT_MAX_ATTEMPTS =
            ConversationAnalysisTimeoutBudget.GRAMMAR_CHAT_MAX_ATTEMPTS;

    private final ConversationGrammarAnalysisHelper grammarAnalysisHelper;
    private final GrammarAnalysisUserPromptBuilder userPromptBuilder;
    private final ConversationAnalysisProperties properties;

    public GrammarAnalysisResult analyzeInBatches(
            List<String> userSentences,
            String systemPrompt,
            ResolvedLlmModel model,
            Consumer<ConversationAnalysisProgress> onProgress) {
        return analyzeInBatches(userSentences, systemPrompt, model, null, onProgress);
    }

    public GrammarAnalysisResult analyzeInBatches(
            List<String> userSentences,
            String systemPrompt,
            ResolvedLlmModel model,
            String analysisId,
            Consumer<ConversationAnalysisProgress> onProgress) {

        if (CollectionUtils.isEmpty(userSentences)) {
            return GrammarAnalysisResult.builder().build();
        }

        List<List<String>> batches = splitBatches(userSentences, properties.getBatchSize());
        int totalBatches = batches.size();

        onProgress.accept(ConversationAnalysisProgress.builder()
                .status(ConversationAnalysisProgress.STATUS_ANALYZING)
                .message("正在分析（共 " + totalBatches + " 批）...")
                .build());

        Consumer<ConversationAnalysisProgress> batchProgress =
                ConversationAnalysisProgressRelay.synchronizedBatchLevelSink(onProgress);
        AtomicInteger completedCount = new AtomicInteger(0);

        List<GrammarAnalysisResult> orderedResults = ConcurrentBatchExecutor.execute(
                "stage2-grammar",
                batches,
                properties.getBatchConcurrentLimit(),
                GRAMMAR_CHAT_MAX_ATTEMPTS,
                error -> LlmErrorClassifier.classify(error).isBatchRetryable(),
                failure -> {
                    log.warn("分批语法分析仍有失败批次 analysisId={}, batchNum={}/{}",
                            analysisId, failure.failedBatchNum(), failure.totalBatches(), failure.cause());
                    return toBatchFailure(failure.cause());
                },
                (batchSentences, index, batchNum, total, attempt) -> {
                    log.info("分批语法分析开始 analysisId={}, batchNum={}/{}, attempt={}, sentences={}",
                            analysisId, batchNum, total, attempt, batchSentences.size());
                    String userPrompt = userPromptBuilder.buildFromUserSentences(batchSentences);
                    GrammarAnalysisResult result = GrammarSentenceRebinder.rebind(
                            grammarAnalysisHelper.analyzeGrammar(
                                    systemPrompt, userPrompt, model, batchNum, total, batchProgress),
                            batchSentences);
                    int done = completedCount.incrementAndGet();
                    batchProgress.accept(ConversationAnalysisProgress.builder()
                            .status(ConversationAnalysisProgress.STATUS_ANALYZING)
                            .message("已完成 " + done + "/" + total + " 批")
                            .build());
                    log.info("分批语法分析第 {}/{} 批完成 analysisId={}, attempt={}, 本批 {} 句",
                            batchNum, total, analysisId, attempt, batchSentences.size());
                    return result;
                });

        return mergeResults(orderedResults);
    }

    private static BadRequestException toBatchFailure(Throwable cause) {
        if (cause instanceof BadRequestException badRequest) {
            String userMessage = ConversationAnalysisErrorMessages.toUserMessage(badRequest);
            if (badRequest.getMessage() != null && badRequest.getMessage().equals(userMessage)) {
                return badRequest;
            }
            return new BadRequestException(userMessage);
        }
        return new BadRequestException(ConversationAnalysisErrorMessages.toUserMessage(cause));
    }

    static List<List<String>> splitBatches(List<String> userSentences, int batchSize) {
        if (CollectionUtils.isEmpty(userSentences) || batchSize <= 0) {
            return List.of();
        }
        List<List<String>> batches = new ArrayList<>();
        for (int i = 0; i < userSentences.size(); i += batchSize) {
            batches.add(userSentences.subList(i, Math.min(i + batchSize, userSentences.size())));
        }
        return batches;
    }

    static GrammarAnalysisResult mergeResults(List<GrammarAnalysisResult> orderedResults) {
        List<GrammarSentenceItemDto> mergedItems = new ArrayList<>();
        if (!CollectionUtils.isEmpty(orderedResults)) {
            for (GrammarAnalysisResult result : orderedResults) {
                if (result != null && !CollectionUtils.isEmpty(result.getItems())) {
                    mergedItems.addAll(result.getItems());
                }
            }
        }
        return GrammarAnalysisResult.builder().items(mergedItems).build();
    }
}
