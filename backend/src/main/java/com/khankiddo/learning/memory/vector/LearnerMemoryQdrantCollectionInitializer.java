package com.khankiddo.learning.memory.vector;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.config.condition.OnGrammarErrorRagCondition;
import com.khankiddo.learning.rag.core.QdrantClientFactory;
import com.khankiddo.learning.rag.core.RagProperties;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;

/**
 * 应用启动时确保语义微习惯 Qdrant collection（learner_memories）存在。
 */
@Slf4j
@Component
@Conditional(OnGrammarErrorRagCondition.class)
@RequiredArgsConstructor
public class LearnerMemoryQdrantCollectionInitializer {

    private final QdrantClientFactory qdrantClientFactory;
    private final WeaknessMemoryProperties weaknessMemoryProperties;
    private final RagProperties ragProperties;

    @EventListener(ApplicationReadyEvent.class)
    public void ensureCollectionOnStartup() {
        String collectionName = weaknessMemoryProperties.getQdrantCollectionName();
        int dimension = ragProperties.getEmbeddingDimension();
        try (QdrantClient client = qdrantClientFactory.createClient()) {
            ensureCollection(client, collectionName, dimension);
        } catch (Exception ex) {
            log.error(
                    "微习惯记忆向量: 初始化 Qdrant collection 失败 collection={} dimension={}",
                    collectionName,
                    dimension,
                    ex);
        }
    }

    static void ensureCollection(QdrantClient client, String collectionName, int dimension)
            throws ExecutionException, InterruptedException {
        Boolean exists = client.collectionExistsAsync(collectionName).get();
        if (Boolean.TRUE.equals(exists)) {
            log.info("微习惯记忆向量: Qdrant collection 已存在 name={}", collectionName);
            return;
        }
        Collections.VectorParams vectorParams = Collections.VectorParams.newBuilder()
                .setSize(dimension)
                .setDistance(Collections.Distance.Cosine)
                .build();
        try {
            client.createCollectionAsync(collectionName, vectorParams).get();
            log.info(
                    "微习惯记忆向量: 已创建 Qdrant collection name={} dimension={} distance=Cosine",
                    collectionName,
                    dimension);
        } catch (ExecutionException ex) {
            if (isAlreadyExists(ex)) {
                log.info("微习惯记忆向量: Qdrant collection 已存在（并发创建）name={}", collectionName);
                return;
            }
            throw ex;
        }
    }

    private static boolean isAlreadyExists(ExecutionException ex) {
        Throwable cause = ex.getCause();
        if (!(cause instanceof StatusRuntimeException statusEx)) {
            return false;
        }
        return Status.Code.ALREADY_EXISTS.equals(statusEx.getStatus().getCode());
    }
}
