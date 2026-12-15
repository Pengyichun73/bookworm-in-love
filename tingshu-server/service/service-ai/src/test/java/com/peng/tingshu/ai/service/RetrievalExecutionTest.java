package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.AiRuntimeProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class RetrievalExecutionTest {
    @Test
    void dagRunsIndependentBranchesConcurrentlyAndReturnsInDeclaredOrder() throws Exception {
        var properties = new AiRuntimeProperties();
        properties.setRetrievalDagEnabled(true);
        var executor = new RetrievalDagExecutor(properties, mock(AiKnowledgeMetrics.class));
        var arrived = new CountDownLatch(2);
        try {
            var result = executor.run(() -> branch(arrived, "vector"), () -> branch(arrived, "keyword"));

            assertEquals("vector", result.vector());
            assertEquals("keyword", result.keyword());
        } finally {
            executor.close();
        }
    }

    @Test
    void singleflightSharesOnePublicReadAcrossConcurrentSubscribers() throws Exception {
        var properties = new AiRuntimeProperties();
        properties.getPublicReads().setSingleflightEnabled(true);
        var metrics = mock(AiKnowledgeMetrics.class);
        var joined = new CountDownLatch(1);
        doAnswer(invocation -> {
            if ("public_read.joined".equals(invocation.getArgument(0))) joined.countDown();
            return null;
        }).when(metrics).add(anyString(), anyDouble());
        var singleflight = new PublicReadSingleflight(properties, metrics);
        var pool = Executors.newFixedThreadPool(2);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var key = new PublicReadSingleflight.Key("ranking", "1:playStatNum:current", "global-public", "public-ranking-inflight-v1");
        try {
            Future<String> first = pool.submit(() -> singleflight.read(key, () -> {
                calls.incrementAndGet();
                started.countDown();
                await(release);
                return "snapshot";
            }));
            assertTrue(started.await(2, TimeUnit.SECONDS));
            Future<String> second = pool.submit(() -> singleflight.read(key, () -> {
                calls.incrementAndGet();
                return "duplicate";
            }));
            assertTrue(joined.await(2, TimeUnit.SECONDS));
            release.countDown();

            assertEquals("snapshot", first.get(2, TimeUnit.SECONDS));
            assertEquals("snapshot", second.get(2, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
        } finally {
            release.countDown();
            pool.shutdownNow();
            singleflight.close();
            assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS));
        }
    }

    @Test
    void cancellingOneSingleflightSubscriberDoesNotCancelAnother() throws Exception {
        var properties = new AiRuntimeProperties();
        properties.getPublicReads().setSingleflightEnabled(true);
        properties.getPublicReads().setWaitTimeoutMs(5000);
        var metrics = mock(AiKnowledgeMetrics.class);
        var joined = new CountDownLatch(1);
        doAnswer(invocation -> {
            if ("public_read.joined".equals(invocation.getArgument(0))) joined.countDown();
            return null;
        }).when(metrics).add(anyString(), anyDouble());
        var singleflight = new PublicReadSingleflight(properties, metrics);
        var pool = Executors.newFixedThreadPool(2);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var key = new PublicReadSingleflight.Key("categories", "current", "global-public", "public-ranking-inflight-v1");
        try {
            Future<String> cancelled = pool.submit(() -> singleflight.read(key, () -> {
                started.countDown();
                await(release);
                return "categories";
            }));
            assertTrue(started.await(2, TimeUnit.SECONDS));
            Future<String> survivor = pool.submit(() -> singleflight.read(key, () -> "duplicate"));
            assertTrue(joined.await(2, TimeUnit.SECONDS));
            cancelled.cancel(true);
            release.countDown();

            assertEquals("categories", survivor.get(2, TimeUnit.SECONDS));
            assertThrows(java.util.concurrent.CancellationException.class, cancelled::get);
        } finally {
            release.countDown();
            pool.shutdownNow();
            singleflight.close();
            assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS));
        }
    }

    @Test
    void failedDagRequestDoesNotPoisonTheNextRequest() {
        var properties = new AiRuntimeProperties();
        properties.setRetrievalDagEnabled(true);
        var executor = new RetrievalDagExecutor(properties, mock(AiKnowledgeMetrics.class));
        try {
            assertThrows(IllegalStateException.class, () -> executor.run(
                    () -> { throw new IllegalStateException("synthetic vector failure"); },
                    () -> "independent synthetic keyword result"));

            var recovered = executor.run(() -> "synthetic vector recovery", () -> "synthetic keyword recovery");

            assertEquals("synthetic vector recovery", recovered.vector());
            assertEquals("synthetic keyword recovery", recovered.keyword());
        } finally {
            executor.close();
        }
    }

    @Test
    void failedSingleflightReadIsEvictedBeforeRetry() {
        var properties = new AiRuntimeProperties();
        properties.getPublicReads().setSingleflightEnabled(true);
        var singleflight = new PublicReadSingleflight(properties, mock(AiKnowledgeMetrics.class));
        var key = new PublicReadSingleflight.Key("categories", "synthetic-failure-recovery",
                "global-public", "public-ranking-inflight-v1");
        var calls = new AtomicInteger();
        try {
            assertThrows(IllegalStateException.class, () -> singleflight.read(key, () -> {
                calls.incrementAndGet();
                throw new IllegalStateException("synthetic upstream failure");
            }));

            String result = singleflight.read(key, () -> {
                calls.incrementAndGet();
                return "synthetic current category snapshot";
            });

            assertEquals("synthetic current category snapshot", result);
            assertEquals(2, calls.get());
            assertEquals(1L, singleflight.snapshot().get("failedReads"));
            assertEquals(1L, singleflight.snapshot().get("completedReads"));
            assertEquals(0, singleflight.snapshot().get("inflightKeys"));
        } finally {
            singleflight.close();
        }
    }

    private static String branch(CountDownLatch arrived, String value) {
        arrived.countDown();
        try {
            assertTrue(arrived.await(Duration.ofSeconds(2).toMillis(), TimeUnit.MILLISECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("branch interrupted");
        }
        return value;
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(2, TimeUnit.SECONDS)) throw new IllegalStateException("bounded wait expired");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("subscriber interrupted");
        }
    }
}
