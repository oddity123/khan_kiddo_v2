package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.LlmModelProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class LlmModelPropertiesBindingTest {

    @Test
    void bindsCapabilitiesAndTaskOverridesFromApplicationYml() throws IOException {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> sources = loader.load(
                "application.yml", new ClassPathResource("application.yml"));
        StandardEnvironment env = new StandardEnvironment();
        sources.forEach(env.getPropertySources()::addLast);
        Binder binder = new Binder(
                ConfigurationPropertySources.from(sources),
                new PropertySourcesPlaceholdersResolver(env));

        LlmModelProperties properties = binder.bind("app.llm", LlmModelProperties.class)
                .orElseThrow(() -> new AssertionError("app.llm missing from application.yml"));
        assertThat(properties.getChatTimeout()).isEqualTo(Duration.ofSeconds(60));
        assertThat(properties.getConnectTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(properties.getMaxRetries()).isEqualTo(1);
        assertThat(properties.isLogRequests()).isTrue();
        assertThat(properties.isLogResponses()).isTrue();
        assertThat(properties.isStrictJsonSchema()).isTrue();

        Map<String, LlmModelProperties.ModelConfig> byId = properties.getModels().stream()
                .collect(Collectors.toMap(LlmModelProperties.ModelConfig::getId, Function.identity()));

        LlmModelProperties.ModelConfig doubao = byId.get("doubao-seed");
        assertThat(doubao).isNotNull();
        assertThat(doubao.getCapabilities().getStructuredOutput())
                .isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
        assertThat(doubao.getCapabilities().getThinking())
                .isEqualTo(LlmThinkingMode.DISABLED);

        LlmModelProperties.ModelConfig deepseek = byId.get("deepseek-v4.1-flash-1017");
        assertThat(deepseek).isNotNull();
        assertThat(deepseek.getCapabilities().getStructuredOutput())
                .isEqualTo(StructuredOutputMode.JSON_OBJECT_PROMPT_SCHEMA);
        assertThat(deepseek.getCapabilities().getOmitMaxTokens()).isTrue();
        assertThat(deepseek.getTaskOverrides()).containsKey("grammar-analysis");
        assertThat(deepseek.getTaskOverrides().get("grammar-analysis").getStructuredOutput())
                .isEqualTo(StructuredOutputMode.PROMPT_ONLY_JSON);
        assertThat(deepseek.getTaskOverrides().get("grammar-analysis").getOmitMaxTokens()).isTrue();

        LlmModelProperties.ModelConfig qwen = byId.get("qwen3.8-max");
        assertThat(qwen).isNotNull();
        assertThat(qwen.getCapabilities().getStructuredOutput())
                .isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
        assertThat(qwen.getTaskOverrides()).containsKey("grammar-analysis");
        assertThat(qwen.getTaskOverrides().get("grammar-analysis").getStructuredOutput())
                .isEqualTo(StructuredOutputMode.PROMPT_ONLY_JSON);
        assertThat(qwen.getTaskOverrides().get("grammar-analysis").getOmitMaxTokens()).isTrue();
    }
}
