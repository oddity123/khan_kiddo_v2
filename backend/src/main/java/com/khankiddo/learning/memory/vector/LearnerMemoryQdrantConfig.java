package com.khankiddo.learning.memory.vector;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.config.condition.OnGrammarErrorRagCondition;
import com.khankiddo.learning.rag.core.QdrantClientFactory;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.qdrant.QdrantEmbeddingStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

/**
 * 语义微习惯专用 Qdrant EmbeddingStore（与 grammar_errors collection 物理隔离）。
 */
@Configuration
@Conditional(OnGrammarErrorRagCondition.class)
@RequiredArgsConstructor
public class LearnerMemoryQdrantConfig {

    public static final String LEARNER_MEMORY_EMBEDDING_STORE = "learnerMemoryEmbeddingStore";

    private final WeaknessMemoryProperties weaknessMemoryProperties;
    private final QdrantClientFactory qdrantClientFactory;

    @Bean(LEARNER_MEMORY_EMBEDDING_STORE)
    public EmbeddingStore<TextSegment> learnerMemoryEmbeddingStore() {
        return QdrantEmbeddingStore.builder()
                .client(qdrantClientFactory.createClient())
                .collectionName(weaknessMemoryProperties.getQdrantCollectionName())
                .build();
    }
}
