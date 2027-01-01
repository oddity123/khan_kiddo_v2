package com.khankiddo.learning.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.nio.charset.StandardCharsets;

/**
 * 加载 classpath 下的 JSON Schema（对话分析 / 对话分离），供 LangChain4j response_format 使用。
 */
@Slf4j
@Component
public class SchemaLoader {

    private static final String CONVERSATION_ANALYSIS_SCHEMA_PATH = "schemas/conversation-analysis-schema.json";
    private static final String CONVERSATION_SEPARATION_SCHEMA_PATH = "schemas/conversation-separation-schema.json";
    private static final String PHRASE_CARD_REVIEW_SCHEMA_PATH = "schemas/phrase-card-review-schema.json";
    private static final String MEMORY_ASSESSMENT_SCHEMA_PATH =
            "schemas/memory-assessment-schema.json";
    private static final String MEMORY_CONSOLIDATION_SCHEMA_PATH =
            "schemas/memory-consolidation-schema.json";
    private static final String USER_SENTENCE_MERGE_SCHEMA_PATH = "schemas/user-sentence-merge-schema.json";
    private static final String EDUCATIONAL_SUMMARY_SCHEMA_PATH = "schemas/educational-summary-schema.json";

    private volatile String conversationAnalysisSchema;
    private volatile String conversationSeparationSchema;
    private volatile String phraseCardReviewSchema;
    private volatile String memoryAssessmentSchema;
    private volatile String memoryConsolidationSchema;
    private volatile String userSentenceMergeSchema;
    private volatile String educationalSummarySchema;

    public String getConversationAnalysisSchema() {
        if (conversationAnalysisSchema == null) {
            conversationAnalysisSchema = load(CONVERSATION_ANALYSIS_SCHEMA_PATH);
        }
        return conversationAnalysisSchema;
    }

    public String getConversationSeparationSchema() {
        if (conversationSeparationSchema == null) {
            conversationSeparationSchema = load(CONVERSATION_SEPARATION_SCHEMA_PATH);
        }
        return conversationSeparationSchema;
    }

    public String getPhraseCardReviewSchema() {
        if (phraseCardReviewSchema == null) {
            phraseCardReviewSchema = load(PHRASE_CARD_REVIEW_SCHEMA_PATH);
        }
        return phraseCardReviewSchema;
    }

    public String getMemoryAssessmentSchema() {
        if (memoryAssessmentSchema == null) {
            memoryAssessmentSchema = load(MEMORY_ASSESSMENT_SCHEMA_PATH);
        }
        return memoryAssessmentSchema;
    }

    public String getMemoryConsolidationSchema() {
        if (memoryConsolidationSchema == null) {
            memoryConsolidationSchema = load(MEMORY_CONSOLIDATION_SCHEMA_PATH);
        }
        return memoryConsolidationSchema;
    }

    public String getUserSentenceMergeSchema() {
        if (userSentenceMergeSchema == null) {
            userSentenceMergeSchema = load(USER_SENTENCE_MERGE_SCHEMA_PATH);
        }
        return userSentenceMergeSchema;
    }

    public String getEducationalSummarySchema() {
        if (educationalSummarySchema == null) {
            educationalSummarySchema = load(EDUCATIONAL_SUMMARY_SCHEMA_PATH);
        }
        return educationalSummarySchema;
    }

    private static String load(String path) {
        try {
            ClassPathResource resource = new ClassPathResource(path);
            String content = StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
            log.info("已加载 JSON Schema: {} ({} 字符)", path, content.length());
            return content;
        } catch (Exception e) {
            throw new IllegalStateException("加载 JSON Schema 失败: " + path, e);
        }
    }
}
