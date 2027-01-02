package com.khankiddo.learning.memory.consolidation;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.knowledge.PointDefinition;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.enums.MemoryType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryEventService;
import com.khankiddo.learning.memory.service.MemoryLifecycleService;
import com.khankiddo.learning.memory.service.MemoryMasteryService;
import com.khankiddo.learning.memory.vector.LearnerMemoryVectorService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 语义微习惯写时归并引擎：
 * 1) 确定性预查当前活跃/观察微习惯 + 本场可追踪错句 + 可选跨场相似错句；
 * 2) 固定 1 次结构化 LLM 调用决策 ADD / MERGE / UPDATE / NOOP；
 * 3) Java 层执行 itemId 归属校验、canonicalBad Grounding 回退、指针式 HIT 事件落库、
 *    活跃/观察池有界淘汰，并可选异步同步 Qdrant learner_memories 集合。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemoryConsolidationService {

    private static final int TITLE_MAX_LEN = 250;
    private static final int TRIGGER_CUE_MAX_LEN = 250;
    private static final int CANONICAL_BAD_MAX_LEN = 160;
    private static final int CANONICAL_SUBSTRING_MIN_LEN = 8;

    private final ConcurrentHashMap<Long, Object> userLocks = new ConcurrentHashMap<>();

    private final WeaknessMemoryProperties properties;
    private final ConversationAnalysisMapper analysisMapper;
    private final WeaknessMemoryMapper memoryMapper;
    private final MemoryEventMapper eventMapper;
    private final PointDictionary pointDictionary;
    private final MemoryConsolidationContextPrefetcher prefetcher;
    private final MemoryConsolidationLlmClient llmClient;
    private final MemoryEventService eventService;
    private final MemoryLifecycleService lifecycleService;
    private final MemoryMasteryService masteryService;
    private final ObjectProvider<LearnerMemoryVectorService> vectorServiceProvider;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    public List<Long> consolidateAnalysis(Long userId, String analysisId) {
        if (!properties.isEnabled() || !properties.isConsolidationEnabled()) {
            return List.of();
        }
        if (userId == null || !StringUtils.hasText(analysisId)) {
            return List.of();
        }
        String normalizedAnalysisId = analysisId.trim();
        Object lock = userLocks.computeIfAbsent(userId, k -> new Object());
        synchronized (lock) {
            return doConsolidateAnalysis(userId, normalizedAnalysisId);
        }
    }

    private List<Long> doConsolidateAnalysis(Long userId, String normalizedAnalysisId) {
        if (eventMapper.existsByUserIdAndAnalysisIdAndType(
                userId, normalizedAnalysisId, EvidenceType.HIT.name())) {
            log.debug("consolidation already applied userId={} analysisId={}, skipping",
                    userId, normalizedAnalysisId);
            return List.of();
        }
        Optional<ConversationAnalysis> analysisOpt =
                analysisMapper.findByAnalysisIdAndUserId(normalizedAnalysisId, userId);
        if (analysisOpt.isEmpty()) {
            return List.of();
        }

        MemoryConsolidationContextPrefetcher.ConsolidationContext context =
                prefetcher.prefetch(userId, normalizedAnalysisId);
        if (context == null || context.trackableItemsById().isEmpty()) {
            return List.of();
        }

        List<MemoryConsolidationResult.OperationDto> operations = llmClient.consolidate(context);
        if (CollectionUtils.isEmpty(operations)) {
            return List.of();
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime analysisTime = analysisOpt.get().getCreatedAt() != null
                ? analysisOpt.get().getCreatedAt()
                : now;

        List<Long> affectedIds = new ArrayList<>();
        Runnable work = () -> affectedIds.addAll(
                applyOperations(userId, normalizedAnalysisId, context.trackableItemsById(), operations, analysisTime, now));
        if (transactionManager != null) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> work.run());
        } else {
            work.run();
        }

        syncVectors(userId, affectedIds);
        return affectedIds;
    }

    List<Long> applyOperations(
            Long userId,
            String analysisId,
            Map<Long, ConversationAnalysisItem> validItemsById,
            List<MemoryConsolidationResult.OperationDto> operations,
            LocalDateTime analysisTime,
            LocalDateTime now) {
        Set<Long> affectedIds = new LinkedHashSet<>();

        for (MemoryConsolidationResult.OperationDto op : operations) {
            if (op == null || !StringUtils.hasText(op.getOp())) {
                continue;
            }
            String action = op.getOp().trim().toUpperCase(Locale.ROOT);
            if ("NOOP".equals(action)) {
                continue;
            }
            List<ConversationAnalysisItem> validItems = filterValidItems(op.getItemIds(), validItemsById);
            if (validItems.isEmpty()) {
                log.debug("consolidation dropped op={} with no valid itemIds analysisId={}", action, analysisId);
                continue;
            }

            ConversationAnalysisItem primaryItem = validItems.get(0);
            String anchorPointId = resolveAnchorPointId(op.getAnchorPointId(), validItems, primaryItem);
            PointDefinition pointDef = pointDictionary.pointsById().get(anchorPointId);
            String familyId = pointDef != null ? pointDef.familyId() : null;
            String memoryType = pointDef != null
                    ? MemoryType.fromChannel(pointDef.channel()).name()
                    : MemoryType.GRAMMAR.name();

            GroundedExample grounded = groundCanonicalExample(
                    op.getCanonicalBad(), op.getCanonicalGood(), validItems, primaryItem);

            switch (action) {
                case "ADD" -> {
                    String title = resolveTitle(op.getTitle(), pointDef, anchorPointId);
                    String triggerCue = TextSupport.truncate(TextSupport.trimToNull(op.getTriggerCue()), TRIGGER_CUE_MAX_LEN);
                    WeaknessMemory created = WeaknessMemory.builder()
                            .userId(userId)
                            .title(title)
                            .triggerCue(triggerCue)
                            .canonicalBad(grounded.bad())
                            .canonicalGood(grounded.good())
                            .memoryType(memoryType)
                            .familyId(familyId)
                            .pointId(anchorPointId)
                            .status(MemoryStatus.NEW.name())
                            .hitCount(0)
                            .recentHitCount(0)
                            .practicedCount(0)
                            .correctCount(0)
                            .masteryLevel(BigDecimal.ZERO)
                            .consecutiveCorrect(0)
                            .firstSeenAt(analysisTime)
                            .lastSeenAt(analysisTime)
                            .build();
                    memoryMapper.insert(created);
                    recordHitPointers(created.getId(), userId, analysisId, validItems, analysisTime);
                    refreshMemoryMetrics(userId, created.getId(), now);
                    affectedIds.add(created.getId());
                }
                case "MERGE", "UPDATE" -> {
                    Long targetId = op.getTargetMemoryId();
                    if (targetId == null || targetId <= 0) {
                        log.debug("consolidation dropped {} without valid targetMemoryId analysisId={}", action, analysisId);
                        continue;
                    }
                    Optional<WeaknessMemory> targetOpt = memoryMapper.findByIdAndUserId(targetId, userId);
                    if (targetOpt.isEmpty()) {
                        log.warn("consolidation ignored unowned targetMemoryId={} userId={} analysisId={}",
                                targetId, userId, analysisId);
                        continue;
                    }
                    WeaknessMemory target = targetOpt.get();
                    if (MemoryStatus.ARCHIVED.name().equals(target.getStatus())) {
                        log.debug("consolidation skipped {} memoryId={} status={}",
                                action, targetId, target.getStatus());
                        continue;
                    }
                    boolean shouldRefineMeta = "UPDATE".equals(action)
                            || !StringUtils.hasText(target.getTriggerCue());
                    if (shouldRefineMeta) {
                        String candidateTitle = TextSupport.truncate(TextSupport.trimToNull(op.getTitle()), TITLE_MAX_LEN);
                        if (StringUtils.hasText(candidateTitle)) {
                            target.setTitle(candidateTitle);
                        }
                        String candidateCue = TextSupport.truncate(TextSupport.trimToNull(op.getTriggerCue()), TRIGGER_CUE_MAX_LEN);
                        if (StringUtils.hasText(candidateCue)) {
                            target.setTriggerCue(candidateCue);
                        }
                    }
                    if (!StringUtils.hasText(target.getCanonicalBad()) || "UPDATE".equals(action)) {
                        target.setCanonicalBad(grounded.bad());
                        target.setCanonicalGood(grounded.good());
                    }
                    if (!StringUtils.hasText(target.getPointId())) {
                        target.setPointId(anchorPointId);
                        target.setFamilyId(familyId);
                    }
                    memoryMapper.updateMetricsAndStatus(target);
                    recordHitPointers(target.getId(), userId, analysisId, validItems, analysisTime);
                    refreshMemoryMetrics(userId, target.getId(), now);
                    affectedIds.add(target.getId());
                }
                default -> log.debug("consolidation ignored unknown op={} analysisId={}", action, analysisId);
            }
        }

        affectedIds.addAll(enforcePoolLimits(userId, MemoryStatus.ACTIVE, Math.max(1, properties.getMaxActiveMemories())));
        affectedIds.addAll(enforcePoolLimits(userId, MemoryStatus.NEW, Math.max(1, properties.getMaxCandidateMemories())));
        return new ArrayList<>(affectedIds);
    }

    private void recordHitPointers(
            Long memoryId,
            Long userId,
            String analysisId,
            List<ConversationAnalysisItem> validItems,
            LocalDateTime analysisTime) {
        for (ConversationAnalysisItem item : validItems) {
            eventService.recordHitPointer(memoryId, userId, analysisId, item.getId(), analysisTime);
        }
    }

    private void refreshMemoryMetrics(Long userId, Long memoryId, LocalDateTime now) {
        Optional<WeaknessMemory> memoryOpt = memoryMapper.findByIdAndUserId(memoryId, userId);
        if (memoryOpt.isEmpty()) {
            return;
        }
        WeaknessMemory memory = memoryOpt.get();
        int totalHits = eventMapper.countByMemoryIdAndType(memoryId, EvidenceType.HIT.name());
        LocalDateTime cutoff = now.minusDays(Math.max(1, properties.getRecentWindowDays()));
        int recentHits = eventMapper.countByMemoryIdAndTypeSince(memoryId, EvidenceType.HIT.name(), cutoff);
        int recentDistinctAnalyses = eventMapper.countDistinctAnalysesByMemoryIdAndTypeSince(
                memoryId, EvidenceType.HIT.name(), cutoff);
        LocalDateTime latestSeen = eventMapper
                .findLatestCreatedAtByMemoryIdAndType(memoryId, EvidenceType.HIT.name())
                .orElse(memory.getLastSeenAt() != null ? memory.getLastSeenAt() : now);

        String previousStatus = memory.getStatus();
        memory.setHitCount(totalHits);
        memory.setRecentHitCount(recentHits);
        memory.setLastSeenAt(latestSeen);
        lifecycleService.onHitRecorded(memory, recentDistinctAnalyses, now);
        memoryMapper.updateMetricsAndStatus(memory);

        if (MemoryStatus.MASTERED.name().equals(previousStatus)
                || (memory.getCorrectCount() != null && memory.getCorrectCount() > 0)) {
            masteryService.recalculateAndSave(memory, now);
        }
    }

    private List<Long> enforcePoolLimits(Long userId, MemoryStatus poolStatus, int limit) {
        int currentCount = memoryMapper.countByUserIdAndStatus(userId, poolStatus.name());
        int overflow = currentCount - limit;
        if (overflow <= 0) {
            return List.of();
        }
        List<WeaknessMemory> candidates = memoryMapper.findEvictionCandidates(userId, poolStatus.name(), overflow);
        if (CollectionUtils.isEmpty(candidates)) {
            return List.of();
        }
        List<Long> evicted = new ArrayList<>(candidates.size());
        for (WeaknessMemory candidate : candidates) {
            candidate.setStatus(MemoryStatus.ARCHIVED.name());
            candidate.setNextReviewAt(null);
            memoryMapper.updateMetricsAndStatus(candidate);
            evicted.add(candidate.getId());
        }
        return evicted;
    }

    private void syncVectors(Long userId, List<Long> affectedIds) {
        LearnerMemoryVectorService vectorService = vectorServiceProvider.getIfAvailable();
        if (vectorService == null || CollectionUtils.isEmpty(affectedIds)) {
            return;
        }
        for (Long memoryId : affectedIds) {
            memoryMapper.findByIdAndUserId(memoryId, userId)
                    .ifPresent(vectorService::syncAfterChange);
        }
    }

    private static List<ConversationAnalysisItem> filterValidItems(
            List<Long> itemIds,
            Map<Long, ConversationAnalysisItem> validItemsById) {
        if (CollectionUtils.isEmpty(itemIds)) {
            return List.of();
        }
        List<ConversationAnalysisItem> result = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        for (Long itemId : itemIds) {
            if (itemId == null || !seen.add(itemId)) {
                continue;
            }
            ConversationAnalysisItem item = validItemsById.get(itemId);
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }

    private String resolveAnchorPointId(
            String rawAnchor,
            List<ConversationAnalysisItem> validItems,
            ConversationAnalysisItem fallbackItem) {
        String candidate = TextSupport.trimToNull(rawAnchor);
        if (candidate != null) {
            boolean inItems = validItems.stream()
                    .anyMatch(item -> candidate.equalsIgnoreCase(item.getPointId()));
            if (inItems && pointDictionary.pointsById().containsKey(candidate)) {
                return candidate;
            }
        }
        return fallbackItem.getPointId() != null ? fallbackItem.getPointId().trim() : null;
    }

    private static String resolveTitle(String rawTitle, PointDefinition pointDef, String anchorPointId) {
        String trimmed = TextSupport.truncate(TextSupport.trimToNull(rawTitle), TITLE_MAX_LEN);
        if (StringUtils.hasText(trimmed)) {
            return trimmed;
        }
        if (pointDef != null && StringUtils.hasText(pointDef.titleZh())) {
            return pointDef.titleZh().trim();
        }
        return anchorPointId != null ? anchorPointId : "口语微习惯";
    }

    static GroundedExample groundCanonicalExample(
            String rawBad,
            String rawGood,
            List<ConversationAnalysisItem> validItems,
            ConversationAnalysisItem fallback) {
        String bad = TextSupport.trimToNull(rawBad);
        String good = TextSupport.trimToNull(rawGood);
        if (bad != null) {
            String normalizedBad = normalize(bad);
            if (normalizedBad.length() >= CANONICAL_SUBSTRING_MIN_LEN) {
                for (ConversationAnalysisItem item : validItems) {
                    String orig = TextSupport.trimToNull(item.getOriginalSentence());
                    if (orig != null && normalize(orig).contains(normalizedBad)) {
                        String resolvedBad = TextSupport.truncate(bad, CANONICAL_BAD_MAX_LEN);
                        String resolvedGood = good != null ? good : TextSupport.trimToNull(item.getSuggestion());
                        return new GroundedExample(resolvedBad, resolvedGood);
                    }
                }
            }
        }
        return new GroundedExample(
                TextSupport.truncate(TextSupport.trimToNull(fallback.getOriginalSentence()), CANONICAL_BAD_MAX_LEN),
                TextSupport.trimToNull(fallback.getSuggestion()));
    }

    private static String normalize(String text) {
        return text.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    record GroundedExample(String bad, String good) {
    }
}
