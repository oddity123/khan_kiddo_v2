package com.khankiddo.learning.rag.core;

import com.khankiddo.learning.config.condition.OnGrammarErrorRagCondition;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 构建与 LangChain4j {@link dev.langchain4j.store.embedding.qdrant.QdrantEmbeddingStore} 一致的 gRPC 客户端。
 */
@Component
@Conditional(OnGrammarErrorRagCondition.class)
public class QdrantClientFactory {

    private final QdrantConnectionProperties qdrantProperties;

    public QdrantClientFactory(QdrantConnectionProperties qdrantProperties) {
        this.qdrantProperties = qdrantProperties;
    }

    public QdrantClient createClient() {
        QdrantGrpcClient.Builder builder = QdrantGrpcClient.newBuilder(
                qdrantProperties.getHost().trim(),
                qdrantProperties.getPort(),
                qdrantProperties.isUseTls());
        if (StringUtils.hasText(qdrantProperties.getApiKey())) {
            builder.withApiKey(qdrantProperties.getApiKey().trim());
        }
        return new QdrantClient(builder.build());
    }
}
