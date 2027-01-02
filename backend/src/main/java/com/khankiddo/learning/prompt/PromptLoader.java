package com.khankiddo.learning.prompt;

import com.khankiddo.learning.util.TextSupport;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.FileCopyUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 加载并缓存 classpath 下按功能分目录的 prompt 模板（{@code templates/prompts/} 下各功能子目录），
 * 便于与 LangChain4j AiService 组合。
 */
@Component
public class PromptLoader {

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String getSystemPromptConversationAnalysis() {
        return readPrompt("grammar-analysis/system.txt");
    }

    public String getSystemPromptConversationSeparation() {
        return readPrompt("conversation-separation/system.txt");
    }

    public String getSystemPromptEducationalSummary() {
        return readPrompt("educational-summary/system.txt");
    }

    public String getConversationAnalysisTemplate() {
        return readPrompt("grammar-analysis/user.txt");
    }

    public String getConversationSeparationTemplate() {
        return readPrompt("conversation-separation/user.txt");
    }

    public String getEducationalSummaryTemplate() {
        return readPrompt("educational-summary/user.txt");
    }

    public String getSystemPromptPhraseCardReview() {
        return readPrompt("phrase-card-review/system.txt");
    }

    public String getPhraseCardReviewTemplate() {
        return readPrompt("phrase-card-review/user.txt");
    }

    public String getSystemPromptGrowthCardMint() {
        return readPrompt("growth-card-mint/system.txt");
    }

    public String getGrowthCardMintTemplate() {
        return readPrompt("growth-card-mint/user.txt");
    }

    public String getPracticePromptTemplate() {
        return readPrompt("practice-recap/template.txt");
    }

    public String getSystemPromptUserSentenceMerge() {
        return readPrompt("user-sentence-merge/system.txt");
    }

    public String getUserSentenceMergeTemplate() {
        return readPrompt("user-sentence-merge/user.txt");
    }

    public String getSystemPromptMemoryAssessment() {
        return readPrompt("memory-assessment/system.txt");
    }

    public String getMemoryAssessmentTemplate() {
        return readPrompt("memory-assessment/user.txt");
    }

    public String getSystemPromptMemoryConsolidation() {
        return readPrompt("memory-consolidation/system.txt");
    }

    public String getMemoryConsolidationTemplate() {
        return readPrompt("memory-consolidation/user.txt");
    }

    public String fillTemplate(String template, String placeholder, String value) {
        return template.replace("{" + placeholder + "}", TextSupport.nullToEmpty(value));
    }

    private String readPrompt(String relativePath) {
        return cache.computeIfAbsent(relativePath, this::loadPrompt);
    }

    private String loadPrompt(String relativePath) {
        ClassPathResource resource = new ClassPathResource("templates/prompts/" + relativePath);
        try (InputStream inputStream = resource.getInputStream()) {
            byte[] bytes = FileCopyUtils.copyToByteArray(inputStream);
            String content = new String(bytes, StandardCharsets.UTF_8);
            if (StringUtils.hasText(content)) {
                return content;
            }
            throw new IllegalStateException("提示词模板为空: " + relativePath);
        } catch (IOException e) {
            throw new IllegalStateException("读取提示词模板失败: " + relativePath, e);
        }
    }
}
