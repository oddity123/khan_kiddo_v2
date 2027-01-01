package com.khankiddo.learning.llm;

import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConcurrentBatchExecutorTest {

    @Test
    void enforcesConcurrencyLimitAndPreservesOrder() {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();

        List<String> results = ConcurrentBatchExecutor.execute(
                "test-order",
                List.of("a", "b", "c", "d", "e"),
                2,
                2,
                err -> true,
                failure -> new IllegalStateException(failure.cause()),
                (item, index, batchNum, total, attempt) -> {
                    int now = active.incrementAndGet();
                    peak.accumulateAndGet(now, Math::max);
                    try {
                        Thread.sleep((5L - index) * 10L);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(ex);
                    } finally {
                        active.decrementAndGet();
                    }
                    return batchNum + ":" + item;
                });

        assertThat(peak.get()).isLessThanOrEqualTo(2);
        assertThat(results).containsExactly("1:a", "2:b", "3:c", "4:d", "5:e");
    }

    @Test
    void copiesMdcIntoVirtualThreadWorkers() {
        ConversationAnalysisCallLog.putAnalysisId("batch-mdc-1");
        AtomicReference<String> seen = new AtomicReference<>();
        try {
            ConcurrentBatchExecutor.execute(
                    "test-mdc",
                    List.of("only"),
                    1,
                    1,
                    err -> true,
                    failure -> new IllegalStateException(failure.cause()),
                    (item, index, batchNum, total, attempt) -> {
                        seen.set(MDC.get(ConversationAnalysisCallLog.MDC_ANALYSIS_ID));
                        return item;
                    });
        } finally {
            ConversationAnalysisCallLog.clear();
        }

        assertThat(seen.get()).isEqualTo("batch-mdc-1");
    }

    @Test
    void cancelsUnstartedInWave1AndRetriesOnlyMissingInWave2() {
        List<String> invocations = new CopyOnWriteArrayList<>();
        AtomicInteger firstFailures = new AtomicInteger();

        List<String> results = ConcurrentBatchExecutor.execute(
                "test-retry",
                List.of("a", "b", "c"),
                1,
                2,
                err -> LlmErrorClassifier.classify(err).isBatchRetryable(),
                failure -> new IllegalStateException(failure.cause()),
                (item, index, batchNum, total, attempt) -> {
                    invocations.add(item + "@" + attempt);
                    if (attempt == 1 && firstFailures.getAndIncrement() == 0) {
                        throw new IllegalStateException("transient");
                    }
                    return "ok:" + item;
                });

        assertThat(results).containsExactly("ok:a", "ok:b", "ok:c");
        assertThat(invocations.stream().filter(s -> s.endsWith("@1")).count()).isEqualTo(1);
        assertThat(invocations.stream().filter(s -> s.endsWith("@2")).count()).isEqualTo(3);
    }

    @Test
    void failsFastOnNonRetryableErrorWithoutRunningWave2() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> ConcurrentBatchExecutor.execute(
                "test-fail-fast",
                List.of("a", "b", "c"),
                1,
                2,
                err -> LlmErrorClassifier.classify(err).isBatchRetryable(),
                failure -> new IllegalStateException("failed@" + failure.failedBatchNum(), failure.cause()),
                (item, index, batchNum, total, attempt) -> {
                    calls.incrementAndGet();
                    throw StructuredLlmOutputException.truncated(FinishReason.LENGTH, 42);
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(StructuredLlmOutputException.class);

        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void invokesFailureMapperAfterExhaustingAllWaves() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> ConcurrentBatchExecutor.execute(
                "test-exhaust",
                List.of("a"),
                1,
                2,
                err -> LlmErrorClassifier.classify(err).isBatchRetryable(),
                failure -> new IllegalStateException("batch=" + failure.failedBatchNum() + "/" + failure.totalBatches(),
                        failure.cause()),
                (item, index, batchNum, total, attempt) -> {
                    calls.incrementAndGet();
                    throw new IllegalStateException("still broken");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("batch=1/1")
                .hasCauseInstanceOf(IllegalStateException.class);

        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void authErrorIsNotBatchRetryable() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> ConcurrentBatchExecutor.execute(
                "test-auth",
                List.of("a"),
                1,
                2,
                err -> LlmErrorClassifier.classify(err).isBatchRetryable(),
                failure -> new IllegalStateException(failure.cause()),
                (item, index, batchNum, total, attempt) -> {
                    calls.incrementAndGet();
                    throw new AuthenticationException("401");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(AuthenticationException.class);

        assertThat(calls.get()).isEqualTo(1);
    }
}
