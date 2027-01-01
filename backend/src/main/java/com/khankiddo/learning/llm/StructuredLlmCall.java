package com.khankiddo.learning.llm;

import lombok.Builder;
import lombok.Value;

/**
 * 单次结构化 LLM 调用请求描述。
 */
@Value
@Builder
public class StructuredLlmCall<T> {

    String stage;
    StructuredOutputContract contract;
    ResolvedLlmModel model;
    String baseSystemPrompt;
    String userPrompt;
    Class<T> responseType;
    @Builder.Default
    int attempt = 1;
    @Builder.Default
    int batchNum = 0;
    @Builder.Default
    int totalBatches = 0;
    String mode;
}
