package com.khankiddo.learning.llm;

import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.model.chat.request.ResponseFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * 统一的结构化输出协议协商器：
 * 按「全局总开关 → 模型 task-overrides → 模型 capabilities → 厂商适配器默认」协商协议档位、
 * omitMaxTokens 策略、构建请求规格并按需补强 system prompt。
 */
@Component
public class StructuredOutputNegotiator {

    private final ConversationAnalysisProperties conversationAnalysisProperties;
    private final SchemaLoader schemaLoader;
    private final LlmProviderAdapterRegistry providerAdapterRegistry;

    @Autowired
    public StructuredOutputNegotiator(
            ConversationAnalysisProperties conversationAnalysisProperties,
            SchemaLoader schemaLoader,
            LlmProviderAdapterRegistry providerAdapterRegistry) {
        this.conversationAnalysisProperties = conversationAnalysisProperties;
        this.schemaLoader = schemaLoader;
        this.providerAdapterRegistry = providerAdapterRegistry;
    }

    public StructuredOutputNegotiator(
            ConversationAnalysisProperties conversationAnalysisProperties,
            SchemaLoader schemaLoader) {
        this(conversationAnalysisProperties, schemaLoader, LlmProviderAdapterRegistry.defaultRegistry());
    }

    public StructuredOutputNegotiator(SchemaLoader schemaLoader) {
        this(new ConversationAnalysisProperties(), schemaLoader, LlmProviderAdapterRegistry.defaultRegistry());
    }

    public StructuredOutputMode resolveMode(ResolvedLlmModel model, StructuredOutputContract contract) {
        LlmModelProperties.TaskOverride override = taskOverrideFor(model, contract.taskId());
        LlmModelProperties.Capabilities capabilities = capabilitiesOf(model);

        StructuredOutputMode baseMode;
        if (override != null && override.getStructuredOutput() != null) {
            baseMode = override.getStructuredOutput();
        } else if (capabilities != null && capabilities.getStructuredOutput() != null) {
            baseMode = capabilities.getStructuredOutput();
        } else {
            baseMode = providerAdapterRegistry.resolve(model).defaultStructuredOutputMode(model, contract);
        }

        if (baseMode == StructuredOutputMode.JSON_SCHEMA_STRICT
                && contract.respectGlobalStrictToggle()
                && !conversationAnalysisProperties.isStrictJsonSchema()) {
            return StructuredOutputMode.NONE;
        }
        return baseMode;
    }

    public StructuredModelSpec buildSpec(ResolvedLlmModel model, StructuredOutputContract contract) {
        StructuredOutputMode mode = resolveMode(model, contract);
        boolean omitMaxTokens = resolveOmitMaxTokens(model, contract, mode);
        String maxTokensSuffix = omitMaxTokens ? "|no-max" : "";
        return switch (mode) {
            case JSON_SCHEMA_STRICT -> {
                ResponseFormat responseFormat = StructuredJsonResponseFormat.fromClasspathSchema(
                        contract.schemaName(), contract.loadSchema(schemaLoader));
                yield StructuredModelSpec.builder()
                        .mode(mode)
                        .cacheSuffix("|" + contract.taskId() + "|json-schema" + maxTokensSuffix)
                        .responseFormat(responseFormat)
                        .strictJsonSchema(true)
                        .omitMaxTokens(omitMaxTokens)
                        .build();
            }
            case JSON_OBJECT_PROMPT_SCHEMA -> StructuredModelSpec.builder()
                    .mode(mode)
                    .cacheSuffix("|" + contract.taskId() + "|json-object" + maxTokensSuffix)
                    .responseFormat(StructuredJsonResponseFormat.jsonObject())
                    .strictJsonSchema(false)
                    .omitMaxTokens(omitMaxTokens)
                    .build();
            case PROMPT_ONLY_JSON -> StructuredModelSpec.builder()
                    .mode(mode)
                    .cacheSuffix("|" + contract.taskId() + "|prompt-schema" + maxTokensSuffix)
                    .responseFormat(null)
                    .strictJsonSchema(false)
                    .omitMaxTokens(omitMaxTokens)
                    .build();
            case NONE -> StructuredModelSpec.builder()
                    .mode(mode)
                    .cacheSuffix("|" + contract.taskId() + "|none" + maxTokensSuffix)
                    .responseFormat(null)
                    .strictJsonSchema(false)
                    .omitMaxTokens(omitMaxTokens)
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

    private static boolean resolveOmitMaxTokens(
            ResolvedLlmModel model,
            StructuredOutputContract contract,
            StructuredOutputMode mode) {
        LlmModelProperties.TaskOverride override = taskOverrideFor(model, contract.taskId());
        if (override != null && override.getOmitMaxTokens() != null) {
            return override.getOmitMaxTokens();
        }
        LlmModelProperties.Capabilities capabilities = capabilitiesOf(model);
        if (capabilities != null && capabilities.getOmitMaxTokens() != null) {
            return capabilities.getOmitMaxTokens();
        }
        return mode == StructuredOutputMode.PROMPT_ONLY_JSON
                || mode == StructuredOutputMode.JSON_OBJECT_PROMPT_SCHEMA;
    }

    private static LlmModelProperties.Capabilities capabilitiesOf(ResolvedLlmModel model) {
        if (model == null || model.getConfig() == null) {
            return null;
        }
        return model.getConfig().getCapabilities();
    }

    private static LlmModelProperties.TaskOverride taskOverrideFor(ResolvedLlmModel model, String taskId) {
        if (model == null
                || model.getConfig() == null
                || !StringUtils.hasText(taskId)
                || CollectionUtils.isEmpty(model.getConfig().getTaskOverrides())) {
            return null;
        }
        return model.getConfig().getTaskOverrides().get(taskId);
    }
}
