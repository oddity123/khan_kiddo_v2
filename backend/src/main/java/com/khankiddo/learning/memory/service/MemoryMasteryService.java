package com.khankiddo.learning.memory.service;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 纯事件驱动掌握程度计算引擎：仅基于 memory_event（HIT / TRANSFER_SUCCESS / PROMPTED_CORRECT）。
 * M = (wI * I + wT * T) / (wI + wT)，无 Session 强绑定，任何入口连续正向迁移均可自然毕业 MASTERED。
 */
@Service
@RequiredArgsConstructor
public class MemoryMasteryService {

    private static final double PROMPTED_WEIGHT = 0.7;

    private final WeaknessMemoryProperties properties;
    private final WeaknessMemoryMapper memoryMapper;
    private final MemoryEventMapper eventMapper;
    private final MemoryLifecycleService lifecycleService;

    @Transactional
    public WeaknessMemory recalculateAndSave(WeaknessMemory memory, LocalDateTime now) {
        if (memory == null || memory.getId() == null) {
            return memory;
        }
        List<MemoryEvent> events = CollectionUtils.isEmpty(eventMapper.findByMemoryId(memory.getId(), null))
                ? List.of()
                : eventMapper.findByMemoryId(memory.getId(), null);

        List<MemoryEvent> hits = new ArrayList<>();
        List<MemoryEvent> positives = new ArrayList<>();
        List<MemoryEvent> transfers = new ArrayList<>();
        for (MemoryEvent event : events) {
            String type = event.getEventType();
            if (EvidenceType.HIT.name().equals(type)) {
                hits.add(event);
            } else if (EvidenceType.TRANSFER_SUCCESS.name().equals(type)) {
                transfers.add(event);
                positives.add(event);
            } else if (EvidenceType.PROMPTED_CORRECT.name().equals(type)) {
                positives.add(event);
            }
        }

        double iScore = positives.isEmpty() ? 0.0 : 100.0 * transfers.size() / positives.size();
        WindowCounts window = resolveWindowCounts(hits, positives, now);
        double weightedPositives = window.transfers() + PROMPTED_WEIGHT * window.prompted();
        double tScore = weightedPositives <= 0.0
                ? 0.0
                : 100.0 * weightedPositives / (weightedPositives + window.hits());

        double wI = Math.max(0.0, properties.getMasteryWeightIndependent());
        double wT = Math.max(0.0, properties.getMasteryWeightTransfer());
        double weightSum = wI + wT;
        double rawMastery = weightSum <= 0.0
                ? 0.5 * iScore + 0.5 * tScore
                : (wI * iScore + wT * tScore) / weightSum;
        double clampedMastery = Math.max(0.0, Math.min(100.0, rawMastery));
        BigDecimal masteryLevel = BigDecimal.valueOf(clampedMastery).setScale(2, RoundingMode.HALF_UP);

        int consecutiveCorrect = computeConsecutiveCorrect(hits, positives);
        int correctCount = positives.size();
        boolean qualified = isQualifiedForMastery(positives, transfers, window, consecutiveCorrect);

        memory.setMasteryLevel(masteryLevel);
        memory.setConsecutiveCorrect(consecutiveCorrect);
        memory.setCorrectCount(correctCount);

        lifecycleService.onMasteryEvaluated(memory, qualified, now);
        memoryMapper.updateMetricsAndStatus(memory);
        return memory;
    }

    private WindowCounts resolveWindowCounts(
            List<MemoryEvent> hits,
            List<MemoryEvent> positives,
            LocalDateTime now) {
        LocalDateTime cutoff = now.minusDays(Math.max(1, properties.getRecentWindowDays()));
        long recentHits = hits.stream()
                .filter(e -> e.getCreatedAt() != null && !e.getCreatedAt().isBefore(cutoff))
                .count();
        long recentTransfers = positives.stream()
                .filter(e -> EvidenceType.TRANSFER_SUCCESS.name().equals(e.getEventType()))
                .filter(e -> e.getCreatedAt() != null && !e.getCreatedAt().isBefore(cutoff))
                .count();
        long recentPrompted = positives.stream()
                .filter(e -> EvidenceType.PROMPTED_CORRECT.name().equals(e.getEventType()))
                .filter(e -> e.getCreatedAt() != null && !e.getCreatedAt().isBefore(cutoff))
                .count();
        if (recentHits + recentTransfers + recentPrompted > 0) {
            return new WindowCounts(recentHits, recentTransfers, recentPrompted);
        }
        long allTransfers = positives.stream()
                .filter(e -> EvidenceType.TRANSFER_SUCCESS.name().equals(e.getEventType()))
                .count();
        long allPrompted = positives.size() - allTransfers;
        return new WindowCounts(hits.size(), allTransfers, allPrompted);
    }

    private static int computeConsecutiveCorrect(
            List<MemoryEvent> hits,
            List<MemoryEvent> positives) {
        List<OutcomeEvent> timeline = new ArrayList<>(hits.size() + positives.size());
        for (MemoryEvent hit : hits) {
            timeline.add(new OutcomeEvent(
                    hit.getCreatedAt(),
                    hit.getId() == null ? 0L : hit.getId(),
                    false));
        }
        for (MemoryEvent positive : positives) {
            timeline.add(new OutcomeEvent(
                    positive.getCreatedAt(),
                    positive.getId() == null ? 0L : positive.getId(),
                    true));
        }
        timeline.sort(Comparator.comparing(OutcomeEvent::time, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(OutcomeEvent::id, Comparator.reverseOrder()));

        int streak = 0;
        for (OutcomeEvent event : timeline) {
            if (event.positive()) {
                streak++;
            } else {
                break;
            }
        }
        return streak;
    }

    private boolean isQualifiedForMastery(
            List<MemoryEvent> positives,
            List<MemoryEvent> transfers,
            WindowCounts window,
            int consecutiveCorrect) {
        if (positives.size() < Math.max(1, properties.getMasteryMinPositives())) {
            return false;
        }
        Set<String> distinctAnalyses = new HashSet<>();
        for (MemoryEvent event : positives) {
            if (StringUtils.hasText(event.getAnalysisId())) {
                distinctAnalyses.add(event.getAnalysisId().trim());
            }
        }
        if (distinctAnalyses.size() < Math.max(1, properties.getMasteryMinAnalyses())) {
            return false;
        }
        if (consecutiveCorrect < Math.max(1, properties.getMasteryMinConsecutiveCorrect())) {
            return false;
        }
        long windowPositives = window.transfers() + window.prompted();
        long windowTotal = windowPositives + window.hits();
        if (windowTotal == 0) {
            return false;
        }
        double accuracy = (double) windowPositives / windowTotal;
        if (accuracy < properties.getMasteryMinAccuracy()) {
            return false;
        }
        return !transfers.isEmpty();
    }

    private record WindowCounts(long hits, long transfers, long prompted) {
    }

    private record OutcomeEvent(LocalDateTime time, long id, boolean positive) {
    }
}
