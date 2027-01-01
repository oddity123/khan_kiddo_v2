package com.khankiddo.learning.memory.consolidation;

import com.khankiddo.learning.llm.GrammarStreamingModelSpec;
import com.khankiddo.learning.llm.LlmProviderSupport;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredJsonResponseFormat;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.model.chat.request.ResponseFormat;
import org.springframework.stereotype.Component;

/**
 * 语义微习惯归并 structured output 策略：支持 json_schema 的模型走 Schema + strict；其余走 json_object。
 */
@Component
public class MemoryConsolidationOutputPolicy {

    private static final String CACHE_SUFFIX_JSON_SCHEMA = "|memory-consolidate-json-schema";
    private static final String CACHE_SUFFIX_JSON_OBJECT = "|memory-consolidate-json-object";

    private final SchemaLoader schemaLoader;

    public MemoryConsolidationOutputPolicy(SchemaLoader schemaLoader) {
        this.schemaLoader = schemaLoader;
    }

    public GrammarStreamingModelSpec buildSpec(ResolvedLlmModel model) {
        if (LlmProviderSupport.supportsJsonSchemaResponseFormat(model)) {
            ResponseFormat responseFormat = StructuredJsonResponseFormat.fromClasspathSchema(
                    StructuredJsonResponseFormat.MEMORY_CONSOLIDATION_SCHEMA_NAME,
                    schemaLoader.getMemoryConsolidationSchema());
            return GrammarStreamingModelSpec.builder()
                    .cacheSuffix(CACHE_SUFFIX_JSON_SCHEMA)
                    .responseFormat(responseFormat)
                    .strictJsonSchema(true)
                    .omitMaxTokens(false)
                    .build();
        }
        return GrammarStreamingModelSpec.builder()
                .cacheSuffix(CACHE_SUFFIX_JSON_OBJECT)
                .responseFormat(StructuredJsonResponseFormat.jsonObject())
                .strictJsonSchema(false)
                .omitMaxTokens(true)
                .build();
    }

    public String composeSystemPrompt(String basePrompt, ResolvedLlmModel model) {
        if (LlmProviderSupport.supportsJsonSchemaResponseFormat(model)) {
            return basePrompt;
        }
        return basePrompt + """

                ## JSON Schema（response_format=json_object，结构由本 Schema 约束）
                只输出符合下列 Schema 的 JSON 对象：根必须是 object，键为 operations（数组），不要输出顶层数组。
                不要 markdown 代码围栏、不要额外说明。

                """ + schemaLoader.getMemoryConsolidationSchema();
    }
}
