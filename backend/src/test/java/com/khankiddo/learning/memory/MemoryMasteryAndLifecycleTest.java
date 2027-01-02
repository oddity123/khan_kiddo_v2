package com.khankiddo.learning.memory;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.enums.MemoryType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryLifecycleService;
import com.khankiddo.learning.memory.service.MemoryMasteryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemoryMasteryAndLifecycleTest {

    @Mock
    private WeaknessMemoryMapper memoryMapper;
    @Mock
    private MemoryEventMapper eventMapper;

    private WeaknessMemoryProperties properties;
    private MemoryLifecycleService lifecycleService;
    private MemoryMasteryService masteryService;

    @BeforeEach
    void setUp() {
        properties = new WeaknessMemoryProperties();
        lifecycleService = new MemoryLifecycleService(properties);
        masteryService = new MemoryMasteryService(properties, memoryMapper, eventMapper, lifecycleService);
    }

    @Test
    void promotesToMasteredPurelyFromCrossSessionEvents() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 2, 12, 0);
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(10L)
                .userId(1L)
                .title("一般过去时")
                .memoryType(MemoryType.GRAMMAR.name())
                .familyId("FAM_TENSE")
                .pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.ACTIVE.name())
                .hitCount(0)
                .recentHitCount(0)
                .masteryLevel(BigDecimal.ZERO)
                .consecutiveCorrect(0)
                .build();

        when(eventMapper.findByMemoryId(10L, null)).thenReturn(List.of(
                MemoryEvent.builder().id(1L).eventType(EvidenceType.TRANSFER_SUCCESS.name())
                        .analysisId("a1").createdAt(now.minusDays(3)).build(),
                MemoryEvent.builder().id(2L).eventType(EvidenceType.TRANSFER_SUCCESS.name())
                        .analysisId("a2").createdAt(now.minusDays(2)).build(),
                MemoryEvent.builder().id(3L).eventType(EvidenceType.TRANSFER_SUCCESS.name())
                        .analysisId("a2").createdAt(now.minusDays(1)).build()));

        WeaknessMemory updated = masteryService.recalculateAndSave(memory, now);

        assertEquals(MemoryStatus.MASTERED.name(), updated.getStatus());
        assertEquals(3, updated.getConsecutiveCorrect());
        assertEquals(3, updated.getCorrectCount());
        assertEquals(new BigDecimal("100.00"), updated.getMasteryLevel());
        assertNotNull(updated.getNextReviewAt());
        assertEquals(now.plusDays(properties.getReviewIntervalMasteredDays()), updated.getNextReviewAt());
        verify(memoryMapper).updateMetricsAndStatus(memory);
    }

    @Test
    void doesNotMasterWhenAllPositivesWerePromptedOrSingleAnalysis() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 2, 12, 0);
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(11L)
                .userId(1L)
                .memoryType(MemoryType.GRAMMAR.name())
                .status(MemoryStatus.ACTIVE.name())
                .build();

        when(eventMapper.findByMemoryId(11L, null)).thenReturn(List.of(
                MemoryEvent.builder().id(1L).eventType(EvidenceType.PROMPTED_CORRECT.name())
                        .analysisId("a1").createdAt(now.minusDays(2)).build(),
                MemoryEvent.builder().id(2L).eventType(EvidenceType.PROMPTED_CORRECT.name())
                        .analysisId("a2").createdAt(now.minusDays(1)).build(),
                MemoryEvent.builder().id(3L).eventType(EvidenceType.PROMPTED_CORRECT.name())
                        .analysisId("a3").createdAt(now).build()));

        WeaknessMemory updated = masteryService.recalculateAndSave(memory, now);
        assertEquals(MemoryStatus.ACTIVE.name(), updated.getStatus());

        // 同场次 3 次独立迁移也不应直接毕业
        when(eventMapper.findByMemoryId(11L, null)).thenReturn(List.of(
                MemoryEvent.builder().id(1L).eventType(EvidenceType.TRANSFER_SUCCESS.name())
                        .analysisId("only-one").createdAt(now.minusMinutes(3)).build(),
                MemoryEvent.builder().id(2L).eventType(EvidenceType.TRANSFER_SUCCESS.name())
                        .analysisId("only-one").createdAt(now.minusMinutes(2)).build(),
                MemoryEvent.builder().id(3L).eventType(EvidenceType.TRANSFER_SUCCESS.name())
                        .analysisId("only-one").createdAt(now.minusMinutes(1)).build()));

        WeaknessMemory singleSession = masteryService.recalculateAndSave(memory, now);
        assertEquals(MemoryStatus.ACTIVE.name(), singleSession.getStatus());
    }

    @Test
    void relapseFromMasteredReactivatesToActiveAndResetsStreak() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 2, 12, 0);
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(12L)
                .status(MemoryStatus.MASTERED.name())
                .consecutiveCorrect(5)
                .build();

        lifecycleService.onHitRecorded(memory, 1, now);

        assertEquals(MemoryStatus.ACTIVE.name(), memory.getStatus());
        assertEquals(0, memory.getConsecutiveCorrect());
        assertEquals(now.plusDays(properties.getReviewIntervalActiveDays()), memory.getNextReviewAt());
    }

    @Test
    void newMemoryOnlyPromotesAfterDistinctAnalysesHit() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 2, 12, 0);
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(13L)
                .status(MemoryStatus.NEW.name())
                .build();

        lifecycleService.onHitRecorded(memory, 1, now);
        assertEquals(MemoryStatus.NEW.name(), memory.getStatus());

        lifecycleService.onHitRecorded(memory, 2, now);
        assertEquals(MemoryStatus.ACTIVE.name(), memory.getStatus());
    }
}
