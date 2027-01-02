package com.khankiddo.learning.rag.core;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Qdrant gRPC 连接配置（绑定到 {@code app.grammar-error-rag.qdrant}，供 {@link QdrantClientFactory} 复用，避免 core 反向依赖 grammar）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.grammar-error-rag.qdrant")
public class QdrantConnectionProperties {
    private String host;
    private int port = 6334;
    private String apiKey;
    private boolean useTls = false;
}
