package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.AiRuntimeProperties;
import com.peng.tingshu.common.trace.TraceContext;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

@Component
public class RetrievalDagExecutor {
    private final boolean enabled;
    private final int queueCapacity;
    private final ThreadPoolExecutor workers;
    private final AiKnowledgeMetrics metrics;
    private final LongAdder submittedBranches = new LongAdder();
    private final LongAdder rejectedBranches = new LongAdder();
    private final LongAdder fallbackBranches = new LongAdder();
    private final LongAdder cancelledBranches = new LongAdder();

    public RetrievalDagExecutor(AiRuntimeProperties properties, AiKnowledgeMetrics metrics) {
        this.enabled = properties.isRetrievalDagEnabled();
        this.queueCapacity = properties.getRetrievalDagQueueCapacity();
        this.metrics = metrics;
        this.workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), task -> {
            Thread thread = new Thread(task, "ai-retrieval-dag");
            thread.setDaemon(true);
            return thread;
        }, new ThreadPoolExecutor.AbortPolicy());
    }

    public <A, B> Branches<A, B> run(Supplier<A> vector, Supplier<B> keyword) {
        var results = runBranches(List.of(vector, keyword), List.of("vector", "keyword"));
        @SuppressWarnings("unchecked") A vectorResult = (A) results.get(0);
        @SuppressWarnings("unchecked") B keywordResult = (B) results.get(1);
        return new Branches<>(vectorResult, keywordResult);
    }

    public <A, B, C> Branches3<A, B, C> run(Supplier<A> vector, Supplier<B> bm25, Supplier<C> keyword) {
        var results = runBranches(List.of(vector, bm25, keyword), List.of("vector", "bm25", "keyword"));
        @SuppressWarnings("unchecked") A vectorResult = (A) results.get(0);
        @SuppressWarnings("unchecked") B bm25Result = (B) results.get(1);
        @SuppressWarnings("unchecked") C keywordResult = (C) results.get(2);
        return new Branches3<>(vectorResult, bm25Result, keywordResult);
    }

    private List<Object> runBranches(List<Supplier<?>> branches, List<String> names) {
        QueryOutcome.checkCancellation();
        if (!enabled) {
            List<Object> results = new ArrayList<>(branches.size());
            for (int index = 0; index < branches.size(); index++) results.add(invoke(branches.get(index), names.get(index)));
            return results;
        }
        var execution = AiExecution.current();
        var usageContext = metrics == null ? null : metrics.captureRequestContext();
        var traceContext = TraceContext.snapshot();
        var submitted = new CopyOnWriteArrayList<Submitted<?>>();
        Runnable cancellation = () -> submitted.forEach(this::cancel);
        if (execution != null) execution.onCancel(cancellation);
        try {
            for (int index = 0; index < branches.size(); index++) {
                QueryOutcome.checkCancellation();
                try {
                    submitted.add(submit(branches.get(index), names.get(index), execution, usageContext, traceContext));
                } catch (java.util.concurrent.RejectedExecutionException saturated) {
                    rejectedBranches.increment();
                    break;
                }
            }
            QueryOutcome.checkCancellation();
            List<Object> results = new ArrayList<>(branches.size());
            for (var branch : submitted) results.add(await(branch.result()));
            for (int index = submitted.size(); index < branches.size(); index++) {
                fallbackBranches.increment();
                results.add(invoke(branches.get(index), names.get(index)));
            }
            return results;
        } finally {
            if (execution != null) execution.removeCancellation(cancellation);
            submitted.stream().filter(job -> !job.result().isDone()).forEach(this::cancel);
        }
    }

    private <T> Submitted<T> submit(Supplier<T> supplier, String name, AiExecution execution,
                                             AiKnowledgeMetrics.UsageContext usageContext,
                                             java.util.Map<String, String> traceContext) {
        CompletableFuture<T> result = new CompletableFuture<>();
        long queuedAt = System.nanoTime();
        Runnable operation = TraceContext.wrap(() -> {
            AiExecution previous = AiExecution.current();
            if (execution == null) AiExecution.clear();
            else AiExecution.install(execution);
            try (var trace = TraceContext.open(traceContext); var usage = metrics == null ? null : metrics.useRequestContext(usageContext)) {
                if (result.isCancelled()) return;
                record("retrieval.branch." + name + ".queue_ms", (System.nanoTime() - queuedAt) / 1_000_000.0);
                result.complete(invoke(supplier, name));
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            } finally {
                if (previous == null) AiExecution.clear();
                else AiExecution.install(previous);
            }
        });
        FutureTask<Void> task = new FutureTask<>(operation, null);
        workers.execute(task);
        submittedBranches.increment();
        return new Submitted<>(result, task);
    }

    private <T> T invoke(Supplier<T> supplier, String name) {
        QueryOutcome.checkCancellation();
        long startedAt = System.nanoTime();
        record("retrieval.branch." + name + ".calls", 1);
        try {
            T value = supplier.get();
            QueryOutcome.checkCancellation();
            if (value instanceof QueryResult<?> query) {
                record("retrieval.branch." + name + ".outcome." + query.outcome().name().toLowerCase(java.util.Locale.ROOT), 1);
            }
            return value;
        } finally {
            record("retrieval.branch." + name + ".duration_ms", (System.nanoTime() - startedAt) / 1_000_000.0);
        }
    }

    private void record(String metric, double value) {
        if (metrics != null) metrics.add(metric, value);
    }

    private void cancel(Submitted<?> submitted) {
        if (submitted.result().cancel(true)) cancelledBranches.increment();
        submitted.task().cancel(true);
        workers.remove((Runnable) submitted.task());
    }

    private static <T> T await(CompletableFuture<T> future) {
        try {
            while (true) {
                QueryOutcome.checkCancellation();
                try {
                    T value = future.get(50, TimeUnit.MILLISECONDS);
                    QueryOutcome.checkCancellation();
                    return value;
                } catch (TimeoutException waiting) {
                    QueryOutcome.checkCancellation();
                }
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("Retrieval interrupted");
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("Retrieval branch failed", cause);
        }
    }

    public Map<String, Object> snapshot() {
        return Map.of("enabled", enabled, "activeBranches", workers.getActiveCount(),
                "queuedBranches", workers.getQueue().size(), "queueCapacity", queueCapacity,
                "submittedBranches", submittedBranches.sum(), "rejectedBranches", rejectedBranches.sum(),
                "fallbackBranches", fallbackBranches.sum(), "cancelledBranches", cancelledBranches.sum());
    }

    @PreDestroy
    public void close() {
        workers.shutdownNow();
    }

    public record Branches<A, B>(A vector, B keyword) { }
    public record Branches3<A, B, C>(A vector, B bm25, C keyword) { }
    private record Submitted<T>(CompletableFuture<T> result, Future<?> task) { }
}
