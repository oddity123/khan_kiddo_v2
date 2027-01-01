package com.khankiddo.learning.llm;

import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;

/**
 * 将 classpath JSON Schema 转为 LangChain4j {@link ResponseFormat}（OpenAI 兼容 json_schema + strict）。
 */
public final class StructuredJsonResponseFormat {

    public static final String GRAMMAR_ANALYSIS_SCHEMA_NAME = "conversation_grammar_analysis";
    public static final String SEPARATION_SCHEMA_NAME = "conversation_separation";
    public static final String PHRASE_CARD_REVIEW_SCHEMA_NAME = "phrase_card_review";
    public static final String MEMORY_ASSESSMENT_SCHEMA_NAME = "memory_practice_assessment";
    public static final String MEMORY_CONSOLIDATION_SCHEMA_NAME = "memory_consolidation";
    public static final String USER_SENTENCE_MERGE_SCHEMA_NAME = "user_sentence_merge";
    public static final String EDUCATIONAL_SUMMARY_SCHEMA_NAME = "educational_summary_diagnosis";

    private StructuredJsonResponseFormat() {
    }

    public static ResponseFormat fromClasspathSchema(String schemaName, String rawSchemaJson) {
        return ResponseFormat.builder()
                .type(ResponseFormatType.JSON)
                .jsonSchema(JsonSchema.builder()
                        .name(schemaName)
                        .rootElement(JsonRawSchema.from(rawSchemaJson))
                        .build())
                .build();
    }

    /** JSON Object 模式：保证合法 JSON，不携带 json_schema（DeepSeek / 百炼仅支持此模式的模型）。 */
    public static ResponseFormat jsonObject() {
        return ResponseFormat.builder()
                .type(ResponseFormatType.JSON)
                .build();
    }
}
