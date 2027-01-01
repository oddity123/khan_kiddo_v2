package com.khankiddo.learning.memory.service;

import com.khankiddo.learning.extensionconnect.ExtensionConnectTokenSupport;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 记忆事件与溯源指针管理：
 * - HIT 事件仅存 {@code analysisItemId} 外键指针（quote / correction 为 NULL），读时回查正本；
 * - TRANSFER_SUCCESS / PROMPTED_CORRECT / PRACTICE_ERROR 存储 grounded quote 与 correction。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemoryEventService {

    private final MemoryEventMapper eventMapper;
    private final Clock clock;

    /**
     * 记录 HIT 复发指针事件（不复制原句和改写正文）。
     */
    public boolean recordHitPointer(
            Long memoryId,
            Long userId,
            String analysisId,
            Long analysisItemId,
            LocalDateTime createdAt) {
        if (memoryId == null || userId == null || analysisItemId == null) {
            return false;
        }
        String dedupKey = buildHitItemDedupKey(analysisItemId);
        return insertIdempotent(MemoryEvent.builder()
                .memoryId(memoryId)
                .userId(userId)
                .analysisId(TextSupport.trimToNull(analysisId))
                .analysisItemId(analysisItemId)
                .eventType(EvidenceType.HIT.name())
                .dedupKey(dedupKey)
                .quote(null)
                .correction(null)
                .confidence(null)
                .createdAt(createdAt != null ? createdAt : LocalDateTime.now(clock))
                .build());
    }

    /**
     * 记录非 HIT 信号事件（TRANSFER_SUCCESS / PROMPTED_CORRECT / PRACTICE_ERROR）。
     */
    public boolean recordSignalEvent(
            Long memoryId,
            Long userId,
            String analysisId,
            EvidenceType type,
            String dedupKey,
            String quote,
            String correction,
            BigDecimal confidence,
            LocalDateTime createdAt) {
        if (memoryId == null || userId == null || type == null || !StringUtils.hasText(dedupKey)) {
            return false;
        }
        return insertIdempotent(MemoryEvent.builder()
                .memoryId(memoryId)
                .userId(userId)
                .analysisId(TextSupport.trimToNull(analysisId))
                .analysisItemId(null)
                .eventType(type.name())
                .dedupKey(dedupKey.trim())
                .quote(TextSupport.trimToNull(quote))
                .correction(TextSupport.trimToNull(correction))
                .confidence(confidence)
                .createdAt(createdAt != null ? createdAt : LocalDateTime.now(clock))
                .build());
    }

    private boolean insertIdempotent(MemoryEvent row) {
        if (eventMapper.existsByMemoryIdAndDedupKey(row.getMemoryId(), row.getDedupKey())) {
            return false;
        }
        try {
            eventMapper.insert(row);
            return true;
        } catch (DataIntegrityViolationException ex) {
            log.debug("memory event dedup conflict memoryId={} key={}", row.getMemoryId(), row.getDedupKey());
            return false;
        }
    }

    public static String buildHitItemDedupKey(Long analysisItemId) {
        return "HIT:ITEM:" + analysisItemId;
    }

    public static String buildAttemptDedupKey(Long sessionId, int attemptNo) {
        return "ATTEMPT:" + sessionId + ":" + attemptNo;
    }

    public static String buildAssessmentDedupKey(EvidenceType type, String analysisId, String quote) {
        return type.name() + ":" + (StringUtils.hasText(analysisId) ? analysisId.trim() : "none")
                + ":" + sha256Prefix16(quote);
    }

    public Optional<MemoryEvent> findLatestHitOrEvent(Long memoryId) {
        if (memoryId == null) {
            return Optional.empty();
        }
        Optional<MemoryEvent> latestHit = eventMapper.findLatestByMemoryIdAndType(
                memoryId, EvidenceType.HIT.name());
        if (latestHit.isPresent()) {
            return latestHit;
        }
        List<MemoryEvent> recent = eventMapper.findByMemoryId(memoryId, 1);
        return CollectionUtils.isEmpty(recent) ? Optional.empty() : Optional.of(recent.get(0));
    }

    public Optional<MemoryEvent> findDistinctHitOrEvent(Long memoryId, Set<String> usedNormalizedOriginals) {
        if (memoryId == null) {
            return Optional.empty();
        }
        if (CollectionUtils.isEmpty(usedNormalizedOriginals)) {
            return findLatestHitOrEvent(memoryId);
        }
        List<MemoryEvent> candidates = eventMapper.findByMemoryId(memoryId, 10);
        if (CollectionUtils.isEmpty(candidates)) {
            return Optional.empty();
        }
        for (MemoryEvent candidate : candidates) {
            if (EvidenceType.HIT.name().equals(candidate.getEventType())
                    && isDistinctOriginal(candidate.getOriginalText(), usedNormalizedOriginals)) {
                return Optional.of(candidate);
            }
        }
        for (MemoryEvent candidate : candidates) {
            if (isDistinctOriginal(candidate.getOriginalText(), usedNormalizedOriginals)) {
                return Optional.of(candidate);
            }
        }
        return findLatestHitOrEvent(memoryId);
    }

    private static boolean isDistinctOriginal(String originalText, Set<String> usedNormalizedOriginals) {
        if (!StringUtils.hasText(originalText)) {
            return false;
        }
        return !usedNormalizedOriginals.contains(originalText.trim().toLowerCase(Locale.ROOT));
    }

    public List<Long> deleteByAnalysis(Long userId, String analysisId) {
        if (userId == null || !StringUtils.hasText(analysisId)) {
            return List.of();
        }
        String normalizedAnalysisId = analysisId.trim();
        List<Long> affected = eventMapper.findDistinctMemoryIdsByUserIdAndAnalysisId(userId, normalizedAnalysisId);
        eventMapper.deleteByUserIdAndAnalysisId(userId, normalizedAnalysisId);
        return CollectionUtils.isEmpty(affected) ? List.of() : affected;
    }

    private static String sha256Prefix16(String text) {
        String normalized = StringUtils.hasText(text) ? text.trim().toLowerCase() : "";
        return ExtensionConnectTokenSupport.sha256Hex(normalized).substring(0, 16);
    }
}
