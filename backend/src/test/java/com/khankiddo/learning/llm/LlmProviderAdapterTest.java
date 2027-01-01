package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.LlmModelProperties;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.InternalServerException;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmProviderAdapterTest {

    private final DoubaoProviderAdapter doubaoAdapter = new DoubaoProviderAdapter();
    private final DashScopeProviderAdapter dashScopeAdapter = new DashScopeProviderAdapter();
    private final DefaultOpenAiCompatibleAdapter defaultAdapter = new DefaultOpenAiCompatibleAdapter();

    @Test
    void doubaoAdapter_matchesProviderOrVolcesHostAndTranslatesThinking() {
        ResolvedLlmModel byProvider = model("doubao-seed", "doubao", "doubao-seed-2-1", null, LlmThinkingMode.DEFAULT);
        ResolvedLlmModel byHost = model("custom", "other", "my-ep", "https://ark.cn-beijing.volces.com/api/v3", LlmThinkingMode.DISABLED);
        ResolvedLlmModel enabled = model("doubao-think", "doubao", "doubao-seed-2-1", null, LlmThinkingMode.ENABLED);

        assertThat(doubaoAdapter.supports(byProvider)).isTrue();
        assertThat(doubaoAdapter.supports(byHost)).isTrue();
        assertThat(doubaoAdapter.normalizeBaseUrl("  ")).isEqualTo(LlmEndpointSupport.DEFAULT_DOUBAO_BASE_URL);
        assertThat(doubaoAdapter.customParameters(byProvider))
                .containsEntry("thinking", java.util.Map.of("type", "disabled"));
        assertThat(doubaoAdapter.customParameters(byHost))
                .containsEntry("thinking", java.util.Map.of("type", "disabled"));
        assertThat(doubaoAdapter.customParameters(enabled))
                .containsEntry("thinking", java.util.Map.of("type", "enabled"));
        assertThat(doubaoAdapter.defaultStructuredOutputMode(byProvider, StructuredOutputContract.GRAMMAR_ANALYSIS))
                .isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
    }

    @Test
    void dashScopeAdapter_neverSendsDoubaoThinkingParam() {
        ResolvedLlmModel defaultModel = model(
                "deepseek-v4.1-flash-1017",
                "qwen",
                "deepseek-v4.1-flash-1017",
                "https://dashscope.aliyuncs.com/compatible-mode/v1",
                LlmThinkingMode.DEFAULT);
        ResolvedLlmModel byHost = model(
                "custom-ds",
                "other",
                "qwen-plus",
                "https://dashscope.aliyuncs.com/compatible-mode/v1/",
                LlmThinkingMode.DISABLED);
        ResolvedLlmModel enabled = model(
                "qwen-think",
                "dashscope",
                "qwen3.8-max",
                null,
                LlmThinkingMode.ENABLED);

        assertThat(dashScopeAdapter.supports(defaultModel)).isTrue();
        assertThat(dashScopeAdapter.supports(byHost)).isTrue();
        assertThat(dashScopeAdapter.supports(enabled)).isTrue();
        assertThat(dashScopeAdapter.normalizeBaseUrl(null)).isEqualTo(LlmEndpointSupport.DEFAULT_DASHSCOPE_BASE_URL);

        assertThat(dashScopeAdapter.customParameters(defaultModel)).isEmpty();
        assertThat(dashScopeAdapter.customParameters(defaultModel)).doesNotContainKey("thinking");
        assertThat(dashScopeAdapter.customParameters(byHost))
                .containsEntry("enable_thinking", false)
                .doesNotContainKey("thinking");
        assertThat(dashScopeAdapter.customParameters(enabled))
                .containsEntry("enable_thinking", true)
                .doesNotContainKey("thinking");

        assertThat(dashScopeAdapter.defaultStructuredOutputMode(defaultModel, StructuredOutputContract.GRAMMAR_ANALYSIS))
                .isEqualTo(StructuredOutputMode.PROMPT_ONLY_JSON);
        assertThat(dashScopeAdapter.defaultStructuredOutputMode(defaultModel, StructuredOutputContract.PHRASE_CARD_REVIEW))
                .isEqualTo(StructuredOutputMode.JSON_OBJECT_PROMPT_SCHEMA);
    }

    @Test
    void registry_resolvesDoubaoDashScopeAndFallbackAdapter() {
        LlmProviderAdapterRegistry registry = LlmProviderAdapterRegistry.defaultRegistry();

        assertThat(registry.resolve(model("d", "doubao", "doubao-seed", null, LlmThinkingMode.DEFAULT)))
                .isInstanceOf(DoubaoProviderAdapter.class);
        assertThat(registry.resolve(model("q", "qwen", "qwen3.8-max", null, LlmThinkingMode.DEFAULT)))
                .isInstanceOf(DashScopeProviderAdapter.class);
        ResolvedLlmModel unknown = model("o", "openai", "gpt-5", "https://api.openai.com/v1", LlmThinkingMode.DEFAULT);
        LlmProviderAdapter fallback = registry.resolve(unknown);
        assertThat(fallback).isInstanceOf(DefaultOpenAiCompatibleAdapter.class);
        assertThat(fallback.customParameters(unknown)).isEmpty();
        assertThat(defaultAdapter.defaultStructuredOutputMode(unknown, StructuredOutputContract.GRAMMAR_ANALYSIS))
                .isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
        assertThat(defaultAdapter.normalizeBaseUrl("  https://api.openai.com/v1/  "))
                .isEqualTo("https://api.openai.com/v1");
        assertThatThrownBy(() -> defaultAdapter.normalizeBaseUrl(null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> defaultAdapter.normalizeBaseUrl("   "))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void errorClassifier_mapsVendorAndOutputExceptions() {
        assertThat(LlmErrorClassifier.classify(new RateLimitException("429")))
                .isEqualTo(LlmErrorCategory.RATE_LIMITED)
                .satisfies(c -> assertThat(c.isTransportRetryable()).isTrue());
        assertThat(LlmErrorClassifier.classify(new RuntimeException(new SocketTimeoutException("read timeout"))))
                .isEqualTo(LlmErrorCategory.TIMEOUT)
                .satisfies(c -> assertThat(c.isTransportRetryable()).isTrue());
        assertThat(LlmErrorClassifier.classify(new InternalServerException("500")))
                .isEqualTo(LlmErrorCategory.TRANSIENT_SERVER)
                .satisfies(c -> assertThat(c.isTransportRetryable()).isTrue());
        assertThat(LlmErrorClassifier.classify(new IOException("connection reset")))
                .isEqualTo(LlmErrorCategory.TRANSIENT_SERVER);
        assertThat(LlmErrorClassifier.classify(new AuthenticationException("401")))
                .isEqualTo(LlmErrorCategory.AUTH_OR_FORBIDDEN)
                .satisfies(c -> assertThat(c.isTransportRetryable()).isFalse());
        assertThat(LlmErrorClassifier.classify(new InvalidRequestException("400")))
                .isEqualTo(LlmErrorCategory.BAD_REQUEST)
                .satisfies(c -> assertThat(c.isTransportRetryable()).isFalse());
        assertThat(LlmErrorClassifier.classify(new HttpException(429, "too many")))
                .isEqualTo(LlmErrorCategory.RATE_LIMITED);
        assertThat(LlmErrorClassifier.classify(new HttpException(503, "unavailable")))
                .isEqualTo(LlmErrorCategory.TRANSIENT_SERVER);
        assertThat(LlmErrorClassifier.classify(StructuredLlmOutputException.truncated(FinishReason.LENGTH, 100)))
                .isEqualTo(LlmErrorCategory.OUTPUT_TRUNCATED)
                .satisfies(c -> assertThat(c.isTransportRetryable()).isFalse());
        assertThat(LlmErrorClassifier.classify(StructuredLlmOutputException.invalidJson(FinishReason.STOP, 10, null)))
                .isEqualTo(LlmErrorCategory.OUTPUT_INVALID)
                .satisfies(c -> assertThat(c.isTransportRetryable()).isFalse());
    }

    private static ResolvedLlmModel model(
            String id,
            String provider,
            String modelName,
            String baseUrl,
            LlmThinkingMode thinkingMode) {
        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setId(id);
        config.setProvider(provider);
        config.setModelName(modelName);
        config.setBaseUrl(baseUrl);
        config.getCapabilities().setThinking(thinkingMode);
        return ResolvedLlmModel.builder()
                .id(id)
                .displayName(id)
                .provider(provider)
                .config(config)
                .build();
    }
}
