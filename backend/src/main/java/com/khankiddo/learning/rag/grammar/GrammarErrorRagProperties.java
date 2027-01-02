package com.khankiddo.learning.rag.grammar;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Data
@Component
@ConfigurationProperties(prefix = "app.grammar-error-rag")
public class GrammarErrorRagProperties {

    private boolean enabled = true;
    private Qdrant qdrant = new Qdrant();
    private Hybrid hybrid = new Hybrid();
    private Rerank rerank = new Rerank();
    private int retrievalMaxResults = 8;
    private double retrievalMinScore = 0.55;

    @Data
    public static class Qdrant {
        private String host;
        private int port = 6334;
        private String apiKey;
        private String collectionName = "grammar_errors";
        private boolean useTls = false;
    }

    @Data
    public static class Hybrid {
        private int rrfK = 60;
        private int vectorMaxResults = 8;
        private int keywordMaxResults = 8;
    }

    @Data
    public static class Rerank {
        private boolean enabled = false;
        private String baseUrl = "https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank";
        private String apiKey;
        private String model = "gte-rerank";
        private Duration timeout = Duration.ofSeconds(5);
    }
}
