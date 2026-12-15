package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.AiRuntimeProperties;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

@Component
public final class PublicReadSingleflight {
    public record Key(String operation, String parameters, String scope, String cacheVersion) { }
    private final AiRuntimeProperties.PublicReads config;
    private final AiKnowledgeMetrics metrics;
    private final Map<Key, Flight<?>> flights = new HashMap<>();
    private final ThreadPoolExecutor workers;
    private int subscribers;
    private boolean closed;
    private final LongAdder startedReads = new LongAdder();
    private final LongAdder joinedReads = new LongAdder();
    private final LongAdder completedReads = new LongAdder();
    private final LongAdder failedReads = new LongAdder();
    private final LongAdder cancelledSubscribers = new LongAdder();
    private final LongAdder timedOutSubscribers = new LongAdder();

    public PublicReadSingleflight(AiRuntimeProperties properties, AiKnowledgeMetrics metrics) {
        config = properties.getPublicReads();
        this.metrics = metrics;
        workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(config.getMaxKeys()), operation -> {
                    Thread thread = new Thread(operation, "ai-public-read");
                    thread.setDaemon(true);
                    return thread;
                });
    }

    <T> T read(Key key, Supplier<T> operation) {
        QueryOutcome.checkCancellation();
        if (!config.isSingleflightEnabled()) return operation.get();
        if (!"global-public".equals(key.scope()) || !"public-ranking-inflight-v1".equals(key.cacheVersion())
                || !java.util.Set.of("categories", "ranking").contains(key.operation())) {
            throw new IllegalArgumentException("Unsupported shared public read");
        }
        Flight<T> flight;
        synchronized (flights) {
            if (closed || subscribers >= config.getMaxSubscribers()) {
                metrics.add("public_read.capacity_rejected", 1);
                throw new RejectedExecutionException("Public read subscriber capacity");
            }
            @SuppressWarnings("unchecked") Flight<T> existing = (Flight<T>) flights.get(key);
            flight = existing;
            if (flight == null) {
                if (flights.size() >= config.getMaxKeys()) {
                    metrics.add("public_read.capacity_rejected", 1);
                    throw new RejectedExecutionException("Public read key capacity");
                }
                flight = new Flight<>();
                Flight<T> submitted = flight;
                flight.task = new FutureTask<>(() -> {
                    synchronized (flights) {
                        if (submitted.waiters == 0 || submitted.result.isDone()) return null;
                        submitted.started = true;
                    }
                    AiExecution.clear();
                    org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
                    long startedAt = System.nanoTime();
                    try (var trace = com.peng.tingshu.common.trace.TraceContext.open(Map.of())) {
                        com.peng.tingshu.common.trace.TraceContext.ensureId();
                        T value = operation.get();
                        completedReads.increment();
                        metrics.add("public_read.completed", 1);
                        synchronized (flights) {
                            flights.remove(key, submitted);
                            submitted.result.complete(value);
                        }
                    } catch (Throwable failure) {
                        failedReads.increment();
                        metrics.add("public_read.failed", 1);
                        synchronized (flights) {
                            flights.remove(key, submitted);
                            submitted.result.completeExceptionally(failure);
                        }
                    } finally {
                        metrics.add("public_read." + key.operation() + ".upstream_ms", (System.nanoTime() - startedAt) / 1_000_000.0);
                        AiExecution.clear();
                        org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
                    }
                    return null;
                });
                flight.waiters = 1;
                flights.put(key, flight);
                try {
                    workers.execute(flight.task);
                } catch (RejectedExecutionException rejected) {
                    flights.remove(key, flight);
                    flight.result.completeExceptionally(rejected);
                    throw rejected;
                }
                metrics.add("public_read.started", 1);
                startedReads.increment();
            } else {
                flight.waiters++;
                metrics.add("public_read.joined", 1);
                joinedReads.increment();
            }
            subscribers++;
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(config.getWaitTimeoutMs());
        long waitingAt = System.nanoTime();
        try {
            while (true) {
                QueryOutcome.checkCancellation();
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw new TimeoutException("Public read wait expired");
                try {
                    T value = flight.result.get(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(50)), TimeUnit.NANOSECONDS);
                    QueryOutcome.checkCancellation();
                    return value;
                } catch (TimeoutException waiting) {
                    if (System.nanoTime() >= deadline) throw waiting;
                }
            }
        } catch (InterruptedException interrupted) {
            cancelledSubscribers.increment();
            metrics.add("public_read.subscriber_cancelled", 1);
            Thread.currentThread().interrupt();
            throw new CancellationException("Public read subscriber interrupted");
        } catch (CancellationException cancelled) {
            cancelledSubscribers.increment();
            metrics.add("public_read.subscriber_cancelled", 1);
            throw cancelled;
        } catch (TimeoutException expired) {
            timedOutSubscribers.increment();
            metrics.add("public_read.subscriber_timeout", 1);
            throw new IllegalStateException("Public read unavailable", expired);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof RuntimeException runtime) throw runtime;
            if (failure.getCause() instanceof Error error) throw error;
            throw new IllegalStateException("Public read failed", failure.getCause());
        } finally {
            metrics.add("public_read." + key.operation() + ".wait_ms", (System.nanoTime() - waitingAt) / 1_000_000.0);
            synchronized (flights) {
                subscribers--;
                flight.waiters--;
                if (flight.waiters == 0 && !flight.started && !flight.result.isDone()) {
                    flights.remove(key, flight);
                    flight.task.cancel(false);
                    workers.remove(flight.task);
                    flight.result.cancel(false);
                }
            }
        }
    }

    @PreDestroy
    public void close() {
        synchronized (flights) {
            closed = true;
            flights.values().forEach(flight -> {
                flight.result.completeExceptionally(new RejectedExecutionException("Public reads stopping"));
                flight.task.cancel(true);
            });
            flights.clear();
        }
        workers.shutdownNow();
    }

    public Map<String, Object> snapshot() {
        synchronized (flights) {
            return Map.ofEntries(Map.entry("enabled", config.isSingleflightEnabled()), Map.entry("inflightKeys", flights.size()),
                    Map.entry("subscribers", subscribers), Map.entry("queuedReads", workers.getQueue().size()),
                    Map.entry("activeReads", workers.getActiveCount()), Map.entry("maxKeys", config.getMaxKeys()),
                    Map.entry("maxSubscribers", config.getMaxSubscribers()), Map.entry("waitTimeoutMs", config.getWaitTimeoutMs()),
                    Map.entry("startedReads", startedReads.sum()), Map.entry("joinedReads", joinedReads.sum()),
                    Map.entry("completedReads", completedReads.sum()), Map.entry("failedReads", failedReads.sum()),
                    Map.entry("cancelledSubscribers", cancelledSubscribers.sum()), Map.entry("timedOutSubscribers", timedOutSubscribers.sum()));
        }
    }

    private static final class Flight<T> {
        private final CompletableFuture<T> result = new CompletableFuture<>();
        private FutureTask<Void> task;
        private int waiters;
        private boolean started;
    }
}
