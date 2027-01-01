package com.khankiddo.learning.llm;

import dev.langchain4j.model.chat.request.ResponseFormat;
import lombok.Builder;
import lombok.Value;

/**
 * 经协商后的结构化输出模型构建规格。
 */
@Value
@Builder
public class StructuredModelSpec {

    StructuredOutputMode mode;
    String cacheSuffix;
    ResponseFormat responseFormat;
    boolean strictJsonSchema;
    boolean omitMaxTokens;
}
