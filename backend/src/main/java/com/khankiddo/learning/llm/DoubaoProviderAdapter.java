package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.AiLlmProperties;
import com.khankiddo.learning.config.LlmModelProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;

/**
 * 火山方舟 / 豆包协议适配器：默认关闭深度思考（thinking.type=disabled），默认支持严格 JSON Schema。
 */
@Component
@Order(100)
public class DoubaoProviderAdapter implements LlmProviderAdapter {

    private static final String PROVIDER = "doubao";
    private static final String VOLCES_HOST = "volces.com";

    private final AiLlmProperties aiLlmProperties;

    @Autowired
    public DoubaoProviderAdapter(AiLlmProperties aiLlmProperties) {
        this.aiLlmProperties = aiLlmProperties;
    }

    public DoubaoProviderAdapter() {
        this(new AiLlmProperties());
    }

    @Override
    public boolean supports(ResolvedLlmModel model) {
        if (model == null) {
            return false;
        }
        if (providerEquals(model.getProvider())) {
            return true;
        }
        LlmModelProperties.ModelConfig config = model.getConfig();
        if (config != null) {
            if (providerEquals(config.getProvider())) {
                return true;
            }
            if (containsIgnoreCase(config.getBaseUrl(), VOLCES_HOST)) {
                return true;
            }
            if (containsIgnoreCase(config.getModelName(), PROVIDER)) {
                return true;
            }
        }
        return containsIgnoreCase(model.getId(), PROVIDER);
    }

    @Override
    public String normalizeBaseUrl(String rawBaseUrl) {
        return LlmEndpointSupport.normalizeDoubaoBaseUrl(rawBaseUrl);
    }

    @Override
    public Map<String, Object> customParameters(ResolvedLlmModel model) {
        LlmThinkingMode mode = resolveThinkingMode(model);
        return switch (mode) {
            case DEFAULT, DISABLED -> aiLlmProperties.thinkingCustomParameters();
            case ENABLED -> Map.of("thinking", Map.of("type", "enabled"));
        };
    }

    @Override
    public StructuredOutputMode defaultStructuredOutputMode(
            ResolvedLlmModel model,
            StructuredOutputContract contract) {
        return StructuredOutputMode.JSON_SCHEMA_STRICT;
    }

    private static LlmThinkingMode resolveThinkingMode(ResolvedLlmModel model) {
        if (model == null
                || model.getConfig() == null
                || model.getConfig().getCapabilities() == null
                || model.getConfig().getCapabilities().getThinking() == null) {
            return LlmThinkingMode.DEFAULT;
        }
        return model.getConfig().getCapabilities().getThinking();
    }

    private static boolean providerEquals(String value) {
        return StringUtils.hasText(value) && PROVIDER.equalsIgnoreCase(value.trim());
    }

    private static boolean containsIgnoreCase(String value, String token) {
        return StringUtils.hasText(value) && value.toLowerCase(Locale.ROOT).contains(token);
    }
}
