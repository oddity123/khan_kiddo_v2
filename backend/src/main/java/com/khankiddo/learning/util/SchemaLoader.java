package com.khankiddo.learning.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 加载并缓存 classpath 下的 JSON Schema，供 LangChain4j response_format 使用。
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

    private final ConcurrentMap<String, String> cache = new ConcurrentHashMap<>();

    public String loadByPath(String classpathPath) {
        if (!StringUtils.hasText(classpathPath)) {
            throw new IllegalArgumentException("JSON Schema 路径不能为空");
        }
        String normalizedPath = classpathPath.trim();
        return cache.computeIfAbsent(normalizedPath, SchemaLoader::load);
    }

    public String getConversationAnalysisSchema() {
        return loadByPath(CONVERSATION_ANALYSIS_SCHEMA_PATH);
    }

    public String getConversationSeparationSchema() {
        return loadByPath(CONVERSATION_SEPARATION_SCHEMA_PATH);
    }

    public String getPhraseCardReviewSchema() {
        return loadByPath(PHRASE_CARD_REVIEW_SCHEMA_PATH);
    }

    public String getMemoryAssessmentSchema() {
        return loadByPath(MEMORY_ASSESSMENT_SCHEMA_PATH);
    }

    public String getMemoryConsolidationSchema() {
        return loadByPath(MEMORY_CONSOLIDATION_SCHEMA_PATH);
    }

    public String getUserSentenceMergeSchema() {
        return loadByPath(USER_SENTENCE_MERGE_SCHEMA_PATH);
    }

    public String getEducationalSummarySchema() {
        return loadByPath(EDUCATIONAL_SUMMARY_SCHEMA_PATH);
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
