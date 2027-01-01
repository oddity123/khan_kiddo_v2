package com.khankiddo.learning.llm;

import java.util.Map;

/**
 * 厂商协议适配器：隔离各家 OpenAI 兼容端点的默认地址、私有请求参数、默认结构化输出档位与异常分类。
 */
public interface LlmProviderAdapter {

    boolean supports(ResolvedLlmModel model);

    String normalizeBaseUrl(String rawBaseUrl);

    Map<String, Object> customParameters(ResolvedLlmModel model);

    StructuredOutputMode defaultStructuredOutputMode(
            ResolvedLlmModel model,
            StructuredOutputContract contract);

    default LlmErrorCategory classifyError(Throwable error) {
        return LlmErrorClassifier.classify(error);
    }
}
