package com.khankiddo.learning.reading.lookup;

import com.khankiddo.learning.llm.GrammarStreamingModelSpec;
import com.khankiddo.learning.llm.LlmProviderSupport;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredJsonResponseFormat;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.model.chat.request.ResponseFormat;
import org.springframework.stereotype.Component;

/**
 * 阅读查词 / 句子解读 structured output 策略：
 * 支持 json_schema 的模型走 Schema + strict；其余走 json_object + schema 拼入 system prompt。
 */
@Component
public class ReadingLookupOutputPolicy {

    private static final String CACHE_SUFFIX_WORD_SCHEMA = "|reading-word-json-schema";
    private static final String CACHE_SUFFIX_WORD_OBJECT = "|reading-word-json-object";
    private static final String CACHE_SUFFIX_SENT_SCHEMA = "|reading-sent-json-schema";
    private static final String CACHE_SUFFIX_SENT_OBJECT = "|reading-sent-json-object";

    private final SchemaLoader schemaLoader;

    public ReadingLookupOutputPolicy(SchemaLoader schemaLoader) {
        this.schemaLoader = schemaLoader;
    }

    public GrammarStreamingModelSpec buildSpec(ResolvedLlmModel model, ReadingLookupMode mode) {
        boolean isWord = mode == ReadingLookupMode.WORD;
        if (LlmProviderSupport.supportsJsonSchemaResponseFormat(model)) {
            String schemaName = isWord
                    ? StructuredJsonResponseFormat.READING_WORD_SCHEMA_NAME
                    : StructuredJsonResponseFormat.READING_SENTENCE_SCHEMA_NAME;
            String rawSchema = isWord
                    ? schemaLoader.getReadingWordSchema()
                    : schemaLoader.getReadingSentenceSchema();
            ResponseFormat responseFormat = StructuredJsonResponseFormat.fromClasspathSchema(schemaName, rawSchema);
            return GrammarStreamingModelSpec.builder()
                    .cacheSuffix(isWord ? CACHE_SUFFIX_WORD_SCHEMA : CACHE_SUFFIX_SENT_SCHEMA)
                    .responseFormat(responseFormat)
                    .strictJsonSchema(true)
                    .omitMaxTokens(false)
                    .build();
        }
        return GrammarStreamingModelSpec.builder()
                .cacheSuffix(isWord ? CACHE_SUFFIX_WORD_OBJECT : CACHE_SUFFIX_SENT_OBJECT)
                .responseFormat(StructuredJsonResponseFormat.jsonObject())
                .strictJsonSchema(false)
                .omitMaxTokens(true)
                .build();
    }

    public String composeSystemPrompt(String basePrompt, ResolvedLlmModel model, ReadingLookupMode mode) {
        if (LlmProviderSupport.supportsJsonSchemaResponseFormat(model)) {
            return basePrompt;
        }
        String rawSchema = mode == ReadingLookupMode.WORD
                ? schemaLoader.getReadingWordSchema()
                : schemaLoader.getReadingSentenceSchema();
        return basePrompt + """

                ## JSON Schema（response_format=json_object，结构由本 Schema 约束）
                只输出符合下列 Schema 的 JSON 对象，不要 markdown 代码围栏、不要额外说明。

                """ + rawSchema;
    }
}
