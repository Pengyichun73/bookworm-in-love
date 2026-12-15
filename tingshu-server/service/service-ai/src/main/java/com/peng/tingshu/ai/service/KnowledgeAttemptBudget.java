package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.DependencyFailure;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;

public final class KnowledgeAttemptBudget implements AutoCloseable {
    private static final ThreadLocal<Long> DEADLINE = new ThreadLocal<>();
    private final Long previous;

    private KnowledgeAttemptBudget(KnowledgeSyncProperties config) {
        previous = DEADLINE.get();
        if (config.getRetry().isEnabled()) {
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(config.getRetry().getMaxAttemptSeconds());
            DEADLINE.set(previous == null ? deadline : Math.min(previous, deadline));
        }
    }

    public static KnowledgeAttemptBudget open(KnowledgeSyncProperties config) {
        return new KnowledgeAttemptBudget(config);
    }

    public static Long remainingNanos() {
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("Knowledge task interrupted");
        Long deadline = DEADLINE.get();
        if (deadline == null) return null;
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw DependencyFailure.temporary("task_deadline");
        return remaining;
    }

    @Override
    public void close() {
        if (previous == null) DEADLINE.remove();
        else DEADLINE.set(previous);
    }
}
