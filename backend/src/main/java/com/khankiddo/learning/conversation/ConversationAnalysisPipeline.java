package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisRequest;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.function.Consumer;

/**
 * 对话分析编排器：分离 → 候选句合并 → 语法分析 → 短语闪卡审核 → 教育总结。
 */
@Component
@RequiredArgsConstructor
public class ConversationAnalysisPipeline {

    private final LlmModelCatalog modelCatalog;
    private final ConversationSeparationCoordinator separationCoordinator;
    private final UserSentenceMergeClient userSentenceMergeClient;
    private final UtteranceRouter utteranceRouter;
    private final ConversationGrammarStage grammarStage;
    private final ConversationAnalysisResultAssembler resultAssembler;
    private final PhraseCardReviewStage phraseCardReviewStage;
    private final EducationalSummaryStage educationalSummaryStage;

    public ConversationAnalysisResultDto run(ConversationAnalysisRequest request,
                                             String analysisId,
                                             Consumer<ConversationAnalysisProgress> onProgress) {
        boolean ownedMdc = ConversationAnalysisCallLog.putIfAbsent(analysisId);
        long start = System.currentTimeMillis();
        try {
            onProgress.accept(ConversationAnalysisProgress.of(ConversationAnalysisProgress.STATUS_START, "开始对话分析..."));
            onProgress.accept(ConversationAnalysisProgress.of(ConversationAnalysisProgress.STATUS_VALIDATING, "正在验证请求内容..."));
            validateRequest(request);

            ResolvedLlmModel selectedModel = modelCatalog.resolveOrDefault(request.getModelId());

            onProgress.accept(ConversationAnalysisProgress.of(
                    ConversationAnalysisProgress.STATUS_SEPARATING, "正在分离对话消息..."));
            ConversationSeparationCoordinator.Outcome separation = separationCoordinator.separate(
                    request.getConversationContent().trim(), onProgress);
            if (CollectionUtils.isEmpty(separation.userSentences())) {
                throw new BadRequestException("未能从字幕中分离出用户发言，无法进行分析");
            }

            List<String> userSentences = userSentenceMergeClient.merge(
                    separation.messages(),
                    separation.userSentences(),
                    selectedModel);

            UtteranceRouter.RoutedUtterances routed = utteranceRouter.route(userSentences);
            if (routed.chineseCount() > 0) {
                onProgress.accept(ConversationAnalysisProgress.of(
                        ConversationAnalysisProgress.STATUS_ANALYZING,
                        "检测到 " + routed.chineseCount() + " 句中文表达，已跳过语法分析"));
            }

            GrammarAnalysisResult grammar = grammarStage.analyze(
                    routed.englishSentences(), selectedModel, analysisId, onProgress);
            ConversationAnalysisResultAssembler.EnrichedGrammar enriched =
                    resultAssembler.enrich(grammar, routed.englishSentences());

            PhraseReviewOutcome phraseReview = phraseCardReviewStage.review(
                    routed, enriched.items(), selectedModel, onProgress);

            int userCount = userSentences.size();
            EducationalSummaryStage.Outcome summaryOutcome = educationalSummaryStage.summarize(
                    grammar,
                    userCount,
                    enriched.englishPracticeCount(),
                    routed.chineseCount(),
                    phraseReview.chineseExpressions(),
                    phraseReview.expressionPhrases(),
                    enriched.habitScoreResult().actionCards(),
                    selectedModel,
                    onProgress);

            return resultAssembler.assemble(
                    analysisId,
                    start,
                    selectedModel,
                    userCount,
                    enriched,
                    phraseReview.chineseExpressions(),
                    summaryOutcome);
        } finally {
            if (ownedMdc) {
                ConversationAnalysisCallLog.clear();
            }
        }
    }

    /**
     * 仅 Stage2：对已路由的英文句做语法分析并 sanitize。跳过 Stage1 / 中文通道 / Stage3。
     * 供 golden harness 使用。
     */
    public GrammarAnalysisResult analyzeEnglishUtterances(
            List<String> englishSentences,
            String modelId,
            Consumer<ConversationAnalysisProgress> onProgress) {
        if (CollectionUtils.isEmpty(englishSentences)) {
            return GrammarAnalysisResult.builder().build();
        }
        Consumer<ConversationAnalysisProgress> progress =
                onProgress == null ? p -> {} : onProgress;
        ResolvedLlmModel selectedModel = modelCatalog.resolveOrDefault(modelId);
        return grammarStage.analyze(englishSentences, selectedModel, null, progress);
    }

    private void validateRequest(ConversationAnalysisRequest request) {
        if (ObjectUtils.isEmpty(request)) {
            throw new BadRequestException("对话内容不能为空");
        }
        separationCoordinator.validateContent(request.getConversationContent());
    }
}
