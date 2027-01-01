package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredLlmCall;
import com.khankiddo.learning.llm.StructuredLlmInvoker;
import com.khankiddo.learning.llm.StructuredLlmOutputException;
import com.khankiddo.learning.llm.StructuredOutputContract;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.function.Consumer;

/**
 * Stage 2 主分析：通过 {@link StructuredLlmInvoker} 非流式调用语法 JSON，并控制格式解析重试。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationGrammarAnalysisHelper {

    private static final int GRAMMAR_CHAT_MAX_ATTEMPTS =
            ConversationAnalysisTimeoutBudget.GRAMMAR_CHAT_MAX_ATTEMPTS;

    private final StructuredLlmInvoker structuredLlmInvoker;

    public GrammarAnalysisResult analyzeGrammar(
            String systemPrompt,
            String userPrompt,
            ResolvedLlmModel model,
            Consumer<ConversationAnalysisProgress> onProgress) {
        return analyzeGrammar(systemPrompt, userPrompt, model, 0, 0, onProgress);
    }

    public GrammarAnalysisResult analyzeGrammar(
            String systemPrompt,
            String userPrompt,
            ResolvedLlmModel model,
            int batchNum,
            int totalBatches,
            Consumer<ConversationAnalysisProgress> onProgress) {

        boolean batched = totalBatches > 1;
        Consumer<ConversationAnalysisProgress> progressSink = batched
                ? progress -> onProgress.accept(withBatchPrefix(progress, batchNum, totalBatches))
                : onProgress;

        String startMessage = batched
                ? String.format("正在分析第 %d 批（共 %d 批）...", batchNum, totalBatches)
                : "正在分析用户英文表达...";

        progressSink.accept(ConversationAnalysisProgress.builder()
                .status(ConversationAnalysisProgress.STATUS_ANALYZING)
                .message(startMessage)
                .build());

        // 分批模式由外层 ConcurrentBatchExecutor 统一持有重试预算，避免 2x2 叠乘
        int maxAttempts = batched ? 1 : GRAMMAR_CHAT_MAX_ATTEMPTS;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return structuredLlmInvoker.invoke(StructuredLlmCall.<GrammarAnalysisResult>builder()
                        .stage(ConversationAnalysisCallLog.STAGE_GRAMMAR)
                        .contract(StructuredOutputContract.GRAMMAR_ANALYSIS)
                        .model(model)
                        .baseSystemPrompt(systemPrompt)
                        .userPrompt(userPrompt)
                        .responseType(GrammarAnalysisResult.class)
                        .attempt(attempt)
                        .batchNum(batchNum)
                        .totalBatches(totalBatches)
                        .mode(ConversationAnalysisCallLog.MODE_CHAT)
                        .build());
            } catch (StructuredLlmOutputException ex) {
                if (ex.getKind() == StructuredLlmOutputException.Kind.EMPTY_RESPONSE) {
                    throw new BadRequestException("AI 未返回分析结果", ex);
                }
                if (ex.getKind() == StructuredLlmOutputException.Kind.TRUNCATED) {
                    throw new BadRequestException("AI 分析结果被截断，请减少单次分析句数或稍后重试", ex);
                }
                // INVALID_JSON：非分批模式允许有限重试；分批模式保留 cause 交给外层波次决定
                if (attempt >= maxAttempts) {
                    throw new BadRequestException("AI 分析结果格式无效，请重试", ex);
                }
                log.warn("语法分析 JSON 解析失败，准备重试 ({}/{}): finishReason={}, length={}",
                        attempt, maxAttempts, ex.getFinishReason(), ex.getRawLength());
            }
        }
        throw new BadRequestException("AI 分析结果格式无效，请重试");
    }

    private static ConversationAnalysisProgress withBatchPrefix(
            ConversationAnalysisProgress progress,
            int batchNum,
            int totalBatches) {

        String tag = "[" + batchNum + "/" + totalBatches + "] ";
        return ConversationAnalysisProgress.builder()
                .status(progress.getStatus())
                .message(prefixIfHasText(progress.getMessage(), tag))
                .result(progress.getResult())
                .errorMessage(progress.getErrorMessage())
                .messageStats(progress.getMessageStats())
                .build();
    }

    private static String prefixIfHasText(String value, String prefix) {
        if (!StringUtils.hasText(value)) {
            return value;
        }
        if (value.startsWith(prefix)) {
            return value;
        }
        return prefix + value;
    }
}
