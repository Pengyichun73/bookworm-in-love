package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.DependencyFailure;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.AiRuntimeProperties;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

public final class OptimizationSchedulingChecks {
    private static int passed;
    private static final AiKnowledgeMetrics METRICS = new AiKnowledgeMetrics(null, new KnowledgeSyncProperties()) {
        @Override public void add(String name, double value) { }
    };

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        passed++;
        System.out.println("PASS " + label);
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) throw new AssertionError("Bounded wait expired");
            Thread.sleep(5);
        }
    }

    private static void waitFor(CountDownLatch latch) {
        try {
            if (!latch.await(3, TimeUnit.SECONDS)) throw new AssertionError("Latch expired");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        }
    }

    private static PublicReadSingleflight.Key key(String parameters) {
        return new PublicReadSingleflight.Key("ranking", parameters, "global-public", "public-ranking-inflight-v1");
    }

    private static int count(PublicReadSingleflight reads, String field) {
        return ((Number) reads.snapshot().get(field)).intValue();
    }

    private static void singleflight() throws Exception {
        var config = new AiRuntimeProperties();
        config.getPublicReads().setSingleflightEnabled(true);
        var callers = Executors.newFixedThreadPool(4);
        var reads = new PublicReadSingleflight(config, METRICS);
        try {
            var entered = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var calls = new AtomicInteger();
            var first = callers.submit(() -> reads.read(key("music:play"), () -> {
                calls.incrementAndGet(); entered.countDown(); waitFor(release); return "current-public-result";
            }));
            waitFor(entered);
            var second = callers.submit(() -> reads.read(key("music:play"), () -> {
                calls.incrementAndGet(); return "wrong-second-read";
            }));
            await(() -> count(reads, "subscribers") == 2);
            first.cancel(true);
            await(() -> count(reads, "subscribers") == 1);
            release.countDown();
            check("current-public-result".equals(second.get(3, TimeUnit.SECONDS)) && calls.get() == 1,
                    "singleflight-one-cancellation-preserves-other-waiter");
            await(() -> count(reads, "subscribers") == 0 && count(reads, "inflightKeys") == 0);
            check("fresh".equals(reads.read(key("music:play"), () -> "fresh")), "singleflight-is-not-result-cache");
            check("other".equals(reads.read(key("book:comments"), () -> "other")), "different-ranking-key-is-independent");
            try {
                reads.read(new PublicReadSingleflight.Key("ranking", "music:play", "private:11", "public-ranking-inflight-v1"), () -> "forbidden");
                throw new AssertionError("Private scope accepted");
            } catch (IllegalArgumentException expected) {
                check(true, "private-scope-cannot-join-public-flight");
            }
            try {
                reads.read(key("failed"), () -> { throw new IllegalStateException("synthetic-failure"); });
                throw new AssertionError("Failure swallowed");
            } catch (IllegalStateException expected) {
                check("synthetic-failure".equals(expected.getMessage()), "shared-failure-propagates");
            }
            check("recovered".equals(reads.read(key("failed"), () -> "recovered")), "failed-flight-not-cached");

            var blocked = new CountDownLatch(2);
            var unblock = new CountDownLatch(1);
            var blockerOne = callers.submit(() -> reads.read(key("block-1"), () -> {
                blocked.countDown(); waitFor(unblock); return "one";
            }));
            var blockerTwo = callers.submit(() -> reads.read(key("block-2"), () -> {
                blocked.countDown(); waitFor(unblock); return "two";
            }));
            waitFor(blocked);
            var queuedCalls = new AtomicInteger();
            var queued = callers.submit(() -> reads.read(key("queued"), () -> {
                queuedCalls.incrementAndGet(); return "must-not-run";
            }));
            await(() -> count(reads, "queuedReads") == 1);
            queued.cancel(true);
            await(() -> count(reads, "queuedReads") == 0);
            unblock.countDown();
            blockerOne.get(3, TimeUnit.SECONDS);
            blockerTwo.get(3, TimeUnit.SECONDS);
            check(queuedCalls.get() == 0, "last-waiter-cancel-removes-unstarted-read");
        } finally {
            reads.close();
            callers.shutdownNow();
            callers.awaitTermination(3, TimeUnit.SECONDS);
        }
    }

    private static void retry() {
        check(DependencyFailure.status("es", 429).retryable(), "429-is-retryable");
        check(DependencyFailure.status("es", 503).retryable(), "503-is-retryable");
        check(!DependencyFailure.status("es", 401).retryable(), "401-is-permanent");
        check(!DependencyFailure.status("es", 400).retryable(), "invalid-input-is-permanent");
        check(!DependencyFailure.transport("es", new javax.net.ssl.SSLHandshakeException("fixture")).retryable(), "tls-failure-not-retried");
        check(KnowledgeFailurePolicy.classify(new IOException("fixture")).retryable(), "transport-is-retryable");
        check(!KnowledgeFailurePolicy.classify(new CancellationException()).retryable(), "cancel-not-retried");
        var now = Instant.parse("2026-12-15T00:00:00Z");
        check(DependencyFailure.parseRetryAfter("9999999999999999999999", now) == 3600, "retry-after-overflow-clamped");
        check(DependencyFailure.parseRetryAfter("-1", now) == 0, "negative-retry-after-rejected");
        check(DependencyFailure.parseRetryAfter("Tue, 15 Dec 2026 00:00:03 GMT", now) == 3, "http-date-retry-after-parsed");
        var settings = new KnowledgeSyncProperties.Retry();
        var decision = new KnowledgeFailurePolicy.Decision(true, "fixture", 5000);
        check(KnowledgeFailurePolicy.delaySeconds(1000, decision, settings) == 300, "retry-delay-honors-hard-cap");
        var delays = new HashSet<Integer>();
        var ordinary = new KnowledgeFailurePolicy.Decision(true, "fixture", 0);
        for (int sample = 0; sample < 64; sample++) {
            int delay = KnowledgeFailurePolicy.delaySeconds(2, ordinary, settings);
            if (delay < 20 || delay >= 40) throw new AssertionError("Jitter outside bounds");
            delays.add(delay);
        }
        check(delays.size() > 1, "bounded-retry-jitter-varies");
        var config = new KnowledgeSyncProperties();
        config.getRetry().setEnabled(true);
        try (var budget = KnowledgeAttemptBudget.open(config)) {
            long outer = KnowledgeAttemptBudget.remainingNanos();
            try (var nested = KnowledgeAttemptBudget.open(config)) {
                check(KnowledgeAttemptBudget.remainingNanos() <= outer, "nested-attempt-does-not-extend-deadline");
            }
        }
        check(KnowledgeAttemptBudget.remainingNanos() == null, "attempt-deadline-restored");
    }

    private static final class QueueJdbc extends JdbcTemplate {
        final Map<String, Deque<Map<String, Object>>> jobs = new LinkedHashMap<>();
        QueueJdbc() {
            long identity = 1;
            for (String kind : List.of("faq", "album", "track", "transcript")) {
                var queue = new ArrayDeque<Map<String, Object>>();
                for (int index = 0; index < 3; index++) queue.add(new HashMap<>(Map.of("id", identity++, "source_kind", kind)));
                jobs.put(kind, queue);
            }
        }
        @Override public List<Map<String, Object>> queryForList(String sql, Object... arguments) {
            if (!sql.contains("ORDER BY r.create_time,r.id") || !sql.contains("FOR UPDATE SKIP LOCKED")
                    || !sql.contains("r.retry_at<=CURRENT_TIMESTAMP(6)")) throw new AssertionError("Fair queue contract changed");
            var queue = jobs.get((String) arguments[2]);
            return queue.isEmpty() ? List.of() : List.of(queue.removeFirst());
        }
        @Override public int update(String sql, Object... arguments) {
            if (!sql.contains("lease_token=?") || !sql.contains("state='pending'")) throw new AssertionError("Lease contract changed");
            return 1;
        }
    }

    @SuppressWarnings("unchecked")
    private static void fairQueue() throws Exception {
        var config = new KnowledgeSyncProperties();
        config.setFairSchedulingEnabled(true);
        var store = new KnowledgeSyncStore(new QueueJdbc(), new DataSourceTransactionManager(), config,
                new AiProperties(), new KnowledgeChunker(new KnowledgeRetrievalProperties(), null));
        var claim = KnowledgeSyncStore.class.getDeclaredMethod("claimFair", int.class, boolean.class, String.class, Long.class);
        claim.setAccessible(true);
        var first = (List<Map<String, Object>>) claim.invoke(store, 4, true, null, null);
        check(first.stream().map(row -> row.get("source_kind")).toList().equals(List.of("faq", "album", "track", "transcript")),
                "fair-round-progresses-all-four-source-kinds");
        var second = (List<Map<String, Object>>) claim.invoke(store, 4, true, null, null);
        check(((Number) second.getFirst().get("id")).longValue() > ((Number) first.getFirst().get("id")).longValue(),
                "fair-round-consumes-oldest-before-newer");
        check(first.stream().map(row -> row.get("lease_token")).distinct().count() == 1, "fair-batch-shares-existing-lease-token");
        check(!first.getFirst().get("lease_token").equals(second.getFirst().get("lease_token")), "new-batch-has-new-lease-token");
        var scoped = (List<Map<String, Object>>) claim.invoke(store, 1, true, "transcript", null);
        check(scoped.size() == 1 && "transcript".equals(scoped.getFirst().get("source_kind")), "fair-scoped-claim-remains-scoped");
    }

    public static void main(String[] arguments) throws Exception {
        singleflight();
        retry();
        fairQueue();
        System.out.println("PASSED=" + passed);
        System.out.println("Scope: isolated JVM scheduling and failure fixtures; no real database writes, model calls, or containers.");
    }
}
