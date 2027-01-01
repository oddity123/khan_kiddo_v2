package com.khankiddo.learning.llm;

import com.khankiddo.learning.util.SchemaLoader;

import java.util.function.Function;

/**
 * 业务任务级结构化输出契约（纯声明，不含厂商判断逻辑）。
 */
public record StructuredOutputContract(
        String taskId,
        String schemaName,
        Function<SchemaLoader, String> schemaExtractor,
        String rootObjectHint,
        String promptOnlyExtraRules,
        boolean respectGlobalStrictToggle) {

    public static final StructuredOutputContract CONVERSATION_SEPARATION = new StructuredOutputContract(
            "conversation-separation",
            StructuredJsonResponseFormat.SEPARATION_SCHEMA_NAME,
            SchemaLoader::getConversationSeparationSchema,
            "键为 messages（数组）",
            null,
            true);

    public static final StructuredOutputContract GRAMMAR_ANALYSIS = new StructuredOutputContract(
            "grammar-analysis",
            StructuredJsonResponseFormat.GRAMMAR_ANALYSIS_SCHEMA_NAME,
            SchemaLoader::getConversationAnalysisSchema,
            "键为 items（数组）",
            "- 仅包含有问题的句子；无问题句子不要出现在 items 中",
            true);

    public static final StructuredOutputContract PHRASE_CARD_REVIEW = standard(
            "phrase-review",
            StructuredJsonResponseFormat.PHRASE_CARD_REVIEW_SCHEMA_NAME,
            SchemaLoader::getPhraseCardReviewSchema,
            "键为 items（数组）");

    public static final StructuredOutputContract USER_SENTENCE_MERGE = standard(
            "sentence-merge",
            StructuredJsonResponseFormat.USER_SENTENCE_MERGE_SCHEMA_NAME,
            SchemaLoader::getUserSentenceMergeSchema,
            "键为 groups（二维整数数组）");

    public static final StructuredOutputContract EDUCATIONAL_SUMMARY = standard(
            "educational-summary",
            StructuredJsonResponseFormat.EDUCATIONAL_SUMMARY_SCHEMA_NAME,
            SchemaLoader::getEducationalSummarySchema,
            "键为 cards（数组）");

    public static StructuredOutputContract standard(
            String taskId,
            String schemaName,
            Function<SchemaLoader, String> schemaExtractor,
            String rootObjectHint) {
        return new StructuredOutputContract(
                taskId,
                schemaName,
                schemaExtractor,
                rootObjectHint,
                null,
                false);
    }

    public static StructuredOutputContract forPath(
            String taskId,
            String schemaName,
            String classpathSchemaPath,
            String rootObjectHint) {
        return forPath(taskId, schemaName, classpathSchemaPath, rootObjectHint, null, false);
    }

    public static StructuredOutputContract forPath(
            String taskId,
            String schemaName,
            String classpathSchemaPath,
            String rootObjectHint,
            String promptOnlyExtraRules,
            boolean respectGlobalStrictToggle) {
        return new StructuredOutputContract(
                taskId,
                schemaName,
                schemaLoader -> schemaLoader.loadByPath(classpathSchemaPath),
                rootObjectHint,
                promptOnlyExtraRules,
                respectGlobalStrictToggle);
    }

    public String loadSchema(SchemaLoader schemaLoader) {
        return schemaExtractor.apply(schemaLoader);
    }
}
