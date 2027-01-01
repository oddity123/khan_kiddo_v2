package com.khankiddo.learning.llm;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 标准 OpenAI 兼容端点兜底适配器：不注入任何厂商私有参数，默认使用严格 JSON Schema。
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class DefaultOpenAiCompatibleAdapter implements LlmProviderAdapter {

    @Override
    public boolean supports(ResolvedLlmModel model) {
        return true;
    }

    @Override
    public String normalizeBaseUrl(String rawBaseUrl) {
        return LlmEndpointSupport.requireNormalizedBaseUrl(rawBaseUrl);
    }

    @Override
    public Map<String, Object> customParameters(ResolvedLlmModel model) {
        return Map.of();
    }

    @Override
    public StructuredOutputMode defaultStructuredOutputMode(
            ResolvedLlmModel model,
            StructuredOutputContract contract) {
        return StructuredOutputMode.JSON_SCHEMA_STRICT;
    }
}
