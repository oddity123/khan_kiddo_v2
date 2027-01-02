package com.khankiddo.learning.ai.grammar;

import com.khankiddo.learning.rag.grammar.HybridGrammarRetriever;
import dev.langchain4j.rag.content.Content;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GrammarErrorSemanticSearchToolsTest {

    @Mock
    private HybridGrammarRetriever hybridRetriever;

    @Test
    void search_shouldDelegateToHybridRetrieverWithUserId() {
        when(hybridRetriever.retrieve(7L, "过去式", 3))
                .thenReturn(List.of(Content.from("I go to school yesterday. → 时态错误")));
        GrammarErrorSemanticSearchTools tools = new GrammarErrorSemanticSearchTools(hybridRetriever);

        String result = tools.searchSimilarGrammarErrors(7L, "过去式", 3);

        verify(hybridRetriever).retrieve(7L, "过去式", 3);
        assertTrue(result.contains("I go to school yesterday"));
    }

    @Test
    void search_shouldRejectBlankQuery() {
        GrammarErrorSemanticSearchTools tools = new GrammarErrorSemanticSearchTools(hybridRetriever);

        String result = tools.searchSimilarGrammarErrors(7L, "  ", null);

        assertTrue(result.contains("不能为空"));
    }

    @Test
    void formatContents_shouldReportEmpty() {
        assertTrue(GrammarErrorSemanticSearchTools.formatContents(List.of()).contains("未检索到"));
    }

    @Test
    void normalizeMaxResults_shouldClampToLimit() {
        assertNull(GrammarErrorSemanticSearchTools.normalizeMaxResults(null));
        assertNull(GrammarErrorSemanticSearchTools.normalizeMaxResults(0));
        assertEquals(10, GrammarErrorSemanticSearchTools.normalizeMaxResults(99));
        assertEquals(5, GrammarErrorSemanticSearchTools.normalizeMaxResults(5));
    }
}
