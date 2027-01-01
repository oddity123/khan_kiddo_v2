package com.khankiddo.learning.memory;

import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.PracticeSession;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.enums.MemoryType;
import com.khankiddo.learning.memory.enums.PracticeType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.PracticeSessionMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryPracticeService;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class MemoryServiceTest {

    @Autowired
    private MemoryService memoryService;
    @Autowired
    private MemoryPracticeService practiceService;
    @Autowired
    private WeaknessMemoryMapper memoryMapper;
    @Autowired
    private MemoryEventMapper eventMapper;
    @Autowired
    private PracticeSessionMapper sessionMapper;
    @Autowired
    private ConversationAnalysisMapper analysisMapper;
    @Autowired
    private ConversationAnalysisItemMapper itemMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM practice_attempt");
        jdbcTemplate.update("DELETE FROM practice_session");
        jdbcTemplate.update("DELETE FROM memory_event");
        jdbcTemplate.update("DELETE FROM weakness_memory");
        jdbcTemplate.update("DELETE FROM conversation_analysis_item");
        jdbcTemplate.update("DELETE FROM conversation_analysis");
    }

    @Test
    void recordsNewPromotesToActiveAndReconcilesOnDelete() {
        LocalDateTime t1 = LocalDateTime.now().minusDays(2);
        insertAnalysis(1L, "ana-1", t1, List.of(
                item("ana-1", 1L, "Yesterday I go home.", "PAST_SIMPLE_DONE", "go -> went")));

        List<Long> affected1 = memoryService.recordAnalysisHits(1L, "ana-1");
        assertEquals(1, affected1.size());

        WeaknessMemory afterFirst = memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(MemoryStatus.NEW.name(), afterFirst.getStatus());
        assertEquals(MemoryType.GRAMMAR.name(), afterFirst.getMemoryType());
        assertEquals("FAM_TENSE", afterFirst.getFamilyId());
        assertEquals(1, afterFirst.getHitCount());

        // 幂等重跑同一分析不重复计数
        memoryService.recordAnalysisHits(1L, "ana-1");
        assertEquals(1, memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow().getHitCount());

        // 第二场命中，达到确认阈值 → ACTIVE
        LocalDateTime t2 = LocalDateTime.now().minusDays(1);
        insertAnalysis(1L, "ana-2", t2, List.of(
                item("ana-2", 1L, "Last night I eat pizza.", "PAST_SIMPLE_DONE", "eat -> ate")));
        memoryService.recordAnalysisHits(1L, "ana-2");

        WeaknessMemory afterSecond = memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(MemoryStatus.ACTIVE.name(), afterSecond.getStatus());
        assertEquals(2, afterSecond.getHitCount());

        List<MemoryEvent> events = eventMapper.findByMemoryId(afterSecond.getId(), null);
        assertEquals(2, events.size());
        // 指针式存储：quote / correction 为 NULL，但 JOIN 回查 originalText 不为空
        assertTrue(events.stream().allMatch(e -> e.getQuote() == null && e.getCorrection() == null));
        assertTrue(events.stream().allMatch(e -> e.getAnalysisItemId() != null && e.getOriginalText() != null));

        // 删除 ana-2：保留记忆，回退为 hitCount=1 / NEW
        memoryService.handleAnalysisDeleted(1L, "ana-2");
        WeaknessMemory afterDeleteOne = memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(1, afterDeleteOne.getHitCount());
        assertEquals(MemoryStatus.NEW.name(), afterDeleteOne.getStatus());

        // 删除 ana-1：无残留证据与会话 → 清理孤立记忆
        memoryService.handleAnalysisDeleted(1L, "ana-1");
        assertTrue(memoryMapper.findLatestByUserIdAndPointId(1L, "PAST_SIMPLE_DONE").isEmpty());
    }

    @Test
    void skipsChineseChannelItems() {
        insertAnalysis(2L, "ana-zh", LocalDateTime.now(), List.of(
                item("ana-zh", 1L, "那个...", "CHINESE_EXPRESSION", "that thing")));

        List<Long> affected = memoryService.recordAnalysisHits(2L, "ana-zh");
        assertTrue(affected.isEmpty());
        assertEquals(0L, memoryMapper.countAllByUserId(2L));
    }

    @Test
    void ensureMemoryForPointCreatesIdempotentlyAndSkipsChineseOrUnknown() {
        WeaknessMemory created = memoryService.ensureMemoryForPoint(3L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(MemoryStatus.NEW.name(), created.getStatus());
        assertEquals(MemoryType.GRAMMAR.name(), created.getMemoryType());
        assertEquals("FAM_TENSE", created.getFamilyId());

        WeaknessMemory second = memoryService.ensureMemoryForPoint(3L, "PAST_SIMPLE_DONE").orElseThrow();
        assertEquals(created.getId(), second.getId());

        assertTrue(memoryService.ensureMemoryForPoint(3L, "CHINESE_EXPRESSION").isEmpty());
        assertTrue(memoryService.ensureMemoryForPoint(3L, "UNKNOWN_POINT_XYZ").isEmpty());
        assertTrue(memoryService.ensureMemoryForPoint(3L, "STRUCTURE_OTHER").isEmpty());
        WeaknessMemory collocation = memoryService.ensureMemoryForPoint(3L, "COLLOCATION").orElseThrow();
        assertEquals(MemoryType.GRAMMAR.name(), collocation.getMemoryType());
        assertEquals("FAM_PREPOSITION", collocation.getFamilyId());
        assertTrue(memoryService.ensureMemoryForPoint(3L, "UNCLASSIFIED").isEmpty());
    }

    @Test
    void skipsNonMemoryTrackablePoints() {
        insertAnalysis(5L, "ana-non-trackable", LocalDateTime.now(), List.of(
                item("ana-non-trackable", 1L, "Sentence one.", "STRUCTURE_OTHER", "fix 1"),
                item("ana-non-trackable", 3L, "Sentence three.", "LEXICAL_GAP", "fix 3"),
                item("ana-non-trackable", 4L, "Sentence four.", "SENTENCE_LOOSE_AND", "fix 4"),
                item("ana-non-trackable", 5L, "Sentence five.", "UNCLASSIFIED", "fix 5")));

        List<Long> affected = memoryService.recordAnalysisHits(5L, "ana-non-trackable");
        assertTrue(affected.isEmpty());
        assertEquals(0L, memoryMapper.countAllByUserId(5L));
    }

    @Test
    void startSessionsDerivesPracticedCountFromSessionTable() {
        WeaknessMemory created = memoryService.ensureMemoryForPoint(4L, "PAST_SIMPLE_DONE").orElseThrow();
        created.setPracticedCount(99);
        memoryMapper.updateMetricsAndStatus(created);

        List<PracticeSession> firstBatch = practiceService.startSessions(
                4L, List.of(created.getId()), PracticeType.SCENARIO, "conv-1");
        assertEquals(1, firstBatch.size());
        WeaknessMemory afterFirst = memoryMapper.findByIdAndUserId(created.getId(), 4L).orElseThrow();
        assertEquals(1L, sessionMapper.countByMemoryId(created.getId()));
        assertEquals(1, afterFirst.getPracticedCount());

        practiceService.startSessions(4L, List.of(created.getId()), PracticeType.SCENARIO, "conv-2");
        WeaknessMemory afterSecond = memoryMapper.findByIdAndUserId(created.getId(), 4L).orElseThrow();
        assertEquals(2L, sessionMapper.countByMemoryId(created.getId()));
        assertEquals(2, afterSecond.getPracticedCount());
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
