package com.khankiddo.learning.rag.grammar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.rag.content.Content;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DashScope Text Rerank 实现（复用 QWEN_API_KEY；默认关闭，异常平滑降级回退 RRF 顺序）。
 */
@Slf4j
@Component
public class DashScopeGrammarReranker implements GrammarReranker {

    private final GrammarErrorRagProperties properties;
    private final ObjectMapper objectMapper;

    public DashScopeGrammarReranker(GrammarErrorRagProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<Content> rerank(String query, List<Content> candidates, int topN) {
        if (CollectionUtils.isEmpty(candidates) || topN <= 0) {
            return List.of();
        }
        int cappedTopN = Math.min(topN, candidates.size());
        GrammarErrorRagProperties.Rerank cfg = properties.getRerank();
        if (cfg == null
                || !cfg.isEnabled()
                || !StringUtils.hasText(cfg.getApiKey())
                || !StringUtils.hasText(cfg.getBaseUrl())
                || !StringUtils.hasText(query)
                || candidates.size() <= 1) {
            return candidates.subList(0, cappedTopN);
        }

        try {
            List<String> documents = candidates.stream()
                    .map(c -> c.textSegment() == null ? "" : c.textSegment().text())
                    .toList();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", cfg.getModel());
            body.put("input", Map.of("query", query.trim(), "documents", documents));
            body.put("parameters", Map.of("top_n", cappedTopN, "return_documents", false));

            RestClient client = buildClient(cfg.getTimeout());
            String raw = client.post()
                    .uri(cfg.getBaseUrl().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer " + cfg.getApiKey().trim())
                    .body(body)
                    .retrieve()
                    .body(String.class);

            return reorder(candidates, raw, cappedTopN);
        } catch (Exception ex) {
            log.warn("DashScope rerank failed, falling back to RRF order: {}", ex.getMessage());
            return candidates.subList(0, cappedTopN);
        }
    }

    List<Content> reorder(List<Content> candidates, String responseBody, int topN) throws Exception {
        if (!StringUtils.hasText(responseBody)) {
            return candidates.subList(0, Math.min(topN, candidates.size()));
        }
        JsonNode root = objectMapper.readTree(responseBody);
        JsonNode results = root.path("output").path("results");
        if (!results.isArray() || results.isEmpty()) {
            return candidates.subList(0, Math.min(topN, candidates.size()));
        }
        List<RankedIndex> ranked = new ArrayList<>();
        for (JsonNode node : results) {
            int idx = node.path("index").asInt(-1);
            double score = node.path("relevance_score").asDouble(0.0);
            if (idx >= 0 && idx < candidates.size()) {
                ranked.add(new RankedIndex(idx, score));
            }
        }
        if (ranked.isEmpty()) {
            return candidates.subList(0, Math.min(topN, candidates.size()));
        }
        ranked.sort(Comparator.comparingDouble(RankedIndex::score).reversed());
        List<Content> out = new ArrayList<>(Math.min(topN, ranked.size()));
        for (RankedIndex entry : ranked) {
            if (out.size() >= topN) {
                break;
            }
            out.add(candidates.get(entry.index()));
        }
        return out;
    }

    private RestClient buildClient(Duration timeout) {
        int millis = (int) Math.max(500L, (timeout != null ? timeout : Duration.ofSeconds(5)).toMillis());
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.min(millis, 3000));
        factory.setReadTimeout(millis);
        return RestClient.builder().requestFactory(factory).build();
    }

    private record RankedIndex(int index, double score) {
    }
}
