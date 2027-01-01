package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.LlmModelProperties;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;

/**
 * 阿里百炼（DashScope 兼容模式）协议适配器：
 * <ul>
 *     <li>绝不发送豆包私有 {@code thinking} 字段；仅在显式配置时发送 {@code enable_thinking}。</li>
 *     <li>未在 YAML 显式声明能力时采用安全默认值：语法分析走 {@code PROMPT_ONLY_JSON}，其余任务走 {@code JSON_OBJECT_PROMPT_SCHEMA}。</li>
 * </ul>
 */
@Component
@Order(200)
public class DashScopeProviderAdapter implements LlmProviderAdapter {

    private static final String QWEN_PROVIDER = "qwen";
    private static final String DASHSCOPE_PROVIDER = "dashscope";
    private static final String DASHSCOPE_HOST = "dashscope.aliyuncs.com";

    @Override
    public boolean supports(ResolvedLlmModel model) {
        if (model == null) {
            return false;
        }
        if (isDashScopeProvider(model.getProvider())) {
            return true;
        }
        LlmModelProperties.ModelConfig config = model.getConfig();
        if (config == null) {
            return false;
        }
        if (isDashScopeProvider(config.getProvider())) {
            return true;
        }
        return StringUtils.hasText(config.getBaseUrl())
                && config.getBaseUrl().toLowerCase(Locale.ROOT).contains(DASHSCOPE_HOST);
    }

    @Override
    public String normalizeBaseUrl(String rawBaseUrl) {
        return LlmEndpointSupport.normalizeDashScopeBaseUrl(rawBaseUrl);
    }

    @Override
    public Map<String, Object> customParameters(ResolvedLlmModel model) {
        LlmThinkingMode mode = resolveThinkingMode(model);
        return switch (mode) {
            case DEFAULT -> Map.of();
            case DISABLED -> Map.of("enable_thinking", false);
            case ENABLED -> Map.of("enable_thinking", true);
        };
    }

    @Override
    public StructuredOutputMode defaultStructuredOutputMode(
            ResolvedLlmModel model,
            StructuredOutputContract contract) {
        if (contract != null
                && StructuredOutputContract.GRAMMAR_ANALYSIS.taskId().equals(contract.taskId())) {
            return StructuredOutputMode.PROMPT_ONLY_JSON;
        }
        return StructuredOutputMode.JSON_OBJECT_PROMPT_SCHEMA;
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

    private static boolean isDashScopeProvider(String value) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        String normalized = value.trim();
        return QWEN_PROVIDER.equalsIgnoreCase(normalized)
                || DASHSCOPE_PROVIDER.equalsIgnoreCase(normalized);
    }
}
