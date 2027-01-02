package com.khankiddo.learning.rag.grammar;

import dev.langchain4j.rag.content.Content;

import java.util.List;

/**
 * 语法错句候选重排策略（如 DashScope gte-rerank，关闭或失败时回退原顺序）。
 */
public interface GrammarReranker {

    List<Content> rerank(String query, List<Content> candidates, int topN);
}
