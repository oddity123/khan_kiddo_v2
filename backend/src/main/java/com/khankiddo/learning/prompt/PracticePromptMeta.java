package com.khankiddo.learning.prompt;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;

/**
 * 练习提示词末尾的结构化标记载荷。{@code type} 固定为 {@code practice_prompt}，其余字段可选。
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonPropertyOrder({"type", "memoryIds", "cardIds", "pointIds"})
public record PracticePromptMeta(
        String type,
        List<Long> memoryIds,
        List<String> cardIds,
        List<String> pointIds
) {
    public static final String TYPE = "practice_prompt";

    public static PracticePromptMeta minimal() {
        return new PracticePromptMeta(TYPE, null, null, null);
    }
}
