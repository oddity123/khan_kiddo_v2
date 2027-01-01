package com.khankiddo.learning.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.llm.StructuredJsonResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaLoaderTest {

    @Test
    void loadsConversationAnalysisSchemaAndBuildsResponseFormat() {
        SchemaLoader loader = new SchemaLoader();
        String schema = loader.getConversationAnalysisSchema();
        assertThat(schema).contains("\"items\"").contains("originalSentence");

        ResponseFormat format = StructuredJsonResponseFormat.fromClasspathSchema(
                StructuredJsonResponseFormat.GRAMMAR_ANALYSIS_SCHEMA_NAME, schema);
        assertThat(format.type()).isEqualTo(ResponseFormatType.JSON);
        assertThat(format.jsonSchema().name()).isEqualTo(StructuredJsonResponseFormat.GRAMMAR_ANALYSIS_SCHEMA_NAME);
        assertThat(format.jsonSchema().rootElement()).isInstanceOf(JsonRawSchema.class);
    }

    @Test
    void errorSchemaUsesPointIdInsteadOfType() throws Exception {
        JsonNode errorProperties = errorItemNode(new SchemaLoader()).path("properties");

        assertThat(errorProperties.has("pointId")).isTrue();
        assertThat(errorProperties.has("point")).isTrue();
        assertThat(errorProperties.has("type")).isFalse();

        List<String> required = toStringList(errorItemNode(new SchemaLoader()).path("required"));
        assertThat(required).containsExactlyInAnyOrder("pointId", "point");
    }

    @Test
    void errorSchemaPointIdEnumMatchesDictionary() throws Exception {
        JsonNode pointIdEnum = errorItemNode(new SchemaLoader()).path("properties").path("pointId").path("enum");
        List<String> enumValues = toStringList(pointIdEnum);

        PointDictionary dictionary = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        assertThat(enumValues).containsExactlyInAnyOrderElementsOf(dictionary.modelSelectablePointIds());
        assertThat(enumValues).doesNotContain(PointDictionary.FALLBACK_POINT_ID);
    }

    @Test
    void grammarItemContractRequiresSuggestionAndNonEmptyErrors() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        JsonNode item = objectMapper.readTree(new SchemaLoader().getConversationAnalysisSchema())
                .path("properties").path("items").path("items");

        assertThat(toStringList(item.path("required")))
                .containsExactlyInAnyOrder("sentenceIndex", "originalSentence", "suggestion", "errors");
        assertThat(item.path("properties").path("sentenceIndex").path("type").asText()).isEqualTo("integer");
        assertThat(item.path("properties").path("sentenceIndex").path("minimum").asInt()).isEqualTo(1);
        assertThat(item.path("properties").path("suggestion").path("minLength").asInt()).isEqualTo(1);
        assertThat(item.path("properties").path("errors").path("minItems").asInt()).isEqualTo(1);
        // items 本身允许空数组（无问题句）
        assertThat(objectMapper.readTree(new SchemaLoader().getConversationAnalysisSchema())
                .path("properties").path("items").has("minItems")).isFalse();
    }

    @Test
    void everyFamilyOtherPointIdExistsInDictionaryAndSchemaEnum() throws Exception {
        PointDictionary dictionary = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        List<String> enumValues = toStringList(
                errorItemNode(new SchemaLoader()).path("properties").path("pointId").path("enum"));

        dictionary.familiesById().values().forEach(family -> {
            assertThat(family.otherPointId()).isNotBlank();
            assertThat(dictionary.allPointIds()).contains(family.otherPointId());
            if (dictionary.require(family.otherPointId()).isModelSelectable()) {
                assertThat(enumValues).contains(family.otherPointId());
            } else {
                assertThat(enumValues).doesNotContain(family.otherPointId());
            }
        });
    }

    @Test
    void loadByPath_cachesAndLoadsGrowthCardMintSchema() throws Exception {
        SchemaLoader loader = new SchemaLoader();
        String first = loader.loadByPath("schemas/growth-card-mint-schema.json");
        String second = loader.loadByPath("  schemas/growth-card-mint-schema.json  ");

        assertThat(second).isSameAs(first);
        JsonNode root = new ObjectMapper().readTree(first);
        assertThat(root.path("type").asText()).isEqualTo("object");
        assertThat(root.path("properties").has("front")).isTrue();
        assertThat(root.path("properties").has("back")).isTrue();
        assertThat(toStringList(root.path("required"))).containsExactlyInAnyOrder("front", "back");
        assertThat(root.path("additionalProperties").asBoolean()).isFalse();

        assertThatThrownBy(() -> loader.loadByPath("  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> loader.loadByPath("schemas/does-not-exist.json"))
                .isInstanceOf(IllegalStateException.class);
    }

    private static JsonNode errorItemNode(SchemaLoader loader) throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        JsonNode root = objectMapper.readTree(loader.getConversationAnalysisSchema());
        return root.path("properties").path("items").path("items")
                .path("properties").path("errors").path("items");
    }

    private static List<String> toStringList(JsonNode arrayNode) {
        List<String> values = new ArrayList<>();
        Spliterator<JsonNode> spliterator = Spliterators.spliteratorUnknownSize(arrayNode.elements(), 0);
        StreamSupport.stream(spliterator, false).forEach(node -> values.add(node.asText()));
        return values;
    }
}
