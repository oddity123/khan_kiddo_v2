package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.spring.restclient.SpringRestClientBuilder;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LlmChatModelFactory {

    private final LlmModelCatalog modelCatalog;
    private final LlmProviderAdapterRegistry providerAdapterRegistry;
    private final SchemaLoader schemaLoader;
    private final StructuredOutputNegotiator structuredOutputNegotiator;
    private final HttpClientBuilder httpClientBuilder;
    private final Duration defaultChatTimeout;
    private final Integer defaultMaxRetries;
    private final boolean defaultLogRequests;
    private final boolean defaultLogResponses;

    public LlmChatModelFactory(
            LlmModelCatalog modelCatalog,
            LlmProviderAdapterRegistry providerAdapterRegistry,
            ConversationAnalysisProperties conversationAnalysisProperties,
            SchemaLoader schemaLoader,
            StructuredOutputNegotiator structuredOutputNegotiator,
            @Qualifier("openAiChatModelHttpClientBuilder") HttpClientBuilder httpClientBuilder,
            @Value("${langchain4j.open-ai.chat-model.max-retries:1}") Integer defaultMaxRetries,
            @Value("${langchain4j.open-ai.chat-model.log-requests:true}") boolean defaultLogRequests,
            @Value("${langchain4j.open-ai.chat-model.log-responses:true}") boolean defaultLogResponses) {
        this.modelCatalog = modelCatalog;
        this.providerAdapterRegistry = providerAdapterRegistry;
        this.schemaLoader = schemaLoader;
        this.structuredOutputNegotiator = structuredOutputNegotiator;
        this.httpClientBuilder = httpClientBuilder;
        this.defaultChatTimeout = conversationAnalysisProperties.getChatTimeout();
        this.defaultMaxRetries = defaultMaxRetries;
        this.defaultLogRequests = defaultLogRequests;
        this.defaultLogResponses = defaultLogResponses;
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

    public ResponseFormat separationResponseFormat() {
        return StructuredJsonResponseFormat.fromClasspathSchema(
                StructuredJsonResponseFormat.SEPARATION_SCHEMA_NAME,
                schemaLoader.getConversationSeparationSchema());
    }

    private String cacheKey(ResolvedLlmModel model, LlmProviderAdapter adapter) {
        LlmModelProperties.ModelConfig c = model.getConfig();
        Map<String, Object> customParameters = adapter.customParameters(model);
        return model.getId() + "|"
                + c.getModelName() + "|"
                + adapter.normalizeBaseUrl(c.getBaseUrl()) + "|"
                + c.getTemperature() + "|"
                + c.getMaxTokens() + "|"
                + (CollectionUtils.isEmpty(customParameters) ? "" : customParameters.toString());
    }

    private ChatModel buildChatModel(
            ResolvedLlmModel model,
            LlmProviderAdapter adapter,
            StructuredModelSpec spec) {
        LlmModelProperties.ModelConfig config = model.getConfig();
        Duration timeout = resolveChatTimeout(config);
        HttpClientBuilder clientBuilder = copyHttpClientBuilder(timeout);
        OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
                .httpClientBuilder(clientBuilder)
                .baseUrl(adapter.normalizeBaseUrl(config.getBaseUrl()))
                .apiKey(modelCatalog.resolveApiKey(config))
                .modelName(config.getModelName())
                .temperature(config.getTemperature())
                .timeout(timeout)
                .maxRetries(defaultMaxRetries)
                .logRequests(defaultLogRequests)
                .logResponses(defaultLogResponses);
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
        return defaultChatTimeout;
    }

    private HttpClientBuilder copyHttpClientBuilder(Duration timeout) {
        if (httpClientBuilder instanceof SpringRestClientBuilder springBuilder) {
            Duration connectTimeout = springBuilder.connectTimeout();
            return new SpringRestClientBuilder()
                    .connectTimeout(connectTimeout != null ? connectTimeout : Duration.ofSeconds(30))
                    .readTimeout(timeout);
        }
        return new SpringRestClientBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .readTimeout(timeout);
    }
}
