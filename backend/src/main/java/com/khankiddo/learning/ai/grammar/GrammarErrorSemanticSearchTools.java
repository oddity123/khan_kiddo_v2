package com.khankiddo.learning.ai.grammar;

import com.khankiddo.learning.rag.grammar.HybridGrammarRetriever;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import dev.langchain4j.rag.content.Content;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 历史错句混合检索 Tool（Agentic RAG）：底层经 {@link HybridGrammarRetriever} 执行
 * Qdrant 向量 + MySQL 关键词并行召回、RRF 融合与可选 Rerank。
 */
@Slf4j
@Component("grammarErrorSemanticSearchTools")
@RequiredArgsConstructor
public class GrammarErrorSemanticSearchTools {

    private static final int MAX_RESULTS_LIMIT = 10;

    private final HybridGrammarRetriever hybridRetriever;

    @Tool(
            name = "search_similar_grammar_errors",
            value = "按语义相似度 + 关键词混合检索当前用户的历史错句记录（原句、错误点、建议）。"
                    + "适合围绕某个说法/句子/主题找相关历史错误，如「我说 go to school 那类句子错过吗」。"
                    + "查询词请用简洁的英文或中文短语描述句子内容或语法点。"
    )
    public String searchSimilarGrammarErrors(
            @ToolMemoryId Long userId,
            @P(name = "query", description = "检索内容，如句子片段、主题或语法点描述")
            String query,
            @P(name = "maxResults", required = false,
                    description = "可选。返回条数，默认 8，最大 10")
            Integer maxResults) {
        if (!StringUtils.hasText(query)) {
            return "检索内容不能为空，请提供句子片段、主题或语法点描述。";
        }
        List<Content> contents = hybridRetriever.retrieve(
                userId, query.trim(), normalizeMaxResults(maxResults));
        return formatContents(contents);
    }

    static Integer normalizeMaxResults(Integer maxResults) {
        if (maxResults == null || maxResults <= 0) {
            return null;
        }
        return Math.min(maxResults, MAX_RESULTS_LIMIT);
    }

    static String formatContents(List<Content> contents) {
        if (CollectionUtils.isEmpty(contents)) {
            return "未检索到相关历史错句。可能尚未完成对话分析，或该主题暂无记录。";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < contents.size(); i++) {
            builder.append("【相关历史错句 ").append(i + 1).append("】\n")
                    .append(contents.get(i).textSegment().text()).append("\n\n");
        }
        return builder.toString().trim();
    }
}
