package com.khankiddo.learning.memory.vector;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.config.condition.OnGrammarErrorRagCondition;
import com.khankiddo.learning.rag.core.QdrantClientFactory;
import com.khankiddo.learning.rag.core.QdrantCollectionSupport;
import com.khankiddo.learning.rag.core.RagProperties;
import io.qdrant.client.QdrantClient;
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

    private static final String LOG_PREFIX = "微习惯记忆向量";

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
                    "{}: 初始化 Qdrant collection 失败 collection={} dimension={}",
                    LOG_PREFIX,
                    collectionName,
                    dimension,
                    ex);
        }
    }

    static void ensureCollection(QdrantClient client, String collectionName, int dimension)
            throws ExecutionException, InterruptedException {
        QdrantCollectionSupport.ensureCosineCollection(client, collectionName, dimension, LOG_PREFIX);
    }
}
