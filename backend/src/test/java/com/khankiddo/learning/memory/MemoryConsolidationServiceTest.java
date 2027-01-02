package com.khankiddo.learning.memory;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.consolidation.MemoryConsolidationLlmClient;
import com.khankiddo.learning.memory.consolidation.MemoryConsolidationResult.OperationDto;
import com.khankiddo.learning.memory.consolidation.MemoryConsolidationService;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.dto.MemoryDetailResponse;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class MemoryConsolidationServiceTest {

    @Autowired
    private MemoryConsolidationService consolidationService;
    @Autowired
    private MemoryService memoryService;
    @Autowired
    private WeaknessMemoryProperties properties;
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

    @MockBean
    private MemoryConsolidationLlmClient llmClient;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM memory_event");
        jdbcTemplate.update("DELETE FROM weakness_memory");
        jdbcTemplate.update("DELETE FROM conversation_analysis_item");
        jdbcTemplate.update("DELETE FROM conversation_analysis");
        properties.setMaxActiveMemories(15);
        properties.setMaxCandidateMemories(20);
    }

    @Test
    void addsTwoDistinctMicroHabitsUnderSamePointIdWithPointerOnlyEvents() {
        LocalDateTime now = LocalDateTime.now().minusHours(2);
        insertAnalysis(1L, "ana-c1", now, List.of(
                item("ana-c1", 1L, "I spent two hours to fix this bug.", "PAST_SIMPLE_DONE", "spent to fix -> fixing"),
                item("ana-c1", 2L, "Yesterday I go to the gym.", "PAST_SIMPLE_DONE", "go -> went")));
        List<ConversationAnalysisItem> saved = itemMapper.findByAnalysisId("ana-c1");
        Long itemId1 = saved.get(0).getId();
        Long itemId2 = saved.get(1).getId();

        when(llmClient.consolidate(any())).thenReturn(List.of(
                OperationDto.builder()
                        .op("ADD")
                        .targetMemoryId(0L)
                        .title("spend + 时间后误接 to do")
                        .triggerCue("说到 spend + 时间，后面接 doing")
                        .anchorPointId("PAST_SIMPLE_DONE")
                        .itemIds(List.of(itemId1))
                        .canonicalBad("I spent two hours to fix this bug.")
                        .canonicalGood("I spent two hours fixing this bug.")
                        .build(),
                OperationDto.builder()
                        .op("ADD")
                        .targetMemoryId(0L)
                        .title("叙述昨天经历时动词滑回原形")
                        .triggerCue("有 yesterday 时检查动词过去式")
                        .anchorPointId("PAST_SIMPLE_DONE")
                        .itemIds(List.of(itemId2))
                        .canonicalBad("Yesterday I go to the gym.")
                        .canonicalGood("Yesterday I went to the gym.")
                        .build()));

        List<Long> affected = consolidationService.consolidateAnalysis(1L, "ana-c1");
        assertEquals(2, affected.size());

        List<WeaknessMemory> all = memoryMapper.findByUserId(1L, null);
        assertEquals(2, all.size());
        assertTrue(all.stream().allMatch(m -> "PAST_SIMPLE_DONE".equals(m.getPointId())));

        // 验证 memory_event 为纯指针：quote/correction 为 NULL，但 JOIN 回查可拿到正本原文与建议
        for (WeaknessMemory mem : all) {
            List<MemoryEvent> events = eventMapper.findByMemoryId(mem.getId(), null);
            assertEquals(1, events.size());
            MemoryEvent ev = events.get(0);
            assertNull(ev.getQuote());
            assertNull(ev.getCorrection());
            assertTrue(ev.getAnalysisItemId() != null);
            assertTrue(ev.getOriginalText() != null && !ev.getOriginalText().isBlank());
            assertTrue(ev.getCorrectedText() != null && !ev.getCorrectedText().isBlank());

            MemoryDetailResponse detail = memoryService.getMemoryDetail(1L, mem.getId());
            assertEquals(1, detail.getEvidences().size());
            assertEquals(ev.getOriginalText(), detail.getEvidences().get(0).getOriginalText());
        }
    }

    @Test
    void mergesCrossSessionHitPromotesToActiveAndEnforcesGroundingFallback() {
        LocalDateTime t1 = LocalDateTime.now().minusDays(2);
        insertAnalysis(2L, "ana-m1", t1, List.of(
                item("ana-m1", 1L, "I spent one hour to read.", "PAST_SIMPLE_DONE", "I spent one hour reading.")));
        Long item1 = itemMapper.findByAnalysisId("ana-m1").get(0).getId();

        when(llmClient.consolidate(any())).thenReturn(List.of(
                OperationDto.builder()
                        .op("ADD")
                        .targetMemoryId(0L)
                        .title("spend + 时间后漏 -ing")
                        .triggerCue("spend + 时间 + doing")
                        .anchorPointId("PAST_SIMPLE_DONE")
                        .itemIds(List.of(item1, 999999L)) // 999999L 为幻觉 ID，应被拦截
                        .canonicalBad("HALLUCINATED SENTENCE NOT IN INPUT") // 应回退为真实原句
                        .canonicalGood("Hallucinated fix")
                        .build()));

        List<Long> firstIds = consolidationService.consolidateAnalysis(2L, "ana-m1");
        assertEquals(1, firstIds.size());
        Long memId = firstIds.get(0);
        WeaknessMemory afterFirst = memoryMapper.findByIdAndUserId(memId, 2L).orElseThrow();
        assertEquals(MemoryStatus.NEW.name(), afterFirst.getStatus());
        assertEquals("I spent one hour to read.", afterFirst.getCanonicalBad());
        assertEquals("I spent one hour reading.", afterFirst.getCanonicalGood());

        LocalDateTime t2 = LocalDateTime.now().minusDays(1);
        insertAnalysis(2L, "ana-m2", t2, List.of(
                item("ana-m2", 1L, "I spent two days to debug.", "PAST_SIMPLE_DONE", "I spent two days debugging.")));
        Long item2 = itemMapper.findByAnalysisId("ana-m2").get(0).getId();

        when(llmClient.consolidate(any())).thenReturn(List.of(
                OperationDto.builder()
                        .op("MERGE")
                        .targetMemoryId(memId)
                        .title("spend + 时间后漏 -ing")
                        .triggerCue("spend + 时间 + doing")
                        .anchorPointId("PAST_SIMPLE_DONE")
                        .itemIds(List.of(item2))
                        .canonicalBad("I spent two days to debug.")
                        .canonicalGood("I spent two days debugging.")
                        .build()));

        consolidationService.consolidateAnalysis(2L, "ana-m2");
        WeaknessMemory afterSecond = memoryMapper.findByIdAndUserId(memId, 2L).orElseThrow();
        assertEquals(MemoryStatus.ACTIVE.name(), afterSecond.getStatus());
        assertEquals(2, afterSecond.getHitCount());

        // 删除第二场分析后应回退为 hitCount=1 / NEW
        memoryService.handleAnalysisDeleted(2L, "ana-m2");
        WeaknessMemory afterDelete = memoryMapper.findByIdAndUserId(memId, 2L).orElseThrow();
        assertEquals(1, afterDelete.getHitCount());
        assertEquals(MemoryStatus.NEW.name(), afterDelete.getStatus());
    }

    @Test
    void evictsLowestHitOldestActiveMemoryWhenOverPoolLimit() {
        properties.setMaxActiveMemories(1);
        LocalDateTime now = LocalDateTime.now();

        WeaknessMemory oldLow = WeaknessMemory.builder()
                .userId(3L).title("旧低频").memoryType("GRAMMAR")
                .familyId("FAM_TENSE").pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.ACTIVE.name()).hitCount(1).recentHitCount(1)
                .practicedCount(0).correctCount(0).masteryLevel(java.math.BigDecimal.ZERO)
                .consecutiveCorrect(0).firstSeenAt(now.minusDays(20)).lastSeenAt(now.minusDays(15)).build();
        WeaknessMemory recentHigh = WeaknessMemory.builder()
                .userId(3L).title("新高密").memoryType("GRAMMAR")
                .familyId("FAM_ARTICLE").pointId("ARTICLE_A_AN")
                .status(MemoryStatus.ACTIVE.name()).hitCount(1).recentHitCount(1)
                .practicedCount(0).correctCount(0).masteryLevel(java.math.BigDecimal.ZERO)
                .consecutiveCorrect(0).firstSeenAt(now.minusDays(5)).lastSeenAt(now.minusDays(1)).build();
        memoryMapper.insert(oldLow);
        memoryMapper.insert(recentHigh);

        insertAnalysis(3L, "ana-evict", now, List.of(
                item("ana-evict", 1L, "He buy a apple.", "ARTICLE_A_AN", "He bought an apple.")));
        Long itemId = itemMapper.findByAnalysisId("ana-evict").get(0).getId();

        when(llmClient.consolidate(any())).thenReturn(List.of(
                OperationDto.builder()
                        .op("MERGE")
                        .targetMemoryId(recentHigh.getId())
                        .itemIds(List.of(itemId))
                        .anchorPointId("ARTICLE_A_AN")
                        .canonicalBad("He buy a apple.")
                        .canonicalGood("He bought an apple.")
                        .build()));

        consolidationService.consolidateAnalysis(3L, "ana-evict");

        // recentHigh recomputed hitCount=1 & lastSeenAt=now; oldLow hitCount=1 & lastSeenAt=now-15d → oldLow 被淘汰
        assertEquals(MemoryStatus.ARCHIVED.name(),
                memoryMapper.findByIdAndUserId(oldLow.getId(), 3L).orElseThrow().getStatus());
        assertEquals(MemoryStatus.ACTIVE.name(),
                memoryMapper.findByIdAndUserId(recentHigh.getId(), 3L).orElseThrow().getStatus());
    }

    @Test
    void acceptsCleanSubstringCanonicalBadAndReactivatesMasteredMemory() {
        LocalDateTime t1 = LocalDateTime.now().minusDays(2);
        WeaknessMemory mastered = WeaknessMemory.builder()
                .userId(4L).title("internet 前误用介词 from").triggerCue("说到网上用 on the internet")
                .memoryType("GRAMMAR").familyId("FAM_PREPOSITION").pointId("PREP_FIXED")
                .status(MemoryStatus.MASTERED.name()).hitCount(1).recentHitCount(1)
                .practicedCount(0).correctCount(3).masteryLevel(new java.math.BigDecimal("100.00"))
                .consecutiveCorrect(3).firstSeenAt(t1).lastSeenAt(t1).build();
        memoryMapper.insert(mastered);

        String longAsr = "So uh let's um start talk about this topic and maybe search for information from internet um yeah";
        insertAnalysis(4L, "ana-sub", LocalDateTime.now(), List.of(
                item("ana-sub", 1L, longAsr, "PREP_FIXED", "search for information on the internet")));
        Long itemId = itemMapper.findByAnalysisId("ana-sub").get(0).getId();

        when(llmClient.consolidate(any())).thenReturn(List.of(
                OperationDto.builder()
                        .op("UPDATE")
                        .targetMemoryId(mastered.getId())
                        .title("internet 前误用介词 from")
                        .triggerCue("说到网上用 on the internet")
                        .anchorPointId("PREP_FIXED")
                        .itemIds(List.of(itemId))
                        .canonicalBad("information from internet")
                        .canonicalGood("information on the internet")
                        .build()));

        consolidationService.consolidateAnalysis(4L, "ana-sub");

        WeaknessMemory awakened = memoryMapper.findByIdAndUserId(mastered.getId(), 4L).orElseThrow();
        assertEquals(MemoryStatus.ACTIVE.name(), awakened.getStatus());
        assertEquals("information from internet", awakened.getCanonicalBad());
        assertEquals("information on the internet", awakened.getCanonicalGood());
        assertEquals(0, awakened.getConsecutiveCorrect());
    }

    private void insertAnalysis(
            Long userId,
            String analysisId,
            LocalDateTime createdAt,
            List<ConversationAnalysisItem> items) {
        analysisMapper.insert(ConversationAnalysis.builder()
                .userId(userId)
                .analysisId(analysisId)
                .conversationContent("User: test conversation")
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
