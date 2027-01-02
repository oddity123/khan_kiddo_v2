package com.khankiddo.learning.memory.vector;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.config.condition.OnGrammarErrorRagCondition;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.rag.core.RagMetadataKeys;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 语义微习惯向量同步与检索服务（仅管理 learner_memories 集合）。
 * <p>
 * 确定性 UUID：更新时原地覆盖，状态流转为 ARCHIVED 或删除时直接 remove（0 Embedding 调用）。
 */
@Slf4j
@Service
@Conditional(OnGrammarErrorRagCondition.class)
public class LearnerMemoryVectorService {

    public static final String META_MEMORY_ID = "memory_id";
    public static final String META_STATUS = "status";
    public static final String META_POINT_ID = "point_id";

    private static final Set<MemoryStatus> INDEXABLE_STATUSES = EnumSet.of(
            MemoryStatus.NEW,
            MemoryStatus.ACTIVE,
            MemoryStatus.MASTERED);

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final WeaknessMemoryProperties properties;

    public LearnerMemoryVectorService(
            EmbeddingModel embeddingModel,
            @Qualifier(LearnerMemoryQdrantConfig.LEARNER_MEMORY_EMBEDDING_STORE)
            EmbeddingStore<TextSegment> embeddingStore,
            WeaknessMemoryProperties properties) {
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.properties = properties;
    }

    public static String deterministicPointId(Long memoryId) {
        return UUID.nameUUIDFromBytes(("learner-memory:" + memoryId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    public void syncAfterChange(WeaknessMemory memory) {
        if (memory == null || memory.getId() == null) {
            return;
        }
        try {
            MemoryStatus status = MemoryStatus.fromString(memory.getStatus());
            if (INDEXABLE_STATUSES.contains(status)) {
                upsert(memory);
            } else {
                remove(memory.getId());
            }
        } catch (Exception ex) {
            log.warn("learner memory vector sync failed memoryId={} status={}: {}",
                    memory.getId(), memory.getStatus(), ex.getMessage());
        }
    }

    public void upsert(WeaknessMemory memory) {
        if (memory == null || memory.getId() == null || memory.getUserId() == null) {
            return;
        }
        String text = buildEmbeddingText(memory);
        if (!StringUtils.hasText(text)) {
            return;
        }
        Map<String, Object> metadata = new HashMap<>();
        metadata.put(RagMetadataKeys.USER_ID, String.valueOf(memory.getUserId()));
        metadata.put(META_MEMORY_ID, String.valueOf(memory.getId()));
        metadata.put(META_STATUS, memory.getStatus() == null ? MemoryStatus.NEW.name() : memory.getStatus());
        if (StringUtils.hasText(memory.getPointId())) {
            metadata.put(META_POINT_ID, memory.getPointId().trim());
        }
        TextSegment segment = TextSegment.from(text, Metadata.from(metadata));
        Embedding embedding = embeddingModel.embed(segment).content();
        embeddingStore.addAll(
                List.of(deterministicPointId(memory.getId())),
                List.of(embedding),
                List.of(segment));
    }

    public void remove(Long memoryId) {
        if (memoryId == null) {
            return;
        }
        try {
            embeddingStore.remove(deterministicPointId(memoryId));
        } catch (Exception ex) {
            log.warn("learner memory vector remove failed memoryId={}: {}", memoryId, ex.getMessage());
        }
    }

    public List<Long> findRelevantMemoryIds(Long userId, String queryText, int limit) {
        return findRelevantMemoryIds(userId, queryText, null, limit);
    }

    public List<Long> findRelevantMemoryIds(
            Long userId,
            String queryText,
            Set<MemoryStatus> statuses,
            int limit) {
        if (userId == null || !StringUtils.hasText(queryText)) {
            return List.of();
        }
        int maxResults = limit > 0 ? limit : Math.max(1, properties.getVectorRetrievalMaxResults());
        try {
            Embedding queryEmbedding = embeddingModel.embed(queryText.trim()).content();
            Filter filter = MetadataFilterBuilder.metadataKey(RagMetadataKeys.USER_ID)
                    .isEqualTo(String.valueOf(userId));
            if (!CollectionUtils.isEmpty(statuses)) {
                List<String> statusValues = statuses.stream()
                        .map(Enum::name)
                        .toList();
                filter = filter.and(MetadataFilterBuilder.metadataKey(META_STATUS)
                        .isIn(statusValues));
            }
            EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                    .queryEmbedding(queryEmbedding)
                    .maxResults(maxResults)
                    .minScore(properties.getVectorRetrievalMinScore())
                    .filter(filter)
                    .build();
            List<EmbeddingMatch<TextSegment>> matches = embeddingStore.search(request).matches();
            if (CollectionUtils.isEmpty(matches)) {
                return List.of();
            }
            List<Long> ids = new ArrayList<>();
            for (EmbeddingMatch<TextSegment> match : matches) {
                TextSegment embedded = match.embedded();
                if (embedded == null || embedded.metadata() == null) {
                    continue;
                }
                String rawId = embedded.metadata().getString(META_MEMORY_ID);
                if (!StringUtils.hasText(rawId)) {
                    continue;
                }
                try {
                    long parsed = Long.parseLong(rawId.trim());
                    if (!ids.contains(parsed)) {
                        ids.add(parsed);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            return ids;
        } catch (Exception ex) {
            log.warn("learner memory vector search failed userId={}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    static String buildEmbeddingText(WeaknessMemory memory) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(memory.getTitle())) {
            sb.append(memory.getTitle().trim());
        }
        if (StringUtils.hasText(memory.getTriggerCue())) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(memory.getTriggerCue().trim());
        }
        if (StringUtils.hasText(memory.getCanonicalBad())) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(memory.getCanonicalBad().trim());
        }
        return sb.toString();
    }
}
