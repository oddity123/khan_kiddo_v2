package com.khankiddo.learning.memory;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentLlmClient;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentOutcome;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentResult;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentService;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.enums.MemoryType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryEventService;
import com.khankiddo.learning.memory.service.MemoryMasteryService;
import com.khankiddo.learning.memory.service.MemoryPriorityService;
import com.khankiddo.learning.memory.vector.LearnerMemoryVectorService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.prompt.PracticePromptMeta;
import com.khankiddo.learning.prompt.PracticePromptMetaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemoryAssessmentServiceTest {

    @Mock
    private ConversationAnalysisMapper analysisMapper;
    @Mock
    private ConversationAnalysisItemMapper itemMapper;
    @Mock
    private WeaknessMemoryMapper memoryMapper;
    @Mock
    private MemoryEventMapper eventMapper;
    @Mock
    private MemoryPriorityService priorityService;
    @Mock
    private MemoryEventService eventService;
    @Mock
    private MemoryMasteryService masteryService;
    @Mock
    private MemoryAssessmentLlmClient llmClient;
    @Mock
    private ObjectProvider<LearnerMemoryVectorService> vectorServiceProvider;
    @Mock
    private LearnerMemoryVectorService vectorService;

    private WeaknessMemoryProperties properties;
    private MemoryAssessmentService assessmentService;
    private final Clock fixedClock = Clock.fixed(Instant.parse("2027-01-02T12:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        properties = new WeaknessMemoryProperties();
        assessmentService = new MemoryAssessmentService(
                properties,
                analysisMapper,
                itemMapper,
                memoryMapper,
                eventMapper,
                priorityService,
                eventService,
                masteryService,
                llmClient,
                vectorServiceProvider,
                null,
                fixedClock);
    }

    @Test
    void consumesPracticePromptMetaMarkerWithoutSessionTable() {
        WeaknessMemory metaTarget = WeaknessMemory.builder()
                .id(77L)
                .userId(1L)
                .title("spend + 时间后误接 to do")
                .memoryType(MemoryType.GRAMMAR.name())
                .pointId("GERUND_AFTER_PREP")
                .status(MemoryStatus.ACTIVE.name())
                .build();
        String marker = PracticePromptMetaSupport.formatMarker(
                new PracticePromptMeta(PracticePromptMeta.TYPE, List.of(77L), null, List.of("GERUND_AFTER_PREP")));
        String content = "User: # Spoken English Practice Partner\n" + marker
                + "\n\nAssistant: Ready!\n\nUser: Yesterday I spent two hours reading.";

        when(eventMapper.existsByUserIdAndAnalysisIdAndTypes(eq(1L), eq("ana-meta"), any())).thenReturn(false);
        when(analysisMapper.findByAnalysisIdAndUserId("ana-meta", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder().analysisId("ana-meta").conversationContent(content).build()));
        when(itemMapper.findByAnalysisId("ana-meta")).thenReturn(List.of());
        when(eventMapper.findByUserIdAndAnalysisId(1L, "ana-meta")).thenReturn(List.of());
        when(memoryMapper.findByUserIdAndIds(1L, List.of(77L))).thenReturn(List.of(metaTarget));
        when(memoryMapper.findByUserId(1L, List.of(MemoryStatus.ACTIVE.name()))).thenReturn(List.of());
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of());
        when(memoryMapper.findByIdAndUserId(77L, 1L)).thenReturn(Optional.of(metaTarget));
        when(eventService.recordSignalEvent(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(true);

        MemoryAssessmentResult.EvaluationDto eval = new MemoryAssessmentResult.EvaluationDto();
        eval.setTargetMemoryId(77L);
        eval.setOutcome(MemoryAssessmentOutcome.TRANSFER_SUCCESS.name());
        eval.setScore(92.0);
        eval.setEvidenceQuote("Yesterday I spent two hours reading.");
        when(llmClient.evaluate(any())).thenReturn(List.of(eval));

        assessmentService.assessAfterAnalysis(1L, "ana-meta");

        ArgumentCaptor<MemoryAssessmentLlmClient.AssessmentPromptContext> ctxCaptor =
                ArgumentCaptor.forClass(MemoryAssessmentLlmClient.AssessmentPromptContext.class);
        verify(llmClient).evaluate(ctxCaptor.capture());
        assertTrue(ctxCaptor.getValue().targets().get(0).fromPracticePrompt());
        verify(eventService).recordSignalEvent(
                eq(77L), eq(1L), eq("ana-meta"), eq(EvidenceType.TRANSFER_SUCCESS),
                any(), eq("Yesterday I spent two hours reading."), any(), any(), any());
        verify(masteryService).recalculateAndSave(eq(metaTarget), any(LocalDateTime.class));
    }

    @Test
    void chunkedVectorSearchPushesActiveStatusFilterAndCoversLongTail() {
        WeaknessMemory active = WeaknessMemory.builder()
                .id(12L).userId(1L).title("on the internet 搭配")
                .triggerCue("说到网上用 on the internet")
                .canonicalBad("search from internet")
                .memoryType(MemoryType.GRAMMAR.name())
                .pointId("PREP_FIXED")
                .status(MemoryStatus.ACTIVE.name()).build();
        String longTranscript = "User: " + "I like sunny weather very much. ".repeat(60)
                + "\n\nUser: At the end I found great notes on the internet.";

        when(eventMapper.existsByUserIdAndAnalysisIdAndTypes(eq(1L), eq("ana-long"), any())).thenReturn(false);
        when(analysisMapper.findByAnalysisIdAndUserId("ana-long", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder().analysisId("ana-long").conversationContent(longTranscript).build()));
        when(itemMapper.findByAnalysisId("ana-long")).thenReturn(List.of());
        when(eventMapper.findByUserIdAndAnalysisId(1L, "ana-long")).thenReturn(List.of());
        when(memoryMapper.findByUserId(1L, List.of(MemoryStatus.ACTIVE.name()))).thenReturn(List.of(active));
        when(vectorServiceProvider.getIfAvailable()).thenReturn(vectorService);
        when(vectorService.findRelevantMemoryIds(eq(1L), anyString(), eq(Set.of(MemoryStatus.ACTIVE)), anyInt()))
                .thenReturn(List.of(12L));
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of());
        when(llmClient.evaluate(any())).thenReturn(List.of());

        assessmentService.assessAfterAnalysis(1L, "ana-long");

        ArgumentCaptor<String> chunkCaptor = ArgumentCaptor.forClass(String.class);
        verify(vectorService, org.mockito.Mockito.atLeastOnce())
                .findRelevantMemoryIds(eq(1L), chunkCaptor.capture(), eq(Set.of(MemoryStatus.ACTIVE)), anyInt());
        assertTrue(chunkCaptor.getAllValues().stream().anyMatch(c -> c.contains("on the internet")));
    }

    @Test
    void rejectsUnknownMemoryIdAndUngroundedQuote() {
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(10L).userId(1L).memoryType(MemoryType.GRAMMAR.name())
                .pointId("PAST_SIMPLE_DONE").status(MemoryStatus.ACTIVE.name()).build();
        when(eventMapper.existsByUserIdAndAnalysisIdAndTypes(eq(1L), eq("ana-2"), any())).thenReturn(false);
        when(analysisMapper.findByAnalysisIdAndUserId("ana-2", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder().analysisId("ana-2").conversationContent("User: Today is sunny and warm.").build()));
        when(itemMapper.findByAnalysisId("ana-2")).thenReturn(List.of());
        when(memoryMapper.findByUserId(1L, List.of(MemoryStatus.ACTIVE.name()))).thenReturn(List.of());
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of(memory));

        MemoryAssessmentResult.EvaluationDto unknown = new MemoryAssessmentResult.EvaluationDto();
        unknown.setTargetMemoryId(999L);
        unknown.setOutcome("TRANSFER_SUCCESS");
        unknown.setEvidenceQuote("Today is sunny and warm.");

        MemoryAssessmentResult.EvaluationDto hallucinated = new MemoryAssessmentResult.EvaluationDto();
        hallucinated.setTargetMemoryId(10L);
        hallucinated.setOutcome("TRANSFER_SUCCESS");
        hallucinated.setEvidenceQuote("Yesterday I visited Paris.");

        when(llmClient.evaluate(any())).thenReturn(List.of(unknown, hallucinated));

        assessmentService.assessAfterAnalysis(1L, "ana-2");

        verify(eventService, never()).recordSignalEvent(
                any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(masteryService, never()).recalculateAndSave(any(), any());
    }

    @Test
    void doesNotCrossContaminateStage2ErrorsAcrossSiblingMemoriesUnderSamePointId() {
        WeaknessMemory m4 = WeaknessMemory.builder()
                .id(4L).userId(1L).memoryType(MemoryType.GRAMMAR.name())
                .title("start 后误接动词原形").pointId("GERUND_AFTER_PREP")
                .status(MemoryStatus.ACTIVE.name()).build();
        WeaknessMemory m6 = WeaknessMemory.builder()
                .id(6L).userId(1L).memoryType(MemoryType.GRAMMAR.name())
                .title("spend + 时间后误接 to do").pointId("GERUND_AFTER_PREP")
                .status(MemoryStatus.ACTIVE.name()).build();
        ConversationAnalysisItem spendErr = ConversationAnalysisItem.builder()
                .id(4777L).analysisId("ana-sibling").pointId("GERUND_AFTER_PREP")
                .originalSentence("Usually I spend thirty minutes to listen to English news.")
                .suggestion("Usually I spend thirty minutes listening to English news.")
                .build();
        MemoryEvent hitForM6 = MemoryEvent.builder()
                .memoryId(6L).userId(1L).analysisId("ana-sibling")
                .analysisItemId(4777L).eventType(EvidenceType.HIT.name()).build();

        when(eventMapper.existsByUserIdAndAnalysisIdAndTypes(eq(1L), eq("ana-sibling"), any())).thenReturn(false);
        when(analysisMapper.findByAnalysisIdAndUserId("ana-sibling", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder()
                        .analysisId("ana-sibling")
                        .conversationContent("User: I started writing daily. Usually I spend thirty minutes to listen to English news.")
                        .build()));
        when(itemMapper.findByAnalysisId("ana-sibling")).thenReturn(List.of(spendErr));
        when(eventMapper.findByUserIdAndAnalysisId(1L, "ana-sibling")).thenReturn(List.of(hitForM6));
        when(memoryMapper.findByUserId(1L, List.of(MemoryStatus.ACTIVE.name()))).thenReturn(List.of());
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of(m4, m6));
        when(llmClient.evaluate(any())).thenReturn(List.of());

        assessmentService.assessAfterAnalysis(1L, "ana-sibling");

        ArgumentCaptor<MemoryAssessmentLlmClient.AssessmentPromptContext> ctxCaptor =
                ArgumentCaptor.forClass(MemoryAssessmentLlmClient.AssessmentPromptContext.class);
        verify(llmClient).evaluate(ctxCaptor.capture());

        List<MemoryAssessmentLlmClient.AssessmentTarget> targets = ctxCaptor.getValue().targets();
        assertEquals(2, targets.size());
        MemoryAssessmentLlmClient.AssessmentTarget t4 = targets.stream()
                .filter(t -> Long.valueOf(4L).equals(t.memory().getId())).findFirst().orElseThrow();
        MemoryAssessmentLlmClient.AssessmentTarget t6 = targets.stream()
                .filter(t -> Long.valueOf(6L).equals(t.memory().getId())).findFirst().orElseThrow();

        assertEquals(List.of(), t4.stage2Errors());
        assertEquals(1, t6.stage2Errors().size());
        assertEquals(4777L, t6.stage2Errors().get(0).getId());
    }

    @Test
    void alreadyAssessedAnalysisIdIsSkippedIdempotentlyForFreeChat() {
        when(eventMapper.existsByUserIdAndAnalysisIdAndTypes(eq(1L), eq("ana-done"), any())).thenReturn(true);

        assessmentService.assessAfterAnalysis(1L, "ana-done");

        verify(analysisMapper, never()).findByAnalysisIdAndUserId(any(), any());
        verify(llmClient, never()).evaluate(any());
    }
}
