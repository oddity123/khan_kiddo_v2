package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.prompt.PromptLoader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.function.Consumer;

/**
 * Stage 2 语法分析门面：按阈值分流单次/分批分析、重绑原句并执行确定性清洗。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationGrammarStage {

    private final PromptLoader promptLoader;
    private final GrammarAnalysisUserPromptBuilder grammarUserPromptBuilder;
    private final ConversationGrammarAnalysisHelper grammarAnalysisHelper;
    private final ConversationBatchGrammarAnalyzer batchAnalyzer;
    private final GrammarAnalysisSanitizer grammarAnalysisSanitizer;
    private final ConversationAnalysisProperties properties;

    public GrammarAnalysisResult analyze(
            List<String> englishSentences,
            ResolvedLlmModel model,
            String analysisId,
            Consumer<ConversationAnalysisProgress> onProgress) {
        Consumer<ConversationAnalysisProgress> progress =
                onProgress == null ? p -> {} : onProgress;
        if (CollectionUtils.isEmpty(englishSentences)) {
            progress.accept(ConversationAnalysisProgress.of(
                    ConversationAnalysisProgress.STATUS_PARSING, "无纯英文句，跳过语法分析"));
            return GrammarAnalysisResult.builder().build();
        }

        String systemPrompt = promptLoader.getSystemPromptConversationAnalysis();
        GrammarAnalysisResult grammar;
        if (englishSentences.size() > properties.getBatchThreshold()) {
            log.info("Stage2 grammar analysis mode=chat (batched), analysisId={}, sentences={}, batchSize={}",
                    analysisId, englishSentences.size(), properties.getBatchSize());
            grammar = batchAnalyzer.analyzeInBatches(
                    englishSentences, systemPrompt, model, analysisId, progress);
        } else {
            log.info("Stage2 grammar analysis mode=chat, sentences={}", englishSentences.size());
            String userPrompt = grammarUserPromptBuilder.buildFromUserSentences(englishSentences);
            grammar = GrammarSentenceRebinder.rebind(
                    grammarAnalysisHelper.analyzeGrammar(systemPrompt, userPrompt, model, progress),
                    englishSentences);
        }
        if (ObjectUtils.isEmpty(grammar)) {
            grammar = GrammarAnalysisResult.builder().build();
        }

        progress.accept(ConversationAnalysisProgress.of(
                ConversationAnalysisProgress.STATUS_PARSING, "AI 分析成功，正在解析结果..."));
        GrammarAnalysisResult sanitized = grammarAnalysisSanitizer.sanitize(grammar);
        return ObjectUtils.isEmpty(sanitized) ? GrammarAnalysisResult.builder().build() : sanitized;
    }
}
