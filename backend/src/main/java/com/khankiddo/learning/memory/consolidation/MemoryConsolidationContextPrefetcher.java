package com.khankiddo.learning.memory.consolidation;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.knowledge.PointChannel;
import com.khankiddo.learning.knowledge.PointDefinition;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.rag.core.RagMetadataKeys;
import com.khankiddo.learning.rag.grammar.GrammarErrorSemanticRetrieverConfig;
import com.khankiddo.learning.rag.grammar.GrammarRagQuerySupport;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.*;

/**
 * 写时归并确定性预查装配器：
 * 1) 当前用户 NEW / ACTIVE / MASTERED 记忆列表（含 MASTERED 供复发唤醒）；
 * 2) 本场可追踪错句列表（带真实 itemId）；
 * 3) 可选：从 Qdrant grammar_errors 召回跨场相似历史错句（严格排除当前 analysisId）。
 */
@Slf4j
@Component
public class MemoryConsolidationContextPrefetcher {

    private final WeaknessMemoryProperties properties;
    private final WeaknessMemoryMapper memoryMapper;
    private final ConversationAnalysisItemMapper itemMapper;
    private final PointDictionary pointDictionary;
    private final ObjectProvider<ContentRetriever> grammarErrorRetrieverProvider;

    public MemoryConsolidationContextPrefetcher(
            WeaknessMemoryProperties properties,
            WeaknessMemoryMapper memoryMapper,
            ConversationAnalysisItemMapper itemMapper,
            PointDictionary pointDictionary,
            @Qualifier(GrammarErrorSemanticRetrieverConfig.GRAMMAR_ERROR_SEMANTIC_CONTENT_RETRIEVER)
            ObjectProvider<ContentRetriever> grammarErrorRetrieverProvider) {
        this.properties = properties;
        this.memoryMapper = memoryMapper;
        this.itemMapper = itemMapper;
        this.pointDictionary = pointDictionary;
        this.grammarErrorRetrieverProvider = grammarErrorRetrieverProvider;
    }

    public ConsolidationContext prefetch(Long userId, String analysisId) {
        List<ConversationAnalysisItem> allItems = itemMapper.findByAnalysisId(analysisId);
        if (CollectionUtils.isEmpty(allItems)) {
            return null;
        }
        int maxItems = Math.max(1, properties.getConsolidationMaxItemsPerAnalysis());
        Map<Long, ConversationAnalysisItem> trackableItemsById = new LinkedHashMap<>();
        for (ConversationAnalysisItem item : allItems) {
            if (trackableItemsById.size() >= maxItems) {
                break;
            }
            if (!isTrackable(item)) {
                continue;
            }
            trackableItemsById.put(item.getId(), item);
        }
        if (trackableItemsById.isEmpty()) {
            return null;
        }

        List<WeaknessMemory> existingMemories = memoryMapper.findConsolidationCandidatesByUserId(userId);
        if (existingMemories == null) {
            existingMemories = List.of();
        }
        List<String> crossSessionExamples = fetchCrossSessionExamples(
                userId, analysisId, new ArrayList<>(trackableItemsById.values()));

        return new ConsolidationContext(analysisId, existingMemories, trackableItemsById, crossSessionExamples);
    }

    private boolean isTrackable(ConversationAnalysisItem item) {
        if (item == null || item.getId() == null || !StringUtils.hasText(item.getPointId())) {
            return false;
        }
        if (!StringUtils.hasText(item.getOriginalSentence())) {
            return false;
        }
        PointDefinition point = pointDictionary.pointsById().get(item.getPointId().trim());
        return point != null && point.channel() != PointChannel.CHINESE && point.isMemoryTrackable();
    }

    private List<String> fetchCrossSessionExamples(
            Long userId,
            String currentAnalysisId,
            List<ConversationAnalysisItem> items) {
        ContentRetriever retriever = grammarErrorRetrieverProvider.getIfAvailable();
        int maxExamples = Math.max(0, properties.getConsolidationCrossSessionExamples());
        if (retriever == null || maxExamples == 0 || CollectionUtils.isEmpty(items)) {
            return List.of();
        }
        Set<String> seenQueries = new LinkedHashSet<>();
        Set<String> results = new LinkedHashSet<>();
        for (ConversationAnalysisItem item : items) {
            if (results.size() >= maxExamples) {
                break;
            }
            String sentence = item.getOriginalSentence().trim();
            if (!seenQueries.add(sentence.toLowerCase())) {
                continue;
            }
            try {
                List<Content> contents = retriever.retrieve(
                        GrammarRagQuerySupport.query(userId, sentence, maxExamples + 2));
                if (CollectionUtils.isEmpty(contents)) {
                    continue;
                }
                for (Content content : contents) {
                    if (results.size() >= maxExamples) {
                        break;
                    }
                    if (content == null || content.textSegment() == null) {
                        continue;
                    }
                    String hitAnalysisId = content.textSegment().metadata() != null
                            ? content.textSegment().metadata().getString(RagMetadataKeys.ANALYSIS_ID)
                            : null;
                    if (currentAnalysisId.equals(hitAnalysisId)) {
                        continue;
                    }
                    String text = content.textSegment().text();
                    if (StringUtils.hasText(text)) {
                        results.add(text.trim().replace('\n', ' '));
                    }
                }
            } catch (Exception ex) {
                log.debug("cross-session grammar error retrieve skipped analysisId={}: {}",
                        currentAnalysisId, ex.getMessage());
            }
        }
        return new ArrayList<>(results);
    }

    public record ConsolidationContext(
            String analysisId,
            List<WeaknessMemory> existingMemories,
            Map<Long, ConversationAnalysisItem> trackableItemsById,
            List<String> crossSessionExamples
    ) {
    }
}
