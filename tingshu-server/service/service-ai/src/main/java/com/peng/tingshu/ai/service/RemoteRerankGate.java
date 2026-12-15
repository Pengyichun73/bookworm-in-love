package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.AiRuntimeProperties;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
public final class RemoteRerankGate {
    public enum Outcome { VALID, INVALID, RATE_LIMITED, SERVER_ERROR, TIMEOUT, TRANSPORT, REQUEST_DEADLINE, CANCELLED, REJECTED }
    private final AiRuntimeProperties.RemoteRerank config;
    private final AiKnowledgeMetrics metrics;
    private int limit;
    private int onlineActive;
    private int successfulSamples;
    private double latencyMs;
    private long windowStart = System.nanoTime();
    private long lastAdjustment = System.nanoTime();

    public RemoteRerankGate(AiRuntimeProperties properties, AiKnowledgeMetrics metrics) {
        config = properties.getRemoteRerank();
        this.metrics = metrics;
        limit = config.getMaxConcurrency();
    }

    public synchronized Sample acquire() {
        QueryOutcome.checkCancellation();
        boolean online = AiExecution.current() != null;
        if (online && config.isAdaptiveEnabled() && onlineActive >= limit) {
            metrics.add("remote_rerank.online.adaptive_rejected", 1);
            return null;
        }
        if (online) onlineActive++;
        return new Sample(online);
    }

    public synchronized Map<String, Object> snapshot() {
        return Map.of("enabled", config.isAdaptiveEnabled(), "limit", limit, "onlineActive", onlineActive,
                "validSamples", successfulSamples, "validLatencyEwmaMs", latencyMs,
                "minConcurrency", config.getMinConcurrency(), "maxConcurrency", config.getMaxConcurrency());
    }

    private synchronized void finish(Sample sample) {
        if (sample.online) onlineActive--;
        long now = System.nanoTime();
        double elapsed = (now - sample.started) / 1_000_000.0;
        String scope = sample.online ? "online" : "background";
        metrics.add("remote_rerank." + scope + "." + sample.outcome.name().toLowerCase(java.util.Locale.ROOT), 1);
        metrics.add("remote_rerank." + scope + ".elapsed_ms", elapsed);
        metrics.add("remote_rerank." + scope + ".queue_wait_ms", 0);
        if (!sample.online) return;
        if (now - windowStart > TimeUnit.SECONDS.toNanos(config.getSampleWindowSeconds())) {
            successfulSamples = 0;
            latencyMs = 0;
            windowStart = now;
        }
        if (sample.outcome == Outcome.VALID) {
            successfulSamples++;
            latencyMs = latencyMs == 0 ? elapsed : latencyMs * 0.8 + elapsed * 0.2;
        } else {
            successfulSamples = 0;
        }
        if (!config.isAdaptiveEnabled() || now - lastAdjustment < TimeUnit.MILLISECONDS.toNanos(config.getCooldownMs())) return;
        boolean pressure = sample.outcome == Outcome.RATE_LIMITED || sample.outcome == Outcome.SERVER_ERROR
                || sample.outcome == Outcome.TIMEOUT || sample.outcome == Outcome.TRANSPORT;
        int next = limit;
        if (pressure) next = Math.max(config.getMinConcurrency(), limit / 2);
        else if (successfulSamples >= config.getMinSamples()) {
            if (latencyMs > config.getTargetLatencyMs() * 1.5) next = Math.max(config.getMinConcurrency(), limit - 1);
            else if (latencyMs <= config.getTargetLatencyMs()) next = Math.min(config.getMaxConcurrency(), limit + 1);
        }
        if (next != limit) {
            limit = next;
            lastAdjustment = now;
            successfulSamples = 0;
            latencyMs = 0;
            windowStart = now;
            metrics.add("remote_rerank.limit_adjustments", 1);
        }
    }

    public final class Sample implements AutoCloseable {
        private final boolean online;
        private final long started = System.nanoTime();
        private Outcome outcome = Outcome.INVALID;
        private boolean closed;

        private Sample(boolean online) { this.online = online; }
        public void outcome(Outcome value) { outcome = value; }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            if (AiExecution.current() != null && AiExecution.current().isTimedOut()) {
                outcome = Outcome.REQUEST_DEADLINE;
            } else if (Thread.currentThread().isInterrupted() || AiExecution.current() != null && AiExecution.current().isCancelled()) {
                outcome = Outcome.CANCELLED;
            }
            finish(this);
        }
    }
}
