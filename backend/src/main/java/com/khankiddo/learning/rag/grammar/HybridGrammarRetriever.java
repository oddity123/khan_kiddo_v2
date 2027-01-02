package com.khankiddo.learning.rag.grammar;

import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.rag.core.RagMetadataKeys;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 混合语法错句检索器：
 * 并行执行 Qdrant 向量检索与 MySQL 关键词检索 → RRF（1 / (k + rank)）融合 → 可选 DashScope gte-rerank 重排。
 * 未配置 Qdrant 时平滑退化为纯 MySQL 关键词检索。
 */
@Slf4j
@Component
public class HybridGrammarRetriever {

    private static final int MAX_KEYWORDS = 6;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[a-zA-Z]{2,}|[\\u4e00-\\u9fa5]{2,}");
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were",
            "have", "has", "had", "not", "but", "you", "your", "me", "my", "is", "in", "on", "at", "to", "of",
            "什么", "哪些", "有没有", "怎么", "最近", "错误", "错句", "语法", "句子", "帮我", "查看", "查询", "关于", "出现");

    private final GrammarErrorRagProperties properties;
    private final ObjectProvider<ContentRetriever> vectorRetrieverProvider;
    private final ConversationAnalysisItemMapper itemMapper;
    private final GrammarErrorDocumentBuilder documentBuilder;
    private final GrammarReranker reranker;

    public HybridGrammarRetriever(
            GrammarErrorRagProperties properties,
            @Qualifier(GrammarErrorSemanticRetrieverConfig.GRAMMAR_ERROR_SEMANTIC_CONTENT_RETRIEVER)
            ObjectProvider<ContentRetriever> vectorRetrieverProvider,
            ConversationAnalysisItemMapper itemMapper,
            GrammarErrorDocumentBuilder documentBuilder,
            GrammarReranker reranker) {
        this.properties = properties;
        this.vectorRetrieverProvider = vectorRetrieverProvider;
        this.itemMapper = itemMapper;
        this.documentBuilder = documentBuilder;
        this.reranker = reranker;
    }

    public List<Content> retrieve(Long userId, String query, Integer maxResults) {
        if (userId == null || !StringUtils.hasText(query)) {
            return List.of();
        }
        String trimmedQuery = query.trim();
        int finalLimit = (maxResults != null && maxResults > 0)
                ? maxResults
                : Math.max(1, properties.getRetrievalMaxResults());
        int vectorLimit = Math.max(finalLimit, properties.getHybrid().getVectorMaxResults());
        int keywordLimit = Math.max(finalLimit, properties.getHybrid().getKeywordMaxResults());

        List<Content> vectorHits;
        List<Content> keywordHits;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<Content>> vectorFuture = executor.submit(
                    () -> searchVector(userId, trimmedQuery, vectorLimit));
            Future<List<Content>> keywordFuture = executor.submit(
                    () -> searchKeywords(userId, trimmedQuery, keywordLimit));
            vectorHits = safeGet(vectorFuture, "vector");
            keywordHits = safeGet(keywordFuture, "keyword");
        }

        List<Content> fused = fuseRrf(vectorHits, keywordHits, Math.max(1, properties.getHybrid().getRrfK()));
        if (fused.isEmpty()) {
            return List.of();
        }
        return reranker.rerank(trimmedQuery, fused, finalLimit);
    }

    private List<Content> searchVector(Long userId, String query, int limit) {
        ContentRetriever retriever = vectorRetrieverProvider != null ? vectorRetrieverProvider.getIfAvailable() : null;
        if (retriever == null) {
            return List.of();
        }
        try {
            List<Content> hits = retriever.retrieve(GrammarRagQuerySupport.query(userId, query, limit));
            return CollectionUtils.isEmpty(hits) ? List.of() : hits;
        } catch (Exception ex) {
            log.warn("hybrid vector search degraded userId={}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    private List<Content> searchKeywords(Long userId, String query, int limit) {
        List<String> keywords = extractKeywords(query);
        if (keywords.isEmpty()) {
            return List.of();
        }
        try {
            List<ConversationAnalysisItem> rows = itemMapper.searchByUserIdAndKeywords(
                    userId, keywords, Math.max(limit * 2, limit));
            if (CollectionUtils.isEmpty(rows)) {
                return List.of();
            }
            Map<String, List<ConversationAnalysisItem>> grouped = new LinkedHashMap<>();
            for (ConversationAnalysisItem row : rows) {
                String key = row.getAnalysisId() + ":" + row.getSentenceId();
                grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            }
            List<Content> contents = new ArrayList<>(Math.min(limit, grouped.size()));
            for (List<ConversationAnalysisItem> group : grouped.values()) {
                if (contents.size() >= limit) {
                    break;
                }
                ConversationAnalysisItem first = group.get(0);
                GrammarErrorSentenceDocument doc = GrammarErrorSentenceDocument.builder()
                        .userId(userId)
                        .analysisId(first.getAnalysisId())
                        .sentenceId(first.getSentenceId())
                        .items(group)
                        .createdAt(first.getCreatedAt())
                        .build();
                contents.add(Content.from(documentBuilder.build(doc)));
            }
            return contents;
        } catch (Exception ex) {
            log.warn("hybrid keyword search degraded userId={}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    static List<Content> fuseRrf(List<Content> vectorHits, List<Content> keywordHits, int rrfK) {
        Map<String, FusedEntry> entries = new LinkedHashMap<>();
        addRanked(entries, vectorHits, rrfK);
        addRanked(entries, keywordHits, rrfK);
        return entries.values().stream()
                .sorted(Comparator.comparingDouble(FusedEntry::score).reversed())
                .map(FusedEntry::content)
                .toList();
    }

    private static void addRanked(Map<String, FusedEntry> entries, List<Content> hits, int rrfK) {
        if (CollectionUtils.isEmpty(hits)) {
            return;
        }
        Set<String> seenInList = new LinkedHashSet<>();
        for (int i = 0; i < hits.size(); i++) {
            Content content = hits.get(i);
            if (content == null || content.textSegment() == null) {
                continue;
            }
            String key = dedupKey(content);
            if (!seenInList.add(key)) {
                continue;
            }
            double contribution = 1.0 / (rrfK + i + 1);
            entries.compute(key, (k, existing) -> existing == null
                    ? new FusedEntry(content, contribution)
                    : new FusedEntry(existing.content(), existing.score() + contribution));
        }
    }

    private static String dedupKey(Content content) {
        if (content.textSegment().metadata() != null) {
            String analysisId = content.textSegment().metadata().getString(RagMetadataKeys.ANALYSIS_ID);
            String sentenceId = content.textSegment().metadata().getString(RagMetadataKeys.SENTENCE_ID);
            if (StringUtils.hasText(analysisId) && StringUtils.hasText(sentenceId)) {
                return analysisId.trim() + ":" + sentenceId.trim();
            }
        }
        String text = content.textSegment().text();
        return text == null ? "" : text.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    static List<String> extractKeywords(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        Set<String> keywords = new LinkedHashSet<>();
        Matcher matcher = TOKEN_PATTERN.matcher(query.toLowerCase(Locale.ROOT));
        while (matcher.find() && keywords.size() < MAX_KEYWORDS) {
            String token = matcher.group().trim();
            if (!STOP_WORDS.contains(token)) {
                keywords.add(token);
            }
        }
        return new ArrayList<>(keywords);
    }

    private static List<Content> safeGet(Future<List<Content>> future, String channel) {
        try {
            return future.get();
        } catch (Exception ex) {
            log.warn("hybrid {} future failed: {}", channel, ex.getMessage());
            return List.of();
        }
    }

    private record FusedEntry(Content content, double score) {
    }
}
