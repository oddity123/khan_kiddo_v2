package com.khankiddo.learning.memory.assessment;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.conversation.ConversationTranscriptSupport;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryEventService;
import com.khankiddo.learning.memory.service.MemoryMasteryService;
import com.khankiddo.learning.memory.service.MemoryPriorityService;
import com.khankiddo.learning.memory.vector.LearnerMemoryVectorService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.prompt.PracticePromptMeta;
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
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 分析完成后的智能回检与自然语境迁移评估服务（纯事件驱动，无 Session 表）：
 * 1) Tier 1：解析对话内的 [KK_META v1 ...] 标记，优先纳入定向带练目标 memoryIds；
 * 2) Tier 2：分块语义召回（Qdrant 下推 status=ACTIVE 过滤，覆盖首中尾）+ 触发词/错例英文关键词融合；
 * 3) Tier 3：剩余槽位回退到 MemoryPriorityService；
 * 4) 单次结构化 LLM 评估 + Java 引文落盘校验 + memory_event 落库 + Mastery 重算 + Qdrant 同步。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemoryAssessmentService {

    private static final int RRF_K = 60;
    private static final Pattern EN_TOKEN = Pattern.compile("[a-zA-Z]{3,}");
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were",
            "have", "has", "had", "not", "but", "you", "your", "they", "them", "their",
            "she", "her", "him", "his", "its", "our", "out", "about", "into", "when",
            "what", "where", "which", "who", "how", "why", "will", "would", "can", "could",
            "should", "just", "very", "also", "then", "than", "some", "any", "more", "most",
            "after", "before", "because", "there", "here", "been", "being", "does", "did");

    private final WeaknessMemoryProperties properties;
    private final ConversationAnalysisMapper analysisMapper;
    private final ConversationAnalysisItemMapper itemMapper;
    private final WeaknessMemoryMapper memoryMapper;
    private final MemoryEventMapper eventMapper;
    private final MemoryPriorityService priorityService;
    private final MemoryEventService eventService;
    private final MemoryMasteryService masteryService;
    private final MemoryAssessmentLlmClient llmClient;
    private final ObjectProvider<LearnerMemoryVectorService> vectorServiceProvider;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    public void assessAfterAnalysis(Long userId, String analysisId) {
        if (!properties.isEnabled() || !properties.isAssessmentEnabled()) {
            return;
        }
        if (userId == null || !StringUtils.hasText(analysisId)) {
            return;
        }
        String normalizedAnalysisId = analysisId.trim();
        if (eventMapper.existsByUserIdAndAnalysisIdAndTypes(
                userId,
                normalizedAnalysisId,
                List.of(EvidenceType.TRANSFER_SUCCESS.name(), EvidenceType.PROMPTED_CORRECT.name()))) {
            log.debug("assessment already applied for analysisId={} userId={}, skipping", normalizedAnalysisId, userId);
            return;
        }
        Optional<ConversationAnalysis> analysisOpt =
                analysisMapper.findByAnalysisIdAndUserId(normalizedAnalysisId, userId);
        if (analysisOpt.isEmpty() || !StringUtils.hasText(analysisOpt.get().getConversationContent())) {
            return;
        }

        String rawContent = analysisOpt.get().getConversationContent();
        String cleanedTranscript = ConversationTranscriptSupport.extractCleanTranscript(
                rawContent, properties.getAssessmentMaxTranscriptChars());
        List<String> cleanUserUtterances = ConversationTranscriptSupport.extractCleanUserUtterances(rawContent);
        if (!StringUtils.hasText(cleanedTranscript) || cleanUserUtterances.isEmpty()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> promptMetaMemoryIds = ConversationTranscriptSupport.extractPromptMeta(rawContent)
                .map(PracticePromptMeta::memoryIds)
                .filter(ids -> !CollectionUtils.isEmpty(ids))
                .orElse(List.of());

        int maxTargets = Math.max(1, properties.getAssessmentMaxTargets());
        Map<Long, TargetSpec> targetsByMemoryId = buildTargets(
                userId, normalizedAnalysisId, cleanUserUtterances, promptMetaMemoryIds, maxTargets, now);
        if (targetsByMemoryId.isEmpty()) {
            return;
        }

        List<MemoryAssessmentLlmClient.AssessmentTarget> llmTargets = targetsByMemoryId.values().stream()
                .map(t -> new MemoryAssessmentLlmClient.AssessmentTarget(
                        t.memory(), t.fromPracticePrompt(), t.stage2Errors()))
                .toList();

        List<MemoryAssessmentResult.EvaluationDto> rawEvaluations = llmClient.evaluate(
                new MemoryAssessmentLlmClient.AssessmentPromptContext(
                        normalizedAnalysisId, llmTargets, cleanedTranscript));
        if (CollectionUtils.isEmpty(rawEvaluations)) {
            return;
        }

        Set<Long> updatedMemoryIds = new LinkedHashSet<>();
        Runnable applyWork = () -> updatedMemoryIds.addAll(applyEvaluations(
                userId,
                normalizedAnalysisId,
                targetsByMemoryId,
                rawEvaluations,
                cleanUserUtterances,
                now));
        if (transactionManager != null) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> applyWork.run());
        } else {
            applyWork.run();
        }

        LearnerMemoryVectorService vectorService = vectorServiceProvider != null
                ? vectorServiceProvider.getIfAvailable()
                : null;
        if (vectorService != null) {
            for (Long memoryId : updatedMemoryIds) {
                memoryMapper.findByIdAndUserId(memoryId, userId)
                        .ifPresent(vectorService::syncAfterChange);
            }
        }
    }

    private Map<Long, TargetSpec> buildTargets(
            Long userId,
            String analysisId,
            List<String> cleanUserUtterances,
            List<Long> promptMetaMemoryIds,
            int maxTargets,
            LocalDateTime now) {
        Map<Long, List<ConversationAnalysisItem>> errorsByMemoryId = loadErrorsByMemoryId(userId, analysisId);
        Map<Long, TargetSpec> targets = new LinkedHashMap<>();
        Set<Long> includedMemoryIds = new LinkedHashSet<>();

        // Tier 1: 来自 [KK_META v1 ...] 的定向带练目标
        if (!CollectionUtils.isEmpty(promptMetaMemoryIds)) {
            List<Long> distinctIds = promptMetaMemoryIds.stream()
                    .filter(id -> id != null && id > 0)
                    .distinct()
                    .toList();
            if (!distinctIds.isEmpty()) {
                List<WeaknessMemory> promptMemories = memoryMapper.findByUserIdAndIds(userId, distinctIds);
                if (!CollectionUtils.isEmpty(promptMemories)) {
                    for (WeaknessMemory memory : promptMemories) {
                        if (targets.size() >= maxTargets) {
                            break;
                        }
                        if (MemoryStatus.ARCHIVED.name().equals(memory.getStatus())) {
                            continue;
                        }
                        if (includedMemoryIds.add(memory.getId())) {
                            targets.put(memory.getId(), new TargetSpec(
                                    memory,
                                    true,
                                    errorsForMemory(memory, errorsByMemoryId)));
                        }
                    }
                }
            }
        }

        // Tier 2: 分块语义召回（下推 status=ACTIVE）+ 关键词匹配融合
        int remaining = maxTargets - targets.size();
        if (remaining > 0) {
            List<WeaknessMemory> activeMemories = memoryMapper.findByUserId(userId, List.of(MemoryStatus.ACTIVE.name()));
            if (!CollectionUtils.isEmpty(activeMemories)) {
                Map<Long, WeaknessMemory> activeById = new LinkedHashMap<>();
                for (WeaknessMemory m : activeMemories) {
                    activeById.put(m.getId(), m);
                }
                List<Long> rankedCandidateIds = fuseSemanticAndKeywordCandidates(
                        userId, cleanUserUtterances, activeMemories, remaining + 2);
                for (Long memoryId : rankedCandidateIds) {
                    if (targets.size() >= maxTargets) {
                        break;
                    }
                    WeaknessMemory memory = activeById.get(memoryId);
                    if (memory == null || !includedMemoryIds.add(memoryId)) {
                        continue;
                    }
                    targets.put(memoryId, new TargetSpec(
                            memory,
                            false,
                            errorsForMemory(memory, errorsByMemoryId)));
                }
            }
        }

        // Tier 3: 优先级兜底补齐
        remaining = maxTargets - targets.size();
        if (remaining > 0) {
            List<WeaknessMemory> extra = priorityService.selectDailyTargets(
                    userId, includedMemoryIds, remaining, now);
            for (WeaknessMemory memory : extra) {
                if (targets.size() >= maxTargets) {
                    break;
                }
                if (includedMemoryIds.add(memory.getId())) {
                    targets.put(memory.getId(), new TargetSpec(
                            memory,
                            false,
                            errorsForMemory(memory, errorsByMemoryId)));
                }
            }
        }
        return targets;
    }

    private List<Long> fuseSemanticAndKeywordCandidates(
            Long userId,
            List<String> cleanUserUtterances,
            List<WeaknessMemory> activeMemories,
            int perQueryLimit) {
        Map<Long, Double> rrfScores = new HashMap<>();

        // 2a. 分块语义召回（覆盖首中尾，无 1500 字截断盲区）
        LearnerMemoryVectorService vectorService = vectorServiceProvider != null
                ? vectorServiceProvider.getIfAvailable()
                : null;
        if (vectorService != null) {
            List<String> chunks = buildRepresentativeChunks(
                    cleanUserUtterances,
                    Math.max(1, properties.getAssessmentMaxChunkQueries()),
                    Math.max(80, properties.getAssessmentChunkMaxChars()));
            Set<MemoryStatus> statusFilter = Set.of(MemoryStatus.ACTIVE);
            for (String chunk : chunks) {
                List<Long> hitIds = vectorService.findRelevantMemoryIds(userId, chunk, statusFilter, perQueryLimit);
                accumulateRrf(rrfScores, hitIds);
            }
        }

        // 2b. 英文触发词/错例关键词轻量匹配（补偿纯向量对短语法结构的漏召回）
        String fullUserLower = String.join(" ", cleanUserUtterances).toLowerCase(Locale.ROOT);
        List<Map.Entry<Long, Integer>> kwMatches = new ArrayList<>();
        for (WeaknessMemory memory : activeMemories) {
            int hits = countKeywordHits(memory, fullUserLower);
            if (hits > 0) {
                kwMatches.add(Map.entry(memory.getId(), hits));
            }
        }
        kwMatches.sort(Comparator.<Map.Entry<Long, Integer>>comparingInt(Map.Entry::getValue).reversed()
                .thenComparingLong(Map.Entry::getKey));
        List<Long> kwIds = kwMatches.stream().map(Map.Entry::getKey).toList();
        accumulateRrf(rrfScores, kwIds);

        return rrfScores.entrySet().stream()
                .sorted(Comparator.<Map.Entry<Long, Double>>comparingDouble(Map.Entry::getValue).reversed()
                        .thenComparingLong(Map.Entry::getKey))
                .map(Map.Entry::getKey)
                .toList();
    }

    static List<String> buildRepresentativeChunks(List<String> utterances, int maxChunks, int chunkMaxChars) {
        if (CollectionUtils.isEmpty(utterances) || maxChunks <= 0) {
            return List.of();
        }
        List<String> grouped = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String u : utterances) {
            if (!StringUtils.hasText(u)) {
                continue;
            }
            String trimmed = u.trim();
            if (buf.length() > 0 && buf.length() + 1 + trimmed.length() > chunkMaxChars) {
                grouped.add(buf.toString());
                buf.setLength(0);
            }
            if (trimmed.length() > chunkMaxChars) {
                if (buf.length() > 0) {
                    grouped.add(buf.toString());
                    buf.setLength(0);
                }
                grouped.add(trimmed.substring(0, chunkMaxChars));
            } else {
                if (buf.length() > 0) {
                    buf.append('\n');
                }
                buf.append(trimmed);
            }
        }
        if (buf.length() > 0) {
            grouped.add(buf.toString());
        }
        if (grouped.size() <= maxChunks) {
            return grouped;
        }
        List<String> sampled = new ArrayList<>(maxChunks);
        for (int i = 0; i < maxChunks; i++) {
            int idx = (int) Math.round(i * (grouped.size() - 1.0) / (maxChunks - 1.0));
            String candidate = grouped.get(idx);
            if (!sampled.contains(candidate)) {
                sampled.add(candidate);
            }
        }
        return sampled;
    }

    private static int countKeywordHits(WeaknessMemory memory, String fullUserLower) {
        Set<String> tokens = new LinkedHashSet<>();
        collectEnglishTokens(memory.getTitle(), tokens);
        collectEnglishTokens(memory.getTriggerCue(), tokens);
        collectEnglishTokens(memory.getCanonicalBad(), tokens);
        if (tokens.isEmpty()) {
            return 0;
        }
        int hits = 0;
        for (String token : tokens) {
            if (fullUserLower.contains(token)) {
                hits++;
            }
        }
        return hits;
    }

    private static void collectEnglishTokens(String text, Set<String> sink) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        Matcher matcher = EN_TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String tok = matcher.group();
            if (!STOP_WORDS.contains(tok)) {
                sink.add(tok);
            }
        }
    }

    private static void accumulateRrf(Map<Long, Double> scores, List<Long> rankedIds) {
        if (CollectionUtils.isEmpty(rankedIds)) {
            return;
        }
        for (int i = 0; i < rankedIds.size(); i++) {
            Long id = rankedIds.get(i);
            if (id != null) {
                scores.merge(id, 1.0 / (RRF_K + i + 1), Double::sum);
            }
        }
    }

    private Map<Long, List<ConversationAnalysisItem>> loadErrorsByMemoryId(Long userId, String analysisId) {
        List<ConversationAnalysisItem> allItems = itemMapper.findByAnalysisId(analysisId);
        Map<Long, ConversationAnalysisItem> itemsById = new LinkedHashMap<>();
        if (!CollectionUtils.isEmpty(allItems)) {
            for (ConversationAnalysisItem item : allItems) {
                if (item != null && item.getId() != null) {
                    itemsById.put(item.getId(), item);
                }
            }
        }
        Map<Long, List<ConversationAnalysisItem>> errorsByMemoryId = new LinkedHashMap<>();
        List<MemoryEvent> analysisEvents = eventMapper.findByUserIdAndAnalysisId(userId, analysisId);
        if (!CollectionUtils.isEmpty(analysisEvents) && !itemsById.isEmpty()) {
            for (MemoryEvent ev : analysisEvents) {
                if (ev == null
                        || !EvidenceType.HIT.name().equals(ev.getEventType())
                        || ev.getMemoryId() == null
                        || ev.getAnalysisItemId() == null) {
                    continue;
                }
                ConversationAnalysisItem matchedItem = itemsById.get(ev.getAnalysisItemId());
                if (matchedItem != null) {
                    errorsByMemoryId.computeIfAbsent(ev.getMemoryId(), k -> new ArrayList<>()).add(matchedItem);
                }
            }
        }
        return errorsByMemoryId;
    }

    private static List<ConversationAnalysisItem> errorsForMemory(
            WeaknessMemory memory,
            Map<Long, List<ConversationAnalysisItem>> errorsByMemoryId) {
        if (memory == null || memory.getId() == null) {
            return List.of();
        }
        return errorsByMemoryId.getOrDefault(memory.getId(), List.of());
    }

    private Set<Long> applyEvaluations(
            Long userId,
            String analysisId,
            Map<Long, TargetSpec> targetsByMemoryId,
            List<MemoryAssessmentResult.EvaluationDto> rawEvaluations,
            List<String> cleanUserUtterances,
            LocalDateTime now) {
        Set<Long> updatedMemoryIds = new LinkedHashSet<>();

        for (MemoryAssessmentResult.EvaluationDto eval : rawEvaluations) {
            if (eval == null || eval.getTargetMemoryId() == null) {
                continue;
            }
            TargetSpec target = targetsByMemoryId.get(eval.getTargetMemoryId());
            if (target == null) {
                log.debug("assessment ignored unknown targetMemoryId={} analysisId={}",
                        eval.getTargetMemoryId(), analysisId);
                continue;
            }

            MemoryAssessmentOutcome outcome = MemoryAssessmentOutcome.fromStringOrNull(eval.getOutcome());
            if (outcome == null || outcome == MemoryAssessmentOutcome.NO_OPPORTUNITY) {
                continue;
            }
            String quote = TextSupport.trimToNull(eval.getEvidenceQuote());
            if (!ConversationTranscriptSupport.isQuoteGroundedInUserSpeech(quote, cleanUserUtterances)) {
                log.warn("assessment downgraded ungrounded quote memoryId={} analysisId={}",
                        target.memory().getId(), analysisId);
                continue;
            }

            EvidenceType eventType = outcome == MemoryAssessmentOutcome.TRANSFER_SUCCESS
                    ? EvidenceType.TRANSFER_SUCCESS
                    : EvidenceType.PROMPTED_CORRECT;
            BigDecimal conf = scoreToConfidence(eval.getScore());
            boolean inserted = eventService.recordSignalEvent(
                    target.memory().getId(),
                    userId,
                    analysisId,
                    eventType,
                    MemoryEventService.buildAssessmentDedupKey(eventType, analysisId, quote),
                    quote,
                    TextSupport.trimToNull(eval.getExpectedResponse()),
                    conf,
                    now);
            if (inserted) {
                updatedMemoryIds.add(target.memory().getId());
            }
        }

        for (Long memoryId : updatedMemoryIds) {
            memoryMapper.findByIdAndUserId(memoryId, userId)
                    .ifPresent(memory -> masteryService.recalculateAndSave(memory, now));
        }
        return updatedMemoryIds;
    }

    private static BigDecimal scoreToConfidence(Double score) {
        if (score == null || !Double.isFinite(score)) {
            return BigDecimal.valueOf(0.85).setScale(4, RoundingMode.HALF_UP);
        }
        double clamped = Math.max(0.0, Math.min(100.0, score)) / 100.0;
        return BigDecimal.valueOf(clamped).setScale(4, RoundingMode.HALF_UP);
    }

    private record TargetSpec(
            WeaknessMemory memory,
            boolean fromPracticePrompt,
            List<ConversationAnalysisItem> stage2Errors
    ) {
    }
}
