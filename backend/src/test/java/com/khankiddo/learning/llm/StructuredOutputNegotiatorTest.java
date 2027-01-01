package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.growth.StructuredGrowthCardMintAssistant;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentLlmClient;
import com.khankiddo.learning.memory.consolidation.MemoryConsolidationLlmClient;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class StructuredOutputNegotiatorTest {

    private LlmModelProperties properties;
    private StructuredOutputNegotiator negotiator;

    @BeforeEach
    void setUp() {
        properties = new LlmModelProperties();
        negotiator = new StructuredOutputNegotiator(properties, new SchemaLoader());
    }

    @Test
    void grammarAnalysis_qwenUsesPromptOnlyAndOmitsMaxTokens() {
        ResolvedLlmModel model = qwen();
        StructuredModelSpec spec = negotiator.buildSpec(model, StructuredOutputContract.GRAMMAR_ANALYSIS);

        assertThat(spec.getMode()).isEqualTo(StructuredOutputMode.PROMPT_ONLY_JSON);
        assertThat(spec.getResponseFormat()).isNull();
        assertThat(spec.isStrictJsonSchema()).isFalse();
        assertThat(spec.isOmitMaxTokens()).isTrue();
        assertThat(spec.getCacheSuffix()).contains("grammar-analysis").contains("prompt-schema");

        String composed = negotiator.composeSystemPrompt("BASE", model, StructuredOutputContract.GRAMMAR_ANALYSIS);
        assertThat(composed).startsWith("BASE");
        assertThat(composed).contains("JSON Schema");
        assertThat(composed).doesNotContain("response_format=json_object");
        assertThat(composed).contains("不设置 API response_format");
        assertThat(composed).contains("仅包含有问题的句子");
        assertThat(composed).contains("\"pointId\"");
        assertThat(composed).contains("STRUCTURE_OTHER");
    }

    @Test
    void grammarAnalysis_doubaoStrictEnabled_usesJsonSchemaStrict() {
        StructuredModelSpec spec = negotiator.buildSpec(doubao(), StructuredOutputContract.GRAMMAR_ANALYSIS);

        assertThat(spec.getMode()).isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
        assertThat(spec.getResponseFormat()).isNotNull();
        assertThat(spec.getResponseFormat().jsonSchema()).isNotNull();
        assertThat(spec.getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredJsonResponseFormat.GRAMMAR_ANALYSIS_SCHEMA_NAME);
        assertThat(spec.isStrictJsonSchema()).isTrue();
        assertThat(spec.isOmitMaxTokens()).isFalse();
        assertThat(negotiator.composeSystemPrompt("BASE", doubao(), StructuredOutputContract.GRAMMAR_ANALYSIS))
                .isEqualTo("BASE");
    }

    @Test
    void grammarAnalysis_doubaoStrictDisabled_usesNoneMode() {
        properties.setStrictJsonSchema(false);
        StructuredModelSpec spec = negotiator.buildSpec(doubao(), StructuredOutputContract.GRAMMAR_ANALYSIS);

        assertThat(spec.getMode()).isEqualTo(StructuredOutputMode.NONE);
        assertThat(spec.getResponseFormat()).isNull();
        assertThat(spec.isStrictJsonSchema()).isFalse();
        assertThat(spec.isOmitMaxTokens()).isFalse();
        assertThat(negotiator.composeSystemPrompt("BASE", doubao(), StructuredOutputContract.GRAMMAR_ANALYSIS))
                .isEqualTo("BASE");
    }

    @Test
    void phraseCardReview_deepseekUsesJsonObjectAndInjectsObjectSchema() {
        StructuredModelSpec spec = negotiator.buildSpec(deepseek(), StructuredOutputContract.PHRASE_CARD_REVIEW);

        assertThat(spec.getMode()).isEqualTo(StructuredOutputMode.JSON_OBJECT_PROMPT_SCHEMA);
        assertThat(spec.getResponseFormat().type()).isEqualTo(ResponseFormatType.JSON);
        assertThat(spec.getResponseFormat().jsonSchema()).isNull();
        assertThat(spec.isStrictJsonSchema()).isFalse();
        assertThat(spec.isOmitMaxTokens()).isTrue();
        assertThat(spec.getCacheSuffix()).contains("phrase-review").contains("json-object");

        String composed = negotiator.composeSystemPrompt("BASE JSON", deepseek(), StructuredOutputContract.PHRASE_CARD_REVIEW);
        assertThat(composed).startsWith("BASE JSON");
        assertThat(composed).contains("json_object");
        assertThat(composed).contains("不要输出顶层数组");
        assertThat(composed).contains("\"items\"");
        assertThat(composed).contains("front");
        assertThat(composed).contains("reason");
        assertThat(composed).contains("\"kind\"");
    }

    @Test
    void phraseCardReview_doubaoKeepsJsonSchemaStrict() {
        StructuredModelSpec spec = negotiator.buildSpec(doubao(), StructuredOutputContract.PHRASE_CARD_REVIEW);

        assertThat(spec.getMode()).isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
        assertThat(spec.getResponseFormat().jsonSchema()).isNotNull();
        assertThat(spec.getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredJsonResponseFormat.PHRASE_CARD_REVIEW_SCHEMA_NAME);
        assertThat(spec.isStrictJsonSchema()).isTrue();
        assertThat(negotiator.composeSystemPrompt("BASE", doubao(), StructuredOutputContract.PHRASE_CARD_REVIEW))
                .isEqualTo("BASE");
    }

    @Test
    void userSentenceMerge_deepseekVsDoubao() {
        StructuredModelSpec deepseekSpec = negotiator.buildSpec(deepseek(), StructuredOutputContract.USER_SENTENCE_MERGE);
        assertThat(deepseekSpec.getMode()).isEqualTo(StructuredOutputMode.JSON_OBJECT_PROMPT_SCHEMA);
        assertThat(deepseekSpec.getResponseFormat().type()).isEqualTo(ResponseFormatType.JSON);
        assertThat(deepseekSpec.getResponseFormat().jsonSchema()).isNull();
        assertThat(deepseekSpec.isStrictJsonSchema()).isFalse();
        assertThat(deepseekSpec.isOmitMaxTokens()).isTrue();

        String composed = negotiator.composeSystemPrompt("BASE", deepseek(), StructuredOutputContract.USER_SENTENCE_MERGE);
        assertThat(composed).contains("groups");
        assertThat(composed).contains("不要输出顶层数组");
        assertThat(composed).contains("\"groups\"");

        StructuredModelSpec doubaoSpec = negotiator.buildSpec(doubao(), StructuredOutputContract.USER_SENTENCE_MERGE);
        assertThat(doubaoSpec.getMode()).isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
        assertThat(doubaoSpec.getResponseFormat().jsonSchema()).isNotNull();
        assertThat(doubaoSpec.getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredJsonResponseFormat.USER_SENTENCE_MERGE_SCHEMA_NAME);
        assertThat(doubaoSpec.isStrictJsonSchema()).isTrue();
        assertThat(negotiator.composeSystemPrompt("BASE", doubao(), StructuredOutputContract.USER_SENTENCE_MERGE))
                .isEqualTo("BASE");
    }

    @Test
    void memoryContracts_deepseekVsDoubao_andAllCacheSuffixesAreDistinct() {
        String assessmentPrompt = negotiator.composeSystemPrompt(
                "BASE", deepseek(), MemoryAssessmentLlmClient.CONTRACT);
        assertThat(assessmentPrompt).contains("evaluations").contains("不要输出顶层数组");
        assertThat(negotiator.buildSpec(doubao(), MemoryAssessmentLlmClient.CONTRACT).getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredJsonResponseFormat.MEMORY_ASSESSMENT_SCHEMA_NAME);

        String consolidationPrompt = negotiator.composeSystemPrompt(
                "BASE", deepseek(), MemoryConsolidationLlmClient.CONTRACT);
        assertThat(consolidationPrompt).contains("operations").contains("不要输出顶层数组");
        assertThat(negotiator.buildSpec(doubao(), MemoryConsolidationLlmClient.CONTRACT).getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredJsonResponseFormat.MEMORY_CONSOLIDATION_SCHEMA_NAME);

        String summaryPrompt = negotiator.composeSystemPrompt(
                "BASE", deepseek(), StructuredOutputContract.EDUCATIONAL_SUMMARY);
        assertThat(summaryPrompt).contains("cards").contains("不要输出顶层数组");
        assertThat(negotiator.buildSpec(doubao(), StructuredOutputContract.EDUCATIONAL_SUMMARY).getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredJsonResponseFormat.EDUCATIONAL_SUMMARY_SCHEMA_NAME);

        String separationPrompt = negotiator.composeSystemPrompt(
                "BASE", deepseek(), StructuredOutputContract.CONVERSATION_SEPARATION);
        assertThat(separationPrompt).contains("messages").contains("不要输出顶层数组");
        assertThat(negotiator.buildSpec(doubao(), StructuredOutputContract.CONVERSATION_SEPARATION).getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredJsonResponseFormat.SEPARATION_SCHEMA_NAME);

        String growthMintPrompt = negotiator.composeSystemPrompt(
                "BASE", deepseek(), StructuredGrowthCardMintAssistant.CONTRACT);
        assertThat(growthMintPrompt).contains("front").contains("back").contains("不要输出顶层数组");
        assertThat(negotiator.buildSpec(doubao(), StructuredGrowthCardMintAssistant.CONTRACT)
                .getResponseFormat().jsonSchema().name())
                .isEqualTo(StructuredGrowthCardMintAssistant.SCHEMA_NAME);

        Set<String> suffixes = Set.of(
                negotiator.buildSpec(doubao(), StructuredOutputContract.CONVERSATION_SEPARATION).getCacheSuffix(),
                negotiator.buildSpec(doubao(), StructuredOutputContract.GRAMMAR_ANALYSIS).getCacheSuffix(),
                negotiator.buildSpec(doubao(), StructuredOutputContract.PHRASE_CARD_REVIEW).getCacheSuffix(),
                negotiator.buildSpec(doubao(), StructuredOutputContract.USER_SENTENCE_MERGE).getCacheSuffix(),
                negotiator.buildSpec(doubao(), StructuredOutputContract.EDUCATIONAL_SUMMARY).getCacheSuffix(),
                negotiator.buildSpec(doubao(), MemoryAssessmentLlmClient.CONTRACT).getCacheSuffix(),
                negotiator.buildSpec(doubao(), MemoryConsolidationLlmClient.CONTRACT).getCacheSuffix(),
                negotiator.buildSpec(doubao(), StructuredGrowthCardMintAssistant.CONTRACT).getCacheSuffix());
        assertThat(suffixes).hasSize(8);
    }

    @Test
    void capabilityAndTaskOverride_precedeAdapterDefaults() {
        ResolvedLlmModel qwen38 = qwen();
        qwen38.getConfig().getCapabilities().setStructuredOutput(StructuredOutputMode.JSON_SCHEMA_STRICT);
        LlmModelProperties.TaskOverride grammarOverride = new LlmModelProperties.TaskOverride();
        grammarOverride.setStructuredOutput(StructuredOutputMode.PROMPT_ONLY_JSON);
        grammarOverride.setOmitMaxTokens(true);
        qwen38.getConfig().getTaskOverrides().put(
                StructuredOutputContract.GRAMMAR_ANALYSIS.taskId(), grammarOverride);

        StructuredModelSpec grammarSpec = negotiator.buildSpec(qwen38, StructuredOutputContract.GRAMMAR_ANALYSIS);
        assertThat(grammarSpec.getMode()).isEqualTo(StructuredOutputMode.PROMPT_ONLY_JSON);
        assertThat(grammarSpec.isOmitMaxTokens()).isTrue();
        assertThat(grammarSpec.getResponseFormat()).isNull();

        StructuredModelSpec phraseSpec = negotiator.buildSpec(qwen38, StructuredOutputContract.PHRASE_CARD_REVIEW);
        assertThat(phraseSpec.getMode()).isEqualTo(StructuredOutputMode.JSON_SCHEMA_STRICT);
        assertThat(phraseSpec.isOmitMaxTokens()).isFalse();
        assertThat(phraseSpec.isStrictJsonSchema()).isTrue();
    }

    @Test
    void omitMaxTokensOverride_changesCacheSuffixAndSpec() {
        ResolvedLlmModel defaultDoubao = doubao();
        StructuredModelSpec normalSpec = negotiator.buildSpec(defaultDoubao, StructuredOutputContract.PHRASE_CARD_REVIEW);
        assertThat(normalSpec.isOmitMaxTokens()).isFalse();

        ResolvedLlmModel capOverride = doubao();
        capOverride.getConfig().getCapabilities().setOmitMaxTokens(true);
        StructuredModelSpec capSpec = negotiator.buildSpec(capOverride, StructuredOutputContract.PHRASE_CARD_REVIEW);
        assertThat(capSpec.isOmitMaxTokens()).isTrue();
        assertThat(capSpec.getCacheSuffix()).isNotEqualTo(normalSpec.getCacheSuffix());

        ResolvedLlmModel taskOverrideModel = doubao();
        taskOverrideModel.getConfig().getCapabilities().setOmitMaxTokens(true);
        LlmModelProperties.TaskOverride taskOverride = new LlmModelProperties.TaskOverride();
        taskOverride.setOmitMaxTokens(false);
        taskOverrideModel.getConfig().getTaskOverrides().put(
                StructuredOutputContract.PHRASE_CARD_REVIEW.taskId(), taskOverride);
        StructuredModelSpec taskSpec = negotiator.buildSpec(taskOverrideModel, StructuredOutputContract.PHRASE_CARD_REVIEW);
        assertThat(taskSpec.isOmitMaxTokens()).isFalse();
        assertThat(taskSpec.getCacheSuffix()).isEqualTo(normalSpec.getCacheSuffix());
    }

    @Test
    void globalStrictToggle_doesNotAlterPromptOnlyMode() {
        properties.setStrictJsonSchema(false);
        ResolvedLlmModel qwenPromptOnly = qwen();
        qwenPromptOnly.getConfig().getCapabilities().setStructuredOutput(StructuredOutputMode.PROMPT_ONLY_JSON);

        StructuredModelSpec spec = negotiator.buildSpec(qwenPromptOnly, StructuredOutputContract.GRAMMAR_ANALYSIS);
        assertThat(spec.getMode()).isEqualTo(StructuredOutputMode.PROMPT_ONLY_JSON);
    }

    private static ResolvedLlmModel qwen() {
        return model("qwen-plus", "qwen",
                "qwen-plus",
                "https://dashscope.aliyuncs.com/compatible-mode/v1");
    }

    private static ResolvedLlmModel deepseek() {
        return model("deepseek-v4-flash-0731", "qwen",
                "deepseek-v4-flash-0731",
                "https://dashscope.aliyuncs.com/compatible-mode/v1");
    }

    private static ResolvedLlmModel doubao() {
        return model("doubao-seed", "doubao",
                "doubao-seed-1-8-251228",
                "https://ark.cn-beijing.volces.com/api/v3");
    }

    private static ResolvedLlmModel model(String id, String provider, String modelName, String baseUrl) {
        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setProvider(provider);
        config.setModelName(modelName);
        config.setBaseUrl(baseUrl);
        return ResolvedLlmModel.builder()
                .id(id)
                .displayName(id)
                .provider(provider)
                .config(config)
                .build();
    }
}
