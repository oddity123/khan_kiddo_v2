package com.khankiddo.learning.dailypractice;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.dto.conversation.PracticePromptRequest;
import com.khankiddo.learning.dto.conversation.PracticePromptResponse;
import com.khankiddo.learning.dto.dailypractice.DailyPracticeRecommendRequest;
import com.khankiddo.learning.dto.dailypractice.DailyPracticeRecommendResponse;
import com.khankiddo.learning.growth.GrowthCardAnalysisSupport;
import com.khankiddo.learning.growth.GrowthCardStore;
import com.khankiddo.learning.knowledge.HabitCardScorer;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.enums.MemoryType;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryEventService;
import com.khankiddo.learning.memory.service.MemoryPriorityService;
import com.khankiddo.learning.memory.service.MemoryService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.model.GrowthCard;
import com.khankiddo.learning.service.conversation.PracticePromptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DailyPracticeServiceTest {

    @Mock
    private WeaknessMemoryMapper memoryMapper;
    @Mock
    private ConversationAnalysisMapper analysisMapper;
    @Mock
    private ConversationAnalysisItemMapper itemMapper;
    @Mock
    private GrowthCardStore growthCardStore;
    @Mock
    private GrowthCardAnalysisSupport analysisSupport;
    @Mock
    private PracticePromptService practicePromptService;
    @Mock
    private MemoryService memoryService;
    @Mock
    private MemoryEventService eventService;

    private WeaknessMemoryProperties properties;
    private MemoryPriorityService priorityService;
    private DailyPracticeService service;
    private final Clock fixedClock = Clock.fixed(Instant.parse("2027-01-02T10:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        properties = new WeaknessMemoryProperties();
        properties.setRecommendGoalLimit(2);
        properties.setRecommendVocabLimit(2);
        properties.setCooldownHours(24);
        properties.setCooldownAnalyses(2);

        PointDictionary dictionary = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        priorityService = new MemoryPriorityService(properties, memoryMapper, analysisMapper, dictionary);
        service = new DailyPracticeService(
                properties,
                analysisMapper,
                itemMapper,
                growthCardStore,
                analysisSupport,
                practicePromptService,
                memoryService,
                priorityService,
                eventService,
                fixedClock);
    }

    @Test
    void prefersNonCoolingMemoryAndPassesTriggerCueAsCoaching() {
        LocalDateTime now = LocalDateTime.now(fixedClock);
        WeaknessMemory cooling = WeaknessMemory.builder()
                .id(1L).userId(9L).title("冷却中病灶").memoryType(MemoryType.GRAMMAR.name())
                .familyId("FAM_TENSE").pointId("PAST_SIMPLE_DONE").hitCount(10).recentHitCount(5)
                .masteryLevel(BigDecimal.ZERO).lastSeenAt(now.minusDays(1))
                .lastPracticedAt(now.minusHours(1)).status(MemoryStatus.ACTIVE.name()).build();
        WeaknessMemory ready = WeaknessMemory.builder()
                .id(2L).userId(9L).title("可练病灶").triggerCue("说到名词性从句用陈述语序")
                .memoryType(MemoryType.GRAMMAR.name()).familyId("FAM_STRUCTURE").pointId("NOUN_CLAUSE_ORDER")
                .hitCount(2).recentHitCount(2).masteryLevel(BigDecimal.ZERO)
                .lastSeenAt(now.minusDays(1)).status(MemoryStatus.ACTIVE.name()).build();

        when(memoryMapper.findByUserId(eq(9L), any())).thenReturn(List.of(cooling, ready));
        when(growthCardStore.listDue(eq(9L), any(LocalDate.class))).thenReturn(List.of());
        when(eventService.findDistinctHitOrEvent(anyLong(), any())).thenReturn(Optional.empty());
        when(itemMapper.findErrorExamplesByUserId(eq(9L), any(), any(), anyInt(), any())).thenReturn(List.of());
        when(practicePromptService.assemble(any())).thenReturn(
                PracticePromptResponse.builder().prompt("PROMPT").build());

        DailyPracticeRecommendResponse response = service.recommend(9L, null);

        assertFalse(response.isEmpty());
        assertEquals(2L, response.getGoals().get(0).getMemoryId());
        assertEquals("说到名词性从句用陈述语序", response.getGoals().get(0).getTriggerCue());

        ArgumentCaptor<PracticePromptRequest> captor = ArgumentCaptor.forClass(PracticePromptRequest.class);
        verify(practicePromptService).assemble(captor.capture());
        assertEquals("说到名词性从句用陈述语序", captor.getValue().getGoals().get(0).getDiagnosis());
    }

    @Test
    void excludeMemoryIdsRotatesToNext() {
        LocalDateTime seen = LocalDateTime.now(fixedClock).minusDays(1);
        WeaknessMemory first = WeaknessMemory.builder()
                .id(1L).userId(1L).title("A").memoryType("GRAMMAR")
                .familyId("FAM_TENSE").pointId("PAST_SIMPLE_DONE")
                .hitCount(5).recentHitCount(5).masteryLevel(BigDecimal.ZERO)
                .lastSeenAt(seen).status(MemoryStatus.ACTIVE.name()).build();
        WeaknessMemory second = WeaknessMemory.builder()
                .id(2L).userId(1L).title("B").memoryType("GRAMMAR")
                .familyId("FAM_ARTICLE").pointId("ARTICLE_A_AN")
                .hitCount(4).recentHitCount(4).masteryLevel(BigDecimal.ZERO)
                .lastSeenAt(seen).status(MemoryStatus.ACTIVE.name()).build();

        when(memoryMapper.findByUserId(eq(1L), any())).thenReturn(List.of(first, second));
        when(growthCardStore.listDue(eq(1L), any(LocalDate.class))).thenReturn(List.of());
        when(eventService.findDistinctHitOrEvent(eq(2L), any())).thenReturn(Optional.of(
                MemoryEvent.builder().originalText("orig").correctedText("corr").build()));
        when(practicePromptService.assemble(any())).thenReturn(
                PracticePromptResponse.builder().prompt("PROMPT").build());

        DailyPracticeRecommendResponse response = service.recommend(1L,
                DailyPracticeRecommendRequest.builder().excludeMemoryIds(List.of(1L)).build());

        assertEquals(1, response.getGoals().size());
        assertEquals(2L, response.getGoals().get(0).getMemoryId());
        assertEquals("orig", response.getGoals().get(0).getEvidenceOriginal());
    }

    @Test
    void fallbackFromRecentAnalysisDoesNotWriteCoarseMemoryRows() {
        when(memoryMapper.findByUserId(eq(7L), any())).thenReturn(List.of());
        when(growthCardStore.listDue(eq(7L), any(LocalDate.class))).thenReturn(List.of());
        when(analysisMapper.findByUserId(7L, 1, 0)).thenReturn(List.of(
                ConversationAnalysis.builder().analysisId("ana-fb").build()));
        List<ConversationAnalysisItem> rows = List.of(
                ConversationAnalysisItem.builder()
                        .analysisId("ana-fb")
                        .pointId("PAST_SIMPLE_DONE")
                        .originalSentence("Yesterday I go home.")
                        .suggestion("Yesterday I went home.")
                        .build());
        when(itemMapper.findByAnalysisId("ana-fb")).thenReturn(rows);
        ActionCardDto card = ActionCardDto.builder()
                .pointId("PAST_SIMPLE_DONE")
                .titleZh("一般过去时")
                .actionHintZh("先找时间词再改过去式")
                .examples(List.of(ActionCardDto.ExampleDto.builder()
                        .originalSentence("Yesterday I go home.")
                        .suggestion("Yesterday I went home.")
                        .build()))
                .build();
        when(analysisSupport.score(rows)).thenReturn(
                new HabitCardScorer.HabitScoreResult(card, List.of(card), List.of()));
        when(practicePromptService.assemble(any())).thenReturn(
                PracticePromptResponse.builder().prompt("FALLBACK PROMPT").build());

        DailyPracticeRecommendResponse response = service.recommend(7L, null);

        assertFalse(response.isEmpty());
        assertEquals(1, response.getGoals().size());
        assertNull(response.getGoals().get(0).getMemoryId());
        assertEquals("先找时间词再改过去式", response.getGoals().get(0).getTriggerCue());
        verify(memoryService, never()).recordAnalysisHits(anyLong(), any());
    }

    @Test
    void selectsDueVocabAndExpressionOnly() {
        LocalDateTime seen = LocalDateTime.now(fixedClock).minusDays(1);
        when(memoryMapper.findByUserId(eq(1L), any())).thenReturn(List.of(
                WeaknessMemory.builder()
                        .id(1L).userId(1L).title("G").memoryType("GRAMMAR")
                        .familyId("FAM_TENSE").pointId("PAST_SIMPLE_DONE")
                        .hitCount(2).recentHitCount(2).masteryLevel(BigDecimal.ZERO)
                        .lastSeenAt(seen).status(MemoryStatus.ACTIVE.name()).build()));
        when(eventService.findDistinctHitOrEvent(eq(1L), any())).thenReturn(Optional.empty());
        when(itemMapper.findErrorExamplesByUserId(eq(1L), any(), any(), anyInt(), any())).thenReturn(List.of());
        when(growthCardStore.listDue(eq(1L), any(LocalDate.class))).thenReturn(List.of(
                GrowthCard.builder().cardId("h1").type("habit").front("h").back("h").build(),
                GrowthCard.builder().cardId("v1").type("vocab").front("vf").back("vb").build(),
                GrowthCard.builder().cardId("e1").type("expression").front("ef").back("eb").build()));
        when(practicePromptService.assemble(any())).thenReturn(
                PracticePromptResponse.builder().prompt("PROMPT").build());

        DailyPracticeRecommendResponse response = service.recommend(1L, null);

        assertEquals(2, response.getVocabulary().size());
        assertEquals("v1", response.getVocabulary().get(0).getCardId());
        assertEquals("e1", response.getVocabulary().get(1).getCardId());
    }

    @Test
    void emptyUserGetsFallbackWithoutSeedWhenNoHistory() {
        when(memoryMapper.findByUserId(eq(3L), any())).thenReturn(List.of());
        when(analysisMapper.findByUserId(3L, 1, 0)).thenReturn(List.of());
        when(growthCardStore.listDue(eq(3L), any(LocalDate.class))).thenReturn(List.of());

        DailyPracticeRecommendResponse response = service.recommend(3L, null);

        assertTrue(response.isEmpty());
        assertEquals(DailyPracticeService.EMPTY_FALLBACK_PROMPT, response.getPrompt());
        verify(memoryService, never()).recordAnalysisHits(anyLong(), any());
    }
}
