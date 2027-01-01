package com.khankiddo.learning.llm;

import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 通用并发分批执行引擎：
 * 虚拟线程 + 信号量限流 + MDC 透传 + 首波早停 + 按错误可重试性控制的多波重跑 + 保序结果收集。
 */
@Slf4j
public final class ConcurrentBatchExecutor {

    private static final String INTERRUPTED_MESSAGE = "分批分析被中断";

    private ConcurrentBatchExecutor() {
    }

    @FunctionalInterface
    public interface BatchTask<T, R> {
        R run(T item, int index, int batchNum, int totalBatches, int attempt);
    }

    public record FailureInfo(int failedIndex, int failedBatchNum, int totalBatches, Throwable cause) {
    }

    public static <T, R> List<R> execute(
            String label,
            List<T> items,
            int concurrentLimit,
            int maxWaves,
            Predicate<Throwable> retryable,
            Function<FailureInfo, RuntimeException> failureMapper,
            BatchTask<T, R> task) {
        if (CollectionUtils.isEmpty(items)) {
            return List.of();
        }

        int total = items.size();
        int permits = Math.max(1, concurrentLimit);
        int waves = Math.max(1, maxWaves);

        List<R> ordered = Collections.synchronizedList(new ArrayList<>(Collections.nCopies(total, null)));
        Throwable[] errors = new Throwable[total];
        Semaphore semaphore = new Semaphore(permits);

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int wave = 1; wave <= waves; wave++) {
                List<Integer> targets = wave == 1 ? allIndexes(total) : missingIndexes(ordered);
                if (targets.isEmpty()) {
                    break;
                }
                if (wave > 1) {
                    Throwable nonRetryable = findNonRetryable(targets, errors, retryable);
                    if (nonRetryable != null) {
                        log.warn("分批执行遇到不可重试错误，跳过第 {} 波重试 label={}, category={}",
                                wave, label, LlmErrorClassifier.classify(nonRetryable));
                        break;
                    }
                    log.info("分批执行准备重试失败或未开始批次 label={}, wave={}, indexes={}",
                            label, wave, targets.stream().map(i -> i + 1).toList());
                }
                boolean cancelUnstartedOnFailure = wave < waves;
                runWave(executor, label, items, semaphore, ordered, errors,
                        wave, cancelUnstartedOnFailure, targets, task);
            }
        }

        List<Integer> stillMissing = missingIndexes(ordered);
        if (!stillMissing.isEmpty()) {
            int failedIndex = pickFailedIndex(stillMissing, errors);
            throw failureMapper.apply(new FailureInfo(
                    failedIndex, failedIndex + 1, total, errors[failedIndex]));
        }
        return new ArrayList<>(ordered);
    }

    private static <T, R> void runWave(
            ExecutorService executor,
            String label,
            List<T> items,
            Semaphore semaphore,
            List<R> ordered,
            Throwable[] errors,
            int attempt,
            boolean cancelUnstartedOnFailure,
            List<Integer> targets,
            BatchTask<T, R> task) {
        int total = items.size();
        AtomicBoolean cancelUnstarted = new AtomicBoolean(false);
        Map<String, String> parentMdc = ConversationAnalysisCallLog.copyContext();
        List<Future<?>> futures = new ArrayList<>(targets.size());
        for (int targetIndex : targets) {
            final int index = targetIndex;
            futures.add(executor.submit(() -> {
                ConversationAnalysisCallLog.runWithCopiedContext(parentMdc, () ->
                        runOneBatch(label, items.get(index), index, total, attempt,
                                semaphore, ordered, errors, cancelUnstartedOnFailure, cancelUnstarted, task));
                return null;
            }));
        }
        awaitAll(futures, cancelUnstarted);
    }

    private static <T, R> void runOneBatch(
            String label,
            T item,
            int index,
            int total,
            int attempt,
            Semaphore semaphore,
            List<R> ordered,
            Throwable[] errors,
            boolean cancelUnstartedOnFailure,
            AtomicBoolean cancelUnstarted,
            BatchTask<T, R> task) {
        int batchNum = index + 1;
        if (cancelUnstarted.get()) {
            log.info("分批执行跳过未开始批次 label={}, batchNum={}/{}, attempt={}",
                    label, batchNum, total, attempt);
            return;
        }
        try {
            semaphore.acquire();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            cancelUnstarted.set(true);
            throw new BadRequestException(INTERRUPTED_MESSAGE);
        }
        try {
            if (cancelUnstarted.get()) {
                log.info("分批执行跳过未开始批次 label={}, batchNum={}/{}, attempt={}",
                        label, batchNum, total, attempt);
                return;
            }
            R result = task.run(item, index, batchNum, total, attempt);
            if (result == null) {
                throw new IllegalStateException("分批任务返回空结果");
            }
            ordered.set(index, result);
            errors[index] = null;
        } catch (RuntimeException ex) {
            if (ex instanceof BadRequestException badRequest && INTERRUPTED_MESSAGE.equals(badRequest.getMessage())) {
                throw badRequest;
            }
            errors[index] = ex;
            if (cancelUnstartedOnFailure) {
                cancelUnstarted.set(true);
            }
            log.warn("分批执行失败 label={}, batchNum={}/{}, attempt={}: {}",
                    label, batchNum, total, attempt, ex.toString());
        } finally {
            semaphore.release();
        }
    }

    private static void awaitAll(List<Future<?>> futures, AtomicBoolean cancelUnstarted) {
        for (Future<?> future : futures) {
            try {
                future.get();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                cancelUnstarted.set(true);
                cancelRemaining(futures);
                throw new BadRequestException(INTERRUPTED_MESSAGE);
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                if (cause instanceof BadRequestException badRequest
                        && INTERRUPTED_MESSAGE.equals(badRequest.getMessage())) {
                    cancelUnstarted.set(true);
                    cancelRemaining(futures);
                    throw badRequest;
                }
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new IllegalStateException(cause);
            }
        }
    }

    private static void cancelRemaining(List<Future<?>> futures) {
        for (Future<?> future : futures) {
            future.cancel(true);
        }
    }

    private static Throwable findNonRetryable(
            List<Integer> targets,
            Throwable[] errors,
            Predicate<Throwable> retryable) {
        for (int index : targets) {
            Throwable err = errors[index];
            if (err != null && !retryable.test(err)) {
                return err;
            }
        }
        return null;
    }

    private static int pickFailedIndex(List<Integer> stillMissing, Throwable[] errors) {
        for (int index : stillMissing) {
            if (errors[index] != null) {
                return index;
            }
        }
        return stillMissing.getFirst();
    }

    private static List<Integer> allIndexes(int total) {
        List<Integer> indexes = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            indexes.add(i);
        }
        return indexes;
    }

    private static <R> List<Integer> missingIndexes(List<R> ordered) {
        List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i) == null) {
                missing.add(i);
            }
        }
        return missing;
    }
}
