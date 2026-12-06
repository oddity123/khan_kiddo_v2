package com.khankiddo.learning.knowledge;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 知识点字典条目。评分使用 {@code errorLevel} 与 {@code scoreProfile}，
 * 能力边界使用 {@code modelSelectable} / {@code memoryTrackable} / {@code expressionCardEligible}。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PointDefinition(
        String pointId,
        String familyId,
        PointChannel channel,
        CardKind cardKind,
        CardPolicy cardPolicy,
        HabitUnit habitUnit,
        double impactWeight,
        Double fixability,
        String errorLevel,
        String scoreProfile,
        String titleZh,
        String whyZh,
        String topTitleZh,
        String actionHintZh,
        Boolean modelSelectable,
        Boolean memoryTrackable,
        Boolean expressionCardEligible
) {
    public boolean isModelSelectable() {
        return !Boolean.FALSE.equals(modelSelectable);
    }

    public boolean isMemoryTrackable() {
        return !Boolean.FALSE.equals(memoryTrackable);
    }

    public boolean isExpressionCardEligible() {
        return Boolean.TRUE.equals(expressionCardEligible);
    }
}
