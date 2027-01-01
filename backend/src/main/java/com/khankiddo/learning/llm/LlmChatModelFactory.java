package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.LlmModelProperties;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.spring.restclient.SpringRestClientBuilder;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LlmChatModelFactory {

    private static final Duration FALLBACK_CHAT_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration FALLBACK_CONNECT_TIMEOUT = Duration.ofSeconds(30);

    private final LlmModelProperties llmModelProperties;
    private final LlmModelCatalog modelCatalog;
    private final LlmProviderAdapterRegistry providerAdapterRegistry;
    private final StructuredOutputNegotiator structuredOutputNegotiator;

    public LlmChatModelFactory(
            LlmModelProperties llmModelProperties,
            LlmModelCatalog modelCatalog,
            LlmProviderAdapterRegistry providerAdapterRegistry,
            StructuredOutputNegotiator structuredOutputNegotiator) {
        this.llmModelProperties = llmModelProperties;
        this.modelCatalog = modelCatalog;
        this.providerAdapterRegistry = providerAdapterRegistry;
        this.structuredOutputNegotiator = structuredOutputNegotiator;
    }

    private final Map<String, ChatModel> chatCache = new ConcurrentHashMap<>();

    public ChatModel chat(ResolvedLlmModel model) {
        LlmProviderAdapter adapter = providerAdapterRegistry.resolve(model);
        String cacheKey = cacheKey(model, adapter);
        return chatCache.computeIfAbsent(cacheKey, key -> buildChatModel(model, adapter, null));
    }

    /**
     * 结构化输出 ChatModel：按契约、模型能力与厂商适配器协商 response_format / strict / max_tokens / customParameters。
     */
    public ChatModel chat(ResolvedLlmModel model, StructuredOutputContract contract) {
        LlmProviderAdapter adapter = providerAdapterRegistry.resolve(model);
        StructuredModelSpec spec = structuredOutputNegotiator.buildSpec(model, contract);
        String cacheKey = cacheKey(model, adapter) + spec.getCacheSuffix() + "|chat";
        return chatCache.computeIfAbsent(cacheKey, key -> buildChatModel(model, adapter, spec));
    }

    private String cacheKey(ResolvedLlmModel model, LlmProviderAdapter adapter) {
        LlmModelProperties.ModelConfig c = model.getConfig();
        Map<String, Object> customParameters = adapter.customParameters(model);
        Duration timeout = resolveChatTimeout(c);
        int maxRetries = resolveMaxRetries();
        return model.getId() + "|"
                + c.getModelName() + "|"
                + adapter.normalizeBaseUrl(c.getBaseUrl()) + "|"
                + c.getTemperature() + "|"
                + c.getMaxTokens() + "|"
                + timeout + "|"
                + maxRetries + "|"
                + (CollectionUtils.isEmpty(customParameters) ? "" : customParameters.toString());
    }

    private ChatModel buildChatModel(
            ResolvedLlmModel model,
            LlmProviderAdapter adapter,
            StructuredModelSpec spec) {
        LlmModelProperties.ModelConfig config = model.getConfig();
        Duration timeout = resolveChatTimeout(config);
        HttpClientBuilder clientBuilder = createHttpClientBuilder(timeout);
        OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
                .httpClientBuilder(clientBuilder)
                .baseUrl(adapter.normalizeBaseUrl(config.getBaseUrl()))
                .apiKey(modelCatalog.resolveApiKey(config))
                .modelName(config.getModelName())
                .temperature(config.getTemperature())
                .timeout(timeout)
                .maxRetries(resolveMaxRetries())
                .logRequests(llmModelProperties.isLogRequests())
                .logResponses(llmModelProperties.isLogResponses());
        Map<String, Object> customParameters = adapter.customParameters(model);
        if (!CollectionUtils.isEmpty(customParameters)) {
            builder.customParameters(customParameters);
        }
        applySpec(builder, config, spec);
        return builder.build();
    }

    private void applySpec(
            OpenAiChatModel.OpenAiChatModelBuilder builder,
            LlmModelProperties.ModelConfig config,
            StructuredModelSpec spec) {
        if (spec == null) {
            if (config.getMaxTokens() != null) {
                builder.maxTokens(config.getMaxTokens());
            }
            return;
        }
        if (!spec.isOmitMaxTokens() && config.getMaxTokens() != null) {
            builder.maxTokens(config.getMaxTokens());
        }
        if (spec.getResponseFormat() != null) {
            builder.responseFormat(spec.getResponseFormat())
                    .strictJsonSchema(spec.isStrictJsonSchema());
        }
    }

    private Duration resolveChatTimeout(LlmModelProperties.ModelConfig config) {
        if (config.getTimeout() != null) {
            return config.getTimeout();
        }
        return llmModelProperties.getChatTimeout() != null
                ? llmModelProperties.getChatTimeout()
                : FALLBACK_CHAT_TIMEOUT;
    }

    private Duration resolveConnectTimeout() {
        return llmModelProperties.getConnectTimeout() != null
                ? llmModelProperties.getConnectTimeout()
                : FALLBACK_CONNECT_TIMEOUT;
    }

    private int resolveMaxRetries() {
        return Math.max(0, llmModelProperties.getMaxRetries());
    }

    private HttpClientBuilder createHttpClientBuilder(Duration timeout) {
        return new SpringRestClientBuilder()
                .connectTimeout(resolveConnectTimeout())
                .readTimeout(timeout);
    }
}
