package com.khankiddo.learning.conversation;

import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 短表达积累候选判定：{@code expressionCardEligible == true} + 实质 suggestion / 可用 point 片段。
 */
@Component
@RequiredArgsConstructor
public class NaturalExpressionCriteria {

    private final PointDictionary pointDictionary;

    public boolean isEligible(
            String pointId,
            String originalSentence,
            String suggestion,
            String errorPoint) {
        if (!StringUtils.hasText(pointId)) {
            return false;
        }
        var definition = pointDictionary.resolveOrFallback(pointId);
        if (!definition.isExpressionCardEligible()) {
            return false;
        }
        return hasUsablePoint(errorPoint)
                || hasSubstantiveSuggestion(originalSentence, suggestion);
    }

    private static boolean hasUsablePoint(String errorPoint) {
        ErrorPointSpanSupport.Span span = ErrorPointSpanSupport.parse(errorPoint);
        if (span == null) {
            return false;
        }
        return TextSupport.hasSubstantiveDiff(span.wrong(), span.correct());
    }

    private static boolean hasSubstantiveSuggestion(String original, String suggestion) {
        if (!StringUtils.hasText(suggestion)) {
            return false;
        }
        return TextSupport.hasSubstantiveDiff(original, suggestion);
    }
}
