package com.khankiddo.learning.memory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentLlmClient;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentOutcome;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentResult;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentService;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.PracticeAttempt;
import com.khankiddo.learning.memory.domain.PracticeSession;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.enums.MemoryType;
import com.khankiddo.learning.memory.enums.PracticeSessionStatus;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.PracticeAttemptMapper;
import com.khankiddo.learning.memory.mapper.PracticeSessionMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import com.khankiddo.learning.memory.service.MemoryEventService;
import com.khankiddo.learning.memory.service.MemoryMasteryService;
import com.khankiddo.learning.memory.service.MemoryPriorityService;
import com.khankiddo.learning.memory.vector.LearnerMemoryVectorService;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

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
    private PracticeSessionMapper sessionMapper;
    @Mock
    private PracticeAttemptMapper attemptMapper;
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

    private WeaknessMemoryProperties properties;
    private MemoryAssessmentService assessmentService;
    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-11-23T12:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        properties = new WeaknessMemoryProperties();
        assessmentService = new MemoryAssessmentService(
                properties,
                analysisMapper,
                itemMapper,
                memoryMapper,
                eventMapper,
                sessionMapper,
                attemptMapper,
                priorityService,
                eventService,
                masteryService,
                llmClient,
                vectorServiceProvider,
                new ObjectMapper(),
                null,
                fixedClock);
    }

    @Test
    void boundSessionPracticeErrorRecordsAttemptWithoutTouchingHitCount() {
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(10L)
                .userId(1L)
                .title("一般过去时")
                .memoryType(MemoryType.GRAMMAR.name())
                .familyId("FAM_TENSE")
                .pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.PRACTICING.name())
                .hitCount(2)
                .build();
        PracticeSession session = PracticeSession.builder()
                .id(55L)
                .userId(1L)
                .memoryId(10L)
                .targetPointId("PAST_SIMPLE_DONE")
                .status(PracticeSessionStatus.IN_PROGRESS.name())
                .sourceConversationId("conv-abc")
                .totalAttempts(0)
                .correctAttempts(0)
                .build();

        when(sessionMapper.findIdsByUserIdAndAnalysisId(1L, "ana-1")).thenReturn(List.of());
        when(analysisMapper.findByAnalysisIdAndUserId("ana-1", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder()
                        .analysisId("ana-1")
                        .conversationContent("User: Yesterday I go to work by bus.")
                        .build()));
        when(sessionMapper.findInProgressByUserIdAndSourceConversation(1L, "conv-abc"))
                .thenReturn(List.of(session));
        when(sessionMapper.completeIfInProgress(session)).thenReturn(1);
        when(itemMapper.findByAnalysisId("ana-1")).thenReturn(List.of());
        when(memoryMapper.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(memory));
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of());
        when(attemptMapper.maxAttemptNo(55L)).thenReturn(0);

        MemoryAssessmentResult.EvaluationDto eval = new MemoryAssessmentResult.EvaluationDto();
        eval.setTargetMemoryId(10L);
        eval.setOutcome(MemoryAssessmentOutcome.PRACTICE_ERROR.name());
        eval.setIsCorrect(false);
        eval.setIndependent(false);
        eval.setHintUsed(false);
        eval.setScore(20.0);
        eval.setEvidenceQuote("Yesterday I go to work by bus.");
        eval.setExpectedResponse("Yesterday I went to work by bus.");
        eval.setFeedback("过去时间仍用了原形 go");
        when(llmClient.evaluate(any())).thenReturn(List.of(eval));

        assessmentService.assessAfterAnalysis(1L, "ana-1", "conv-abc");

        ArgumentCaptor<PracticeAttempt> attemptCaptor = ArgumentCaptor.forClass(PracticeAttempt.class);
        verify(attemptMapper).insert(attemptCaptor.capture());
        assertFalse(attemptCaptor.getValue().getIsCorrect());
        assertEquals("Yesterday I go to work by bus.", attemptCaptor.getValue().getUserResponse());

        verify(sessionMapper).completeIfInProgress(session);
        assertEquals(PracticeSessionStatus.COMPLETED.name(), session.getStatus());
        assertEquals("ana-1", session.getAnalysisId());

        verify(eventService).recordSignalEvent(
                eq(10L), eq(1L), eq("ana-1"),
                eq(EvidenceType.PRACTICE_ERROR), eq("ATTEMPT:55:1"),
                eq("Yesterday I go to work by bus."), eq("Yesterday I went to work by bus."),
                any(BigDecimal.class), any(LocalDateTime.class));
        verify(masteryService).recalculateAndSave(eq(memory), any(LocalDateTime.class));
        assertEquals(2, memory.getHitCount());
    }

    @Test
    void rejectsUnknownMemoryIdAndUngroundedQuote() {
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(10L)
                .userId(1L)
                .memoryType(MemoryType.GRAMMAR.name())
                .pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.ACTIVE.name())
                .build();
        when(sessionMapper.findIdsByUserIdAndAnalysisId(1L, "ana-2")).thenReturn(List.of());
        when(analysisMapper.findByAnalysisIdAndUserId("ana-2", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder()
                        .analysisId("ana-2")
                        .conversationContent("User: Today is sunny and warm.")
                        .build()));
        when(itemMapper.findByAnalysisId("ana-2")).thenReturn(List.of());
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

        assessmentService.assessAfterAnalysis(1L, "ana-2", null);

        verify(eventService, never()).recordSignalEvent(
                any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(masteryService, never()).recalculateAndSave(any(), any());
    }

    @Test
    void supportsTwoMemoriesUnderSamePointIdIndependently() {
        WeaknessMemory m1 = WeaknessMemory.builder()
                .id(10L).userId(1L).memoryType(MemoryType.GRAMMAR.name())
                .title("spend + time + doing").pointId("NONFINITE_GERUND")
                .status(MemoryStatus.ACTIVE.name()).build();
        WeaknessMemory m2 = WeaknessMemory.builder()
                .id(11L).userId(1L).memoryType(MemoryType.GRAMMAR.name())
                .title("look forward to + doing").pointId("NONFINITE_GERUND")
                .status(MemoryStatus.ACTIVE.name()).build();

        when(sessionMapper.findIdsByUserIdAndAnalysisId(1L, "ana-same-pt")).thenReturn(List.of());
        when(analysisMapper.findByAnalysisIdAndUserId("ana-same-pt", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder()
                        .analysisId("ana-same-pt")
                        .conversationContent("User: I spent two hours reading docs. I look forward to meeting you.")
                        .build()));
        when(itemMapper.findByAnalysisId("ana-same-pt")).thenReturn(List.of());
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of(m1, m2));
        when(memoryMapper.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(m1));
        when(memoryMapper.findByIdAndUserId(11L, 1L)).thenReturn(Optional.of(m2));
        when(eventService.recordSignalEvent(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(true);

        MemoryAssessmentResult.EvaluationDto e1 = new MemoryAssessmentResult.EvaluationDto();
        e1.setTargetMemoryId(10L);
        e1.setOutcome(MemoryAssessmentOutcome.TRANSFER_SUCCESS.name());
        e1.setScore(92.0);
        e1.setEvidenceQuote("I spent two hours reading docs.");

        MemoryAssessmentResult.EvaluationDto e2 = new MemoryAssessmentResult.EvaluationDto();
        e2.setTargetMemoryId(11L);
        e2.setOutcome(MemoryAssessmentOutcome.TRANSFER_SUCCESS.name());
        e2.setScore(90.0);
        e2.setEvidenceQuote("I look forward to meeting you.");

        when(llmClient.evaluate(any())).thenReturn(List.of(e1, e2));

        assessmentService.assessAfterAnalysis(1L, "ana-same-pt", null);

        verify(eventService).recordSignalEvent(
                eq(10L), eq(1L), eq("ana-same-pt"), eq(EvidenceType.TRANSFER_SUCCESS),
                any(), eq("I spent two hours reading docs."), any(), any(), any());
        verify(eventService).recordSignalEvent(
                eq(11L), eq(1L), eq("ana-same-pt"), eq(EvidenceType.TRANSFER_SUCCESS),
                any(), eq("I look forward to meeting you."), any(), any(), any());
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
                .id(4777L)
                .analysisId("ana-sibling")
                .pointId("GERUND_AFTER_PREP")
                .originalSentence("Usually I spend thirty minutes to listen to English news.")
                .suggestion("Usually I spend thirty minutes listening to English news.")
                .build();
        MemoryEvent hitForM6 = MemoryEvent.builder()
                .memoryId(6L)
                .userId(1L)
                .analysisId("ana-sibling")
                .analysisItemId(4777L)
                .eventType(EvidenceType.HIT.name())
                .build();

        when(sessionMapper.findIdsByUserIdAndAnalysisId(1L, "ana-sibling")).thenReturn(List.of());
        when(analysisMapper.findByAnalysisIdAndUserId("ana-sibling", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder()
                        .analysisId("ana-sibling")
                        .conversationContent("User: I started writing daily. Usually I spend thirty minutes to listen to English news.")
                        .build()));
        when(itemMapper.findByAnalysisId("ana-sibling")).thenReturn(List.of(spendErr));
        when(eventMapper.findByUserIdAndAnalysisId(1L, "ana-sibling")).thenReturn(List.of(hitForM6));
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of(m4, m6));
        when(llmClient.evaluate(any())).thenReturn(List.of());

        assessmentService.assessAfterAnalysis(1L, "ana-sibling", null);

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
    void missingSourceConversationIdDoesNotGuessUnboundSessions() {
        when(sessionMapper.findIdsByUserIdAndAnalysisId(1L, "ana-3")).thenReturn(List.of());
        when(analysisMapper.findByAnalysisIdAndUserId("ana-3", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder()
                        .analysisId("ana-3")
                        .conversationContent("User: I love coffee.")
                        .build()));
        when(itemMapper.findByAnalysisId("ana-3")).thenReturn(List.of());
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of());

        assessmentService.assessAfterAnalysis(1L, "ana-3", null);

        verify(sessionMapper, never()).findInProgressByUserIdAndSourceConversation(any(), any());
        verify(sessionMapper, never()).completeIfInProgress(any());
        verify(attemptMapper, never()).insert(any());
    }

    @Test
    void alreadyAssessedAnalysisIdIsSkippedIdempotently() {
        when(sessionMapper.findIdsByUserIdAndAnalysisId(1L, "ana-done")).thenReturn(List.of(55L));

        assessmentService.assessAfterAnalysis(1L, "ana-done", "conv-abc");

        verify(analysisMapper, never()).findByAnalysisIdAndUserId(any(), any());
        verify(llmClient, never()).evaluate(any());
        verify(attemptMapper, never()).insert(any());
    }

    @Test
    void concurrentDuplicateCompletionSkipsAttemptAndEvent() {
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(10L)
                .userId(1L)
                .memoryType(MemoryType.GRAMMAR.name())
                .pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.PRACTICING.name())
                .build();
        PracticeSession session = PracticeSession.builder()
                .id(88L)
                .userId(1L)
                .memoryId(10L)
                .targetPointId("PAST_SIMPLE_DONE")
                .status(PracticeSessionStatus.IN_PROGRESS.name())
                .sourceConversationId("conv-race")
                .totalAttempts(0)
                .correctAttempts(0)
                .build();

        when(sessionMapper.findIdsByUserIdAndAnalysisId(1L, "ana-race")).thenReturn(List.of());
        when(analysisMapper.findByAnalysisIdAndUserId("ana-race", 1L)).thenReturn(Optional.of(
                ConversationAnalysis.builder()
                        .analysisId("ana-race")
                        .conversationContent("User: Yesterday I went home early.")
                        .build()));
        when(sessionMapper.findInProgressByUserIdAndSourceConversation(1L, "conv-race"))
                .thenReturn(List.of(session));
        when(sessionMapper.completeIfInProgress(session)).thenReturn(0);
        when(itemMapper.findByAnalysisId("ana-race")).thenReturn(List.of());
        when(memoryMapper.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(memory));
        when(priorityService.selectDailyTargets(eq(1L), any(), anyInt(), any())).thenReturn(List.of());

        MemoryAssessmentResult.EvaluationDto eval = new MemoryAssessmentResult.EvaluationDto();
        eval.setTargetMemoryId(10L);
        eval.setOutcome(MemoryAssessmentOutcome.TRANSFER_SUCCESS.name());
        eval.setScore(95.0);
        eval.setEvidenceQuote("Yesterday I went home early.");
        when(llmClient.evaluate(any())).thenReturn(List.of(eval));

        assessmentService.assessAfterAnalysis(1L, "ana-race", "conv-race");

        verify(attemptMapper, never()).insert(any());
        verify(eventService, never()).recordSignalEvent(
                any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(masteryService, never()).recalculateAndSave(any(), any());
    }
}
