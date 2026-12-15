package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.DependencyFailure;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;

public final class KnowledgeFailurePolicy {
    private KnowledgeFailurePolicy() { }

    public record Decision(boolean retryable, String code, long retryAfterSeconds) { }

    public static Decision classify(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof CancellationException || cause instanceof InterruptedException) {
                return new Decision(false, "cancelled", 0);
            }
            if (cause instanceof DependencyFailure dependency) {
                return new Decision(dependency.retryable(), dependency.code(), dependency.retryAfterSeconds());
            }
            if (cause instanceof org.springframework.dao.TransientDataAccessException
                    || cause instanceof org.springframework.dao.RecoverableDataAccessException
                    || cause instanceof org.springframework.dao.DataAccessResourceFailureException) {
                return new Decision(true, "storage_transient", 0);
            }
            if (cause instanceof java.io.IOException io) {
                var dependency = DependencyFailure.transport("dependency", io);
                return new Decision(dependency.retryable(), dependency.code(), 0);
            }
        }
        return new Decision(false, "input_or_contract_invalid", 0);
    }

    public static int delaySeconds(int attempt, Decision decision, KnowledgeSyncProperties.Retry settings) {
        long cap = Math.min(settings.getMaxDelaySeconds(), (long) settings.getBaseDelaySeconds() << Math.min(10, Math.max(0, attempt)));
        int jittered = (int) Math.floor(cap * ThreadLocalRandom.current().nextDouble(0.5, 1.0));
        return (int) Math.min(settings.getMaxDelaySeconds(), Math.max(Math.max(1, jittered), decision.retryAfterSeconds()));
    }
}
