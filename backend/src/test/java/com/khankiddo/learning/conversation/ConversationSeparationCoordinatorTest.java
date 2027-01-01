package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.ConversationSeparationAi;
import com.khankiddo.learning.ai.conversation.model.ConversationMessageDto;
import com.khankiddo.learning.ai.conversation.model.SeparationResult;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.prompt.PromptLoader;
import dev.langchain4j.exception.AuthenticationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationSeparationCoordinatorTest {

    @Mock
    private ConversationSeparationAi separationAi;

    private ConversationAnalysisProperties properties;
    private ConversationSeparationCoordinator coordinator;

    @BeforeEach
    void setUp() {
        properties = new ConversationAnalysisProperties();
        properties.setBatchConcurrentLimit(2);
        properties.setSeparationBatchCharThreshold(40);
        properties.setSeparationBatchTargetChars(24);
        coordinator = new ConversationSeparationCoordinator(separationAi, new PromptLoader(), properties);
    }

    @Test
    void labeledTranscriptSkipsModelAndSplitsUserSentences() {
        String raw = """
                **User:** [KK_META v1 {"type":"practice_prompt"}]
                # Spoken English Practice Partner

                **Assistant:** Start when you are ready.

                **User:** I met Mr. Smith. He is 3.5 meters tall. We are going to
                """;
        List<ConversationAnalysisProgress> events = new ArrayList<>();

        ConversationSeparationCoordinator.Outcome outcome = coordinator.separate(raw, events::add);

        verify(separationAi, never()).separate(anyString(), anyString(), anyString());
        assertThat(outcome.messages()).extracting(ConversationMessageDto::getRole)
                .containsExactly("assistant", "user");
        assertThat(outcome.messages().get(1).getContent()).contains("Mr. Smith");
        assertThat(outcome.userSentences()).containsExactly(
                "I met Mr. Smith.",
                "He is 3.5 meters tall.",
                "We are going to");
        assertThat(outcome.aiCount()).isEqualTo(1);
        assertThat(events).anySatisfy(event -> {
            assertThat(event.getMessage()).isEqualTo("对话分离完成");
            assertThat(event.getMessageStats().getTotalMessages()).isEqualTo(2);
            assertThat(event.getMessageStats().getUserMessages()).isEqualTo(1);
            assertThat(event.getMessageStats().getAiMessages()).isEqualTo(1);
        });
    }

    @Test
    void unlabeledShortTextCallsModelOnce() {
        when(separationAi.separate(anyString(), anyString(), anyString())).thenReturn(SeparationResult.builder()
                .messages(List.of(
                        ConversationMessageDto.builder().role("user").content("I want to know.").build(),
                        ConversationMessageDto.builder().role("assistant").content("").build()))
                .build());

        ConversationSeparationCoordinator.Outcome outcome =
                coordinator.separate("yeah i want to know the leaders", ignored -> { });

        verify(separationAi).separate(anyString(), anyString(), anyString());
        assertThat(outcome.userSentences()).containsExactly("I want to know.");
        assertThat(outcome.aiCount()).isEqualTo(1);
    }

    @Test
    void unlabeledUserTurnWithTwoSentencesSplitsLikeTheClusterer() {
        when(separationAi.separate(anyString(), anyString(), anyString())).thenReturn(SeparationResult.builder()
                .messages(List.of(
                        ConversationMessageDto.builder()
                                .role("user")
                                .content("I want to know. We are going to")
                                .build(),
                        ConversationMessageDto.builder().role("assistant").content("").build()))
                .build());

        ConversationSeparationCoordinator.Outcome outcome =
                coordinator.separate("yeah i want to know the leaders", ignored -> { });

        assertThat(outcome.userSentences()).containsExactly("I want to know.", "We are going to");
        assertThat(outcome.messages()).hasSize(2);
    }

    @Test
    void unlabeledLongTextBatchesByLineAndRetriesFailedChunk() {
        AtomicInteger failures = new AtomicInteger();
        when(separationAi.separate(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            String chunk = invocation.getArgument(2);
            if (chunk.contains("beta") && failures.get() == 0) {
                failures.incrementAndGet();
                throw new IllegalStateException("transient");
            }
            return SeparationResult.builder()
                    .messages(List.of(ConversationMessageDto.builder()
                            .role("user")
                            .content(chunk.contains("alpha") ? "alpha sentence" : "beta sentence")
                            .build()))
                    .build();
        });

        String raw = "alpha line stays whole here\nbeta line stays whole here\n";
        ConversationSeparationCoordinator.Outcome outcome = coordinator.separate(raw, ignored -> { });

        assertThat(outcome.userSentences()).containsExactly("alpha sentence", "beta sentence");
        assertThat(failures.get()).isEqualTo(1);
    }

    @Test
    void ellipsisIsNotSplitIntoAFakeFragment() {
        String raw = """
                User: I think... maybe tomorrow.
                Assistant: Sounds good.
                """;

        ConversationSeparationCoordinator.Outcome outcome = coordinator.separate(raw, ignored -> { });

        verify(separationAi, never()).separate(anyString(), anyString(), anyString());
        assertThat(outcome.userSentences()).containsExactly("I think... maybe tomorrow.");
    }

    @Test
    void emptyBatchRetriesThenMergesWhenSecondAttemptHasMessages() {
        AtomicInteger emptyReturns = new AtomicInteger();
        when(separationAi.separate(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            String chunk = invocation.getArgument(2);
            if (chunk.contains("alpha") && emptyReturns.get() == 0) {
                emptyReturns.incrementAndGet();
                return SeparationResult.builder().messages(List.of()).build();
            }
            return SeparationResult.builder()
                    .messages(List.of(ConversationMessageDto.builder()
                            .role("user")
                            .content(chunk.contains("alpha") ? "alpha sentence" : "beta sentence")
                            .build()))
                    .build();
        });

        String raw = "alpha line stays whole here\nbeta line stays whole here\n";
        ConversationSeparationCoordinator.Outcome outcome = coordinator.separate(raw, ignored -> { });

        assertThat(outcome.userSentences()).containsExactly("alpha sentence", "beta sentence");
        assertThat(emptyReturns.get()).isEqualTo(1);
    }

    @Test
    void emptyBatchFailsWhenRetryIsStillEmpty() {
        when(separationAi.separate(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            String chunk = invocation.getArgument(2);
            if (chunk.contains("alpha")) {
                return SeparationResult.builder().messages(List.of()).build();
            }
            return SeparationResult.builder()
                    .messages(List.of(ConversationMessageDto.builder()
                            .role("user")
                            .content("beta sentence")
                            .build()))
                    .build();
        });

        String raw = "alpha line stays whole here\nbeta line stays whole here\n";
        assertThatThrownBy(() -> coordinator.separate(raw, ignored -> { }))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("分离批次未返回有效对话");
    }

    @Test
    void unlabeledBatchStillFailsAfterRetry() {
        when(separationAi.separate(anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("down"));

        String raw = "alpha line stays whole here\nbeta line stays whole here\n";
        assertThatThrownBy(() -> coordinator.separate(raw, ignored -> { }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("down");
    }

    @Test
    void splitByLineBudgetKeepsOversizedLineIntact() {
        List<String> chunks = ConversationSeparationCoordinator.splitByLineBudget(
                "short\n" + "x".repeat(30) + "\ny", 10);

        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(1)).hasSize(30);
    }

    @Test
    void plainParagraphDoesNotTakeDeterministicPath() {
        when(separationAi.separate(anyString(), anyString(), anyString())).thenReturn(SeparationResult.builder()
                .messages(List.of(ConversationMessageDto.builder().role("user").content("hello there").build()))
                .build());

        coordinator.separate("hello there friend", ignored -> { });

        verify(separationAi).separate(anyString(), anyString(), anyString());
    }

    @Test
    void emptyModelResultIsRejected() {
        when(separationAi.separate(anyString(), anyString(), anyString()))
                .thenReturn(SeparationResult.builder().messages(List.of()).build());

        assertThatThrownBy(() -> coordinator.separate("hello there friend", ignored -> { }))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void unlabeledBatchDoesNotRetryNonRetryableAuthError() {
        properties.setBatchConcurrentLimit(1);
        when(separationAi.separate(anyString(), anyString(), anyString()))
                .thenThrow(new AuthenticationException("401"));

        String raw = "alpha line stays whole here\nbeta line stays whole here\n";
        assertThatThrownBy(() -> coordinator.separate(raw, ignored -> { }))
                .isInstanceOf(AuthenticationException.class);

        verify(separationAi, times(1)).separate(anyString(), anyString(), anyString());
    }
}
