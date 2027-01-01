package com.khankiddo.learning.conversation;

import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Stage 2.5 短语闪卡审核门面：在 Java 侧筛选 NATURAL 表达候选、上报进度并委托 {@link PhraseCardReviewClient}。
 */
@Component
@RequiredArgsConstructor
public class PhraseCardReviewStage {

    private final PhraseCardReviewClient phraseCardReviewClient;
    private final NaturalExpressionCriteria naturalExpressionCriteria;

    public PhraseReviewOutcome review(
            UtteranceRouter.RoutedUtterances routed,
            List<AnalysisItemDto> items,
            ResolvedLlmModel model,
            Consumer<ConversationAnalysisProgress> onProgress) {
        List<UtteranceRouter.RoutedChineseSentence> chineseSentences =
                ObjectUtils.isEmpty(routed) || CollectionUtils.isEmpty(routed.chineseSentences())
                        ? List.of()
                        : routed.chineseSentences();
        List<ExpressionReviewCandidate> expressionCandidates = collectNaturalExpressionCandidates(items);
        if (CollectionUtils.isEmpty(chineseSentences) && CollectionUtils.isEmpty(expressionCandidates)) {
            return PhraseReviewOutcome.empty();
        }
        Consumer<ConversationAnalysisProgress> progress =
                onProgress == null ? p -> {} : onProgress;
        progress.accept(ConversationAnalysisProgress.of(
                ConversationAnalysisProgress.STATUS_ANALYZING,
                "正在生成短语闪卡（中文词汇 + 地道表达）..."));
        return phraseCardReviewClient.review(chineseSentences, expressionCandidates, model);
    }

    /**
     * 模外过滤：仅 NATURAL 且有实质 suggestion/point 的错误进入 Phrase Review。
     */
    List<ExpressionReviewCandidate> collectNaturalExpressionCandidates(List<AnalysisItemDto> items) {
        if (CollectionUtils.isEmpty(items)) {
            return List.of();
        }
        List<ExpressionReviewCandidate> candidates = new ArrayList<>();
        for (AnalysisItemDto item : items) {
            if (ObjectUtils.isEmpty(item) || CollectionUtils.isEmpty(item.getErrors())) {
                continue;
            }
            for (AnalysisErrorDto error : item.getErrors()) {
                if (ObjectUtils.isEmpty(error) || !naturalExpressionCriteria.isEligible(
                        error.getPointId(),
                        item.getOriginalSentence(),
                        item.getSuggestion(),
                        error.getPoint())) {
                    continue;
                }
                candidates.add(new ExpressionReviewCandidate(
                        item.getSentenceId(),
                        item.getOriginalSentence(),
                        item.getSuggestion(),
                        error.getPoint(),
                        error.getPointId()));
            }
        }
        return candidates;
    }
}
