package com.khankiddo.learning.memory;

import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.enums.MemoryType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class MemoryServiceTest {

    @Autowired
    private MemoryService memoryService;
    @Autowired
    private WeaknessMemoryMapper memoryMapper;
    @Autowired
    private MemoryEventMapper eventMapper;
    @Autowired
    private ConversationAnalysisMapper analysisMapper;
    @Autowired
    private ConversationAnalysisItemMapper itemMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM memory_event");
        jdbcTemplate.update("DELETE FROM weakness_memory");
        jdbcTemplate.update("DELETE FROM conversation_analysis_item");
        jdbcTemplate.update("DELETE FROM conversation_analysis");
    }

    @Test
    void recordsNewPromotesToActiveAcrossDistinctAnalysesAndReconcilesOnDelete() {
        LocalDateTime t1 = LocalDateTime.now().minusDays(2);
        insertAnalysis(1L, "ana-1", t1, List.of(
                item("ana-1", 1L, "Yesterday I go home.", "PAST_SIMPLE_DONE", "go -> went"),
                item("ana-1", 2L, "Yesterday I run fast.", "PAST_SIMPLE_DONE", "run -> ran")));

        List<Long> affected1 = memoryService.recordAnalysisHits(1L, "ana-1");
        assertEquals(1, affected1.size());

        // 同场 2 次命中仍为 NEW（必须跨场 ≥ 2）
        WeaknessMemory afterFirst = memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(MemoryStatus.NEW.name(), afterFirst.getStatus());
        assertEquals(MemoryType.GRAMMAR.name(), afterFirst.getMemoryType());
        assertEquals("FAM_TENSE", afterFirst.getFamilyId());
        assertEquals(2, afterFirst.getHitCount());

        // 幂等重跑同一分析不重复计数
        memoryService.recordAnalysisHits(1L, "ana-1");
        assertEquals(2, memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow().getHitCount());

        // 第二场命中，跨场达到 2 → ACTIVE
        LocalDateTime t2 = LocalDateTime.now().minusDays(1);
        insertAnalysis(1L, "ana-2", t2, List.of(
                item("ana-2", 1L, "Last night I eat pizza.", "PAST_SIMPLE_DONE", "eat -> ate")));
        memoryService.recordAnalysisHits(1L, "ana-2");

        WeaknessMemory afterSecond = memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(MemoryStatus.ACTIVE.name(), afterSecond.getStatus());
        assertEquals(3, afterSecond.getHitCount());

        List<MemoryEvent> events = eventMapper.findByMemoryId(afterSecond.getId(), null);
        assertEquals(3, events.size());
        assertTrue(events.stream().allMatch(e -> e.getQuote() == null && e.getCorrection() == null));
        assertTrue(events.stream().allMatch(e -> e.getAnalysisItemId() != null && e.getOriginalText() != null));

        // 删除 ana-2：保留记忆，回退为 hitCount=2 / NEW
        memoryService.handleAnalysisDeleted(1L, "ana-2");
        WeaknessMemory afterDeleteOne = memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(2, afterDeleteOne.getHitCount());
        assertEquals(MemoryStatus.NEW.name(), afterDeleteOne.getStatus());

        // 删除 ana-1：无残留证据 → 清理孤立记忆
        memoryService.handleAnalysisDeleted(1L, "ana-1");
        assertTrue(memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").isEmpty());
    }

    @Test
    void skipsChineseAndNonTrackablePoints() {
        insertAnalysis(2L, "ana-zh", LocalDateTime.now(), List.of(
                item("ana-zh", 1L, "那个...", "CHINESE_EXPRESSION", "that thing"),
                item("ana-zh", 2L, "Sentence one.", "STRUCTURE_OTHER", "fix 1"),
                item("ana-zh", 3L, "Sentence three.", "LEXICAL_GAP", "fix 3"),
                item("ana-zh", 4L, "Sentence four.", "SENTENCE_LOOSE_AND", "fix 4"),
                item("ana-zh", 5L, "Sentence five.", "UNCLASSIFIED", "fix 5")));

        List<Long> affected = memoryService.recordAnalysisHits(2L, "ana-zh");
        assertTrue(affected.isEmpty());
        assertEquals(0L, memoryMapper.countAllByUserId(2L));
    }

    @Test
    void markPracticedUpdatesCooldownWithoutChangingStatus() {
        WeaknessMemory mem = WeaknessMemory.builder()
                .userId(4L).title("一般过去时").memoryType(MemoryType.GRAMMAR.name())
                .familyId("FAM_TENSE").pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.ACTIVE.name()).hitCount(2).recentHitCount(2)
                .practicedCount(0).correctCount(0).masteryLevel(java.math.BigDecimal.ZERO)
                .consecutiveCorrect(0).firstSeenAt(LocalDateTime.now().minusDays(2))
                .lastSeenAt(LocalDateTime.now().minusDays(1)).build();
        memoryMapper.insert(mem);

        List<Long> updated = memoryService.markPracticed(4L, List.of(mem.getId()));
        assertEquals(List.of(mem.getId()), updated);

        WeaknessMemory reloaded = memoryMapper.findByIdAndUserId(mem.getId(), 4L).orElseThrow();
        assertEquals(MemoryStatus.ACTIVE.name(), reloaded.getStatus());
        assertEquals(1, reloaded.getPracticedCount());
        assertNotNull(reloaded.getLastPracticedAt());
    }

    private void insertAnalysis(
            Long userId,
            String analysisId,
            LocalDateTime createdAt,
            List<ConversationAnalysisItem> items) {
        analysisMapper.insert(ConversationAnalysis.builder()
                .userId(userId)
                .analysisId(analysisId)
                .conversationContent("User: test")
                .status("success")
                .createdAt(createdAt)
                .updatedAt(createdAt)
                .build());
        itemMapper.batchInsert(items);
    }

    private static ConversationAnalysisItem item(
            String analysisId,
            long sentenceId,
            String original,
            String pointId,
            String suggestion) {
        return ConversationAnalysisItem.builder()
                .analysisId(analysisId)
                .sentenceId(sentenceId)
                .originalSentence(original)
                .pointId(pointId)
                .errorPoint(pointId)
                .suggestion(suggestion)
                .build();
    }
}
