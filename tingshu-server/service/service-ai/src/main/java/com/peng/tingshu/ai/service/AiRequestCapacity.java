package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.AiRuntimeProperties;
import com.peng.tingshu.common.execption.GuiguException;
import jakarta.annotation.PreDestroy;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

@Component
public class AiRequestCapacity {
    private final Semaphore permits;
    private final int timeoutSeconds;
    private final Set<AiExecution> active = ConcurrentHashMap.newKeySet();
    private final ScheduledThreadPoolExecutor deadlines = new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "ai-request-deadline");
        thread.setDaemon(true);
        return thread;
    });

    public AiRequestCapacity(AiRuntimeProperties properties) {
        permits = new Semaphore(properties.getMaxActiveRequests());
        timeoutSeconds = properties.getRequestTimeoutSeconds();
        deadlines.setRemoveOnCancelPolicy(true);
    }

    public Lease acquire(AiExecution execution) {
        execution.check();
        if (!permits.tryAcquire()) throw new GuiguException(429, "咨询服务繁忙，请稍后再试。");
        active.add(execution);
        try {
            var timeout = deadlines.schedule(execution::expire, timeoutSeconds, TimeUnit.SECONDS);
            return new Lease(execution, timeout);
        } catch (RuntimeException failure) {
            active.remove(execution);
            permits.release();
            throw failure;
        }
    }

    public final class Lease implements AutoCloseable {
        private final AiExecution execution;
        private final ScheduledFuture<?> timeout;
        private final AtomicBoolean closed = new AtomicBoolean();

        private Lease(AiExecution execution, ScheduledFuture<?> timeout) {
            this.execution = execution;
            this.timeout = timeout;
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) return;
            timeout.cancel(false);
            active.remove(execution);
            permits.release();
        }
    }

    @PreDestroy
    public void close() {
        deadlines.shutdownNow();
        active.forEach(AiExecution::cancel);
    }
}
