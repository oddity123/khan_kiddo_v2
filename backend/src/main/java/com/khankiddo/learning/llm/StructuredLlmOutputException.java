package com.khankiddo.learning.llm;

import dev.langchain4j.model.output.FinishReason;
import lombok.Getter;

/**
 * 结构化 LLM 输出解析/完备性异常：区分空返回、长度截断与 JSON 解析失败。
 */
@Getter
public class StructuredLlmOutputException extends RuntimeException {

    public enum Kind {
        EMPTY_RESPONSE,
        TRUNCATED,
        INVALID_JSON
    }

    private final Kind kind;
    private final FinishReason finishReason;
    private final int rawLength;

    private StructuredLlmOutputException(
            String message,
            Kind kind,
            FinishReason finishReason,
            int rawLength,
            Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.finishReason = finishReason;
        this.rawLength = rawLength;
    }

    public static StructuredLlmOutputException empty(FinishReason finishReason) {
        return new StructuredLlmOutputException("LLM 返回空内容", Kind.EMPTY_RESPONSE, finishReason, 0, null);
    }

    public static StructuredLlmOutputException truncated(FinishReason finishReason, int rawLength) {
        return new StructuredLlmOutputException(
                "LLM 输出因长度上限被截断", Kind.TRUNCATED, finishReason, rawLength, null);
    }

    public static StructuredLlmOutputException invalidJson(
            FinishReason finishReason,
            int rawLength,
            Throwable cause) {
        return new StructuredLlmOutputException(
                "LLM 输出 JSON 解析失败", Kind.INVALID_JSON, finishReason, rawLength, cause);
    }
}
