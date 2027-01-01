package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.model.chat.request.ResponseFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 统一的结构化输出协议协商器：按模型能力与任务契约决策协议档位、构建请求规格并按需补强 system prompt。
 */
@Component
public class StructuredOutputNegotiator {

    private final ConversationAnalysisProperties conversationAnalysisProperties;
    private final SchemaLoader schemaLoader;

    @Autowired
    public StructuredOutputNegotiator(
            ConversationAnalysisProperties conversationAnalysisProperties,
            SchemaLoader schemaLoader) {
        this.conversationAnalysisProperties = conversationAnalysisProperties;
        this.schemaLoader = schemaLoader;
    }

    public StructuredOutputNegotiator(SchemaLoader schemaLoader) {
        this(new ConversationAnalysisProperties(), schemaLoader);
    }

    public StructuredOutputMode resolveMode(ResolvedLlmModel model, StructuredOutputContract contract) {
        if (contract.dashScopePromptOnly() && LlmProviderSupport.isDashScopeCompatible(model)) {
            return StructuredOutputMode.PROMPT_ONLY_JSON;
        }
        if (contract.respectGlobalStrictToggle() && !conversationAnalysisProperties.isStrictJsonSchema()) {
            return StructuredOutputMode.NONE;
        }
        if (LlmProviderSupport.supportsJsonSchemaResponseFormat(model)) {
            return StructuredOutputMode.JSON_SCHEMA_STRICT;
        }
        return StructuredOutputMode.JSON_OBJECT_PROMPT_SCHEMA;
    }

    public StructuredModelSpec buildSpec(ResolvedLlmModel model, StructuredOutputContract contract) {
        StructuredOutputMode mode = resolveMode(model, contract);
        return switch (mode) {
            case JSON_SCHEMA_STRICT -> {
                ResponseFormat responseFormat = StructuredJsonResponseFormat.fromClasspathSchema(
                        contract.schemaName(), contract.loadSchema(schemaLoader));
                yield StructuredModelSpec.builder()
                        .mode(mode)
                        .cacheSuffix("|" + contract.taskId() + "|json-schema")
                        .responseFormat(responseFormat)
                        .strictJsonSchema(true)
                        .omitMaxTokens(false)
                        .build();
            }
            case JSON_OBJECT_PROMPT_SCHEMA -> StructuredModelSpec.builder()
                    .mode(mode)
                    .cacheSuffix("|" + contract.taskId() + "|json-object")
                    .responseFormat(StructuredJsonResponseFormat.jsonObject())
                    .strictJsonSchema(false)
                    .omitMaxTokens(true)
                    .build();
            case PROMPT_ONLY_JSON -> StructuredModelSpec.builder()
                    .mode(mode)
                    .cacheSuffix("|" + contract.taskId() + "|prompt-schema")
                    .responseFormat(null)
                    .strictJsonSchema(false)
                    .omitMaxTokens(true)
                    .build();
            case NONE -> StructuredModelSpec.builder()
                    .mode(mode)
                    .cacheSuffix("|" + contract.taskId() + "|none")
                    .responseFormat(null)
                    .strictJsonSchema(false)
                    .omitMaxTokens(false)
                    .build();
        };
    }

    public String composeSystemPrompt(
            String basePrompt,
            ResolvedLlmModel model,
            StructuredOutputContract contract) {
        StructuredOutputMode mode = resolveMode(model, contract);
        return switch (mode) {
            case JSON_SCHEMA_STRICT, NONE -> basePrompt;
            case JSON_OBJECT_PROMPT_SCHEMA -> basePrompt
                    + "\n\n## JSON Schema（response_format=json_object，结构由本 Schema 约束）\n"
                    + "只输出符合下列 Schema 的 JSON 对象：根必须是 object，"
                    + contract.rootObjectHint()
                    + "，不要输出顶层数组。\n"
                    + "不要 markdown 代码围栏、不要额外说明。\n\n"
                    + contract.loadSchema(schemaLoader);
            case PROMPT_ONLY_JSON -> {
                String extra = StringUtils.hasText(contract.promptOnlyExtraRules())
                        ? contract.promptOnlyExtraRules() + "\n"
                        : "";
                yield basePrompt
                        + "\n\n## JSON Schema（输出必须严格遵循）\n"
                        + "请仅输出符合下列 JSON Schema 的 JSON 对象（由 prompt 约束，不设置 API response_format）：\n"
                        + "- 不要 markdown 代码围栏、不要额外说明文字\n"
                        + "- 所有 string 字段须合法 JSON 转义\n"
                        + extra
                        + "\n"
                        + contract.loadSchema(schemaLoader);
            }
        };
    }
}
