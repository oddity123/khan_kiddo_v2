package com.khankiddo.learning.rag.grammar;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.rag.core.RagMetadataKeys;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HybridGrammarRetrieverTest {

    @Mock
    private ObjectProvider<ContentRetriever> vectorRetrieverProvider;
    @Mock
    private ContentRetriever vectorRetriever;
    @Mock
    private ConversationAnalysisItemMapper itemMapper;

    @Test
    void fusesVectorAndKeywordHitsWithRrfAndDegradesGracefullyWithoutQdrant() {
        GrammarErrorRagProperties props = new GrammarErrorRagProperties();
        GrammarErrorDocumentBuilder builder = new GrammarErrorDocumentBuilder(
                PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json"));
        GrammarReranker passThrough = new DashScopeGrammarReranker(props, new ObjectMapper());
        HybridGrammarRetriever retriever = new HybridGrammarRetriever(
                props, vectorRetrieverProvider, itemMapper, builder, passThrough);

        Content shared = Content.from(TextSegment.from(
                "shared sentence",
                Metadata.from(Map.of(RagMetadataKeys.ANALYSIS_ID, "a1", RagMetadataKeys.SENTENCE_ID, "1"))));
        Content vectorOnly = Content.from(TextSegment.from(
                "vector only",
                Metadata.from(Map.of(RagMetadataKeys.ANALYSIS_ID, "a2", RagMetadataKeys.SENTENCE_ID, "2"))));

        when(vectorRetrieverProvider.getIfAvailable()).thenReturn(vectorRetriever);
        when(vectorRetriever.retrieve(any())).thenReturn(List.of(vectorOnly, shared));
        when(itemMapper.searchByUserIdAndKeywords(eq(1L), any(), anyInt())).thenReturn(List.of(
                ConversationAnalysisItem.builder()
                        .analysisId("a1").sentenceId(1L)
                        .originalSentence("Yesterday I spend time to study.")
                        .pointId("PAST_SIMPLE_DONE").errorPoint("spend").suggestion("spent")
                        .createdAt(LocalDateTime.now()).build()));

        List<Content> fused = retriever.retrieve(1L, "spend time", 5);
        assertEquals(2, fused.size());
        // shared 在两路都命中，RRF 分最高应排第一
        assertEquals("a1", fused.get(0).textSegment().metadata().getString(RagMetadataKeys.ANALYSIS_ID));

        // 无 Qdrant 时平滑退化为 MySQL 关键词检索
        when(vectorRetrieverProvider.getIfAvailable()).thenReturn(null);
        List<Content> keywordOnly = retriever.retrieve(1L, "spend time", 5);
        assertFalse(keywordOnly.isEmpty());
        assertEquals("a1", keywordOnly.get(0).textSegment().metadata().getString(RagMetadataKeys.ANALYSIS_ID));
    }

    @Test
    void dashScopeRerankerReordersWhenValidAndFallsBackWhenDisabled() throws Exception {
        GrammarErrorRagProperties props = new GrammarErrorRagProperties();
        DashScopeGrammarReranker reranker = new DashScopeGrammarReranker(props, new ObjectMapper());
        Content c0 = Content.from("first");
        Content c1 = Content.from("second");

        // 默认 disabled 直接保留原顺序
        assertEquals(List.of(c0, c1), reranker.rerank("query", List.of(c0, c1), 2));

        // 合法响应重排
        String json = """
                {"output":{"results":[{"index":1,"relevance_score":0.95},{"index":0,"relevance_score":0.42}]}}
                """;
        List<Content> reordered = reranker.reorder(List.of(c0, c1), json, 2);
        assertEquals("second", reordered.get(0).textSegment().text());
        assertEquals("first", reordered.get(1).textSegment().text());
        assertTrue(HybridGrammarRetriever.extractKeywords("我最近 spend time 错误").contains("spend"));
    }
}
