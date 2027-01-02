package com.khankiddo.learning.rag.grammar;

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
 * 应用启动时确保语法错句 Qdrant collection 存在（LangChain4j 不会自动建表）。
 */
@Slf4j
@Component
@Conditional(OnGrammarErrorRagCondition.class)
@RequiredArgsConstructor
public class GrammarErrorQdrantCollectionInitializer {

    private static final String LOG_PREFIX = "语法错句 RAG";

    private final QdrantClientFactory qdrantClientFactory;
    private final GrammarErrorRagProperties grammarErrorRagProperties;
    private final RagProperties ragProperties;

    @EventListener(ApplicationReadyEvent.class)
    public void ensureCollectionOnStartup() {
        String collectionName = grammarErrorRagProperties.getQdrant().getCollectionName();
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
