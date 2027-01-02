package com.khankiddo.learning.memory;

import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.dto.AnalysisMemoryInsightsResponse;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryEventService;
import com.khankiddo.learning.memory.service.MemoryInsightService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class MemoryInsightServiceTest {

    @Autowired
    private MemoryInsightService insightService;
    @Autowired
    private WeaknessMemoryMapper memoryMapper;
    @Autowired
    private MemoryEventService eventService;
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
    void returnsRelapseWithPreviousExampleAndTransferInsights() {
        LocalDateTime t1 = LocalDateTime.now().minusDays(3);
        LocalDateTime t2 = LocalDateTime.now().minusDays(1);
        insertAnalysis(10L, "ana-prev", t1, List.of(
                item("ana-prev", 1L, "Yesterday I spend time to study.", "PAST_SIMPLE_DONE", "I spent time studying.")));
        insertAnalysis(10L, "ana-curr", t2, List.of(
                item("ana-curr", 1L, "Last week I spend time to code.", "PAST_SIMPLE_DONE", "I spent time coding.")));
        Long prevItemId = itemMapper.findByAnalysisId("ana-prev").get(0).getId();
        Long currItemId = itemMapper.findByAnalysisId("ana-curr").get(0).getId();

        WeaknessMemory relapseMem = WeaknessMemory.builder()
                .userId(10L).title("spend + 时间后误接 to do").triggerCue("spend + 时间 + doing")
                .memoryType("GRAMMAR").familyId("FAM_TENSE").pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.ACTIVE.name()).hitCount(2).recentHitCount(2)
                .practicedCount(0).correctCount(0).masteryLevel(BigDecimal.valueOf(20))
                .consecutiveCorrect(0).firstSeenAt(t1).lastSeenAt(t2).build();
        WeaknessMemory transferMem = WeaknessMemory.builder()
                .userId(10L).title("一般过去时不规则动词").triggerCue("有 yesterday 检查动词变形")
                .memoryType("GRAMMAR").familyId("FAM_TENSE").pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.ACTIVE.name()).hitCount(2).recentHitCount(2)
                .practicedCount(1).correctCount(1).masteryLevel(BigDecimal.valueOf(60))
                .consecutiveCorrect(1).firstSeenAt(t1).lastSeenAt(t1).build();
        memoryMapper.insert(relapseMem);
        memoryMapper.insert(transferMem);

        eventService.recordHitPointer(relapseMem.getId(), 10L, "ana-prev", prevItemId, t1);
        eventService.recordHitPointer(relapseMem.getId(), 10L, "ana-curr", currItemId, t2);
        eventService.recordSignalEvent(
                transferMem.getId(), 10L, "ana-curr", EvidenceType.TRANSFER_SUCCESS,
                "TRANSFER:ana-curr:abc", "Yesterday I went swimming.", "Yesterday I went swimming.",
                BigDecimal.valueOf(0.95), t2);

        AnalysisMemoryInsightsResponse res = insightService.getAnalysisInsights(10L, "ana-curr");

        assertEquals("DONE", res.getMemoryStatus());
        assertEquals(1, res.getRelapses().size());
        assertFalse(res.getRelapses().get(0).isFirstTime());
        assertEquals("Last week I spend time to code.",
                res.getRelapses().get(0).getCurrentExamples().get(0).getOriginalText());
        assertNotNull(res.getRelapses().get(0).getPreviousExample());
        assertEquals("Yesterday I spend time to study.",
                res.getRelapses().get(0).getPreviousExample().getOriginalText());

        assertEquals(1, res.getTransfers().size());
        assertEquals("Yesterday I went swimming.", res.getTransfers().get(0).getQuote());

        // 跨用户访问必须拒绝
        assertThrows(BadRequestException.class, () -> insightService.getAnalysisInsights(99L, "ana-curr"));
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
