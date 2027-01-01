package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.model.chat.ChatModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LlmChatModelFactoryTest {

    @Mock
    private LlmModelCatalog modelCatalog;

    @Test
    void delegatesUrlAndCustomParamsToAdapterAndSeparatesCacheByThinkingAndContract() {
        DashScopeProviderAdapter spyAdapter = spy(new DashScopeProviderAdapter());
        LlmProviderAdapterRegistry registry = new LlmProviderAdapterRegistry(List.of(spyAdapter));
        LlmModelProperties llmProperties = new LlmModelProperties();
        llmProperties.setConnectTimeout(Duration.ofSeconds(10));
        llmProperties.setLogRequests(false);
        llmProperties.setLogResponses(false);
        SchemaLoader schemaLoader = new SchemaLoader();
        StructuredOutputNegotiator negotiator = new StructuredOutputNegotiator(
                llmProperties, schemaLoader, registry);

        LlmChatModelFactory factory = new LlmChatModelFactory(
                llmProperties,
                modelCatalog,
                registry,
                negotiator);

        when(modelCatalog.resolveApiKey(any())).thenReturn("sk-test");

        ResolvedLlmModel defaultThinking = qwenModel(LlmThinkingMode.DEFAULT);
        ResolvedLlmModel disabledThinking = qwenModel(LlmThinkingMode.DISABLED);

        ChatModel grammarFirst = factory.chat(defaultThinking, StructuredOutputContract.GRAMMAR_ANALYSIS);
        ChatModel grammarCached = factory.chat(defaultThinking, StructuredOutputContract.GRAMMAR_ANALYSIS);
        ChatModel phraseModel = factory.chat(defaultThinking, StructuredOutputContract.PHRASE_CARD_REVIEW);
        ChatModel disabledModel = factory.chat(disabledThinking, StructuredOutputContract.GRAMMAR_ANALYSIS);

        assertThat(grammarCached).isSameAs(grammarFirst);
        assertThat(phraseModel).isNotSameAs(grammarFirst);
        assertThat(disabledModel).isNotSameAs(grammarFirst);

        verify(spyAdapter, org.mockito.Mockito.atLeastOnce())
                .normalizeBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/");
        verify(spyAdapter, org.mockito.Mockito.atLeastOnce()).customParameters(defaultThinking);
        verify(spyAdapter, org.mockito.Mockito.atLeastOnce()).customParameters(disabledThinking);
        assertThat(spyAdapter.customParameters(defaultThinking)).isEmpty();
        assertThat(spyAdapter.customParameters(disabledThinking)).isEqualTo(Map.of("enable_thinking", false));
    }

    @Test
    void separatesCacheByTimeoutAndMaxRetries() {
        LlmProviderAdapterRegistry registry = LlmProviderAdapterRegistry.defaultRegistry();
        LlmModelProperties llmProperties = new LlmModelProperties();
        llmProperties.setChatTimeout(Duration.ofSeconds(60));
        llmProperties.setMaxRetries(1);
        StructuredOutputNegotiator negotiator = new StructuredOutputNegotiator(
                llmProperties, new SchemaLoader(), registry);

        LlmChatModelFactory factory = new LlmChatModelFactory(
                llmProperties,
                modelCatalog,
                registry,
                negotiator);

        when(modelCatalog.resolveApiKey(any())).thenReturn("sk-test");

        ResolvedLlmModel defaultTimeoutModel = qwenModel(LlmThinkingMode.DEFAULT);
        ResolvedLlmModel customTimeoutModel = qwenModel(LlmThinkingMode.DEFAULT);
        customTimeoutModel.getConfig().setTimeout(Duration.ofSeconds(15));

        ChatModel baseChat = factory.chat(defaultTimeoutModel);
        ChatModel baseChatCached = factory.chat(defaultTimeoutModel);
        ChatModel customTimeoutChat = factory.chat(customTimeoutModel);

        assertThat(baseChatCached).isSameAs(baseChat);
        assertThat(customTimeoutChat).isNotSameAs(baseChat);

        llmProperties.setMaxRetries(2);
        ChatModel differentRetriesChat = factory.chat(defaultTimeoutModel);
        assertThat(differentRetriesChat).isNotSameAs(baseChat);
    }

    private static ResolvedLlmModel qwenModel(LlmThinkingMode thinkingMode) {
        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setId("qwen3.8-max");
        config.setProvider("qwen");
        config.setModelName("qwen3.8-max");
        config.setBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/");
        config.setTemperature(0.2);
        config.setMaxTokens(4096);
        config.getCapabilities().setStructuredOutput(StructuredOutputMode.JSON_SCHEMA_STRICT);
        config.getCapabilities().setThinking(thinkingMode);
        return ResolvedLlmModel.builder()
                .id("qwen3.8-max")
                .provider("qwen")
                .config(config)
                .build();
    }
}
