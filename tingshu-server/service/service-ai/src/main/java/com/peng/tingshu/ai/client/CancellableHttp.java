package com.peng.tingshu.ai.client;

import com.peng.tingshu.ai.service.AiExecution;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.ExecutionException;

final class CancellableHttp {
    private CancellableHttp() { }

    static <T> HttpResponse<T> send(HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        AiExecution execution = AiExecution.current();
        if (execution != null) execution.check();
        com.peng.tingshu.ai.service.KnowledgeAttemptBudget.remainingNanos();
        var future = client.sendAsync(request, handler);
        Runnable cancellation = () -> future.cancel(true);
        if (execution != null) execution.onCancel(cancellation);
        try {
            Long remaining = com.peng.tingshu.ai.service.KnowledgeAttemptBudget.remainingNanos();
            var response = remaining == null ? future.get() : future.get(remaining, java.util.concurrent.TimeUnit.NANOSECONDS);
            if (execution != null) execution.check();
            com.peng.tingshu.ai.service.KnowledgeAttemptBudget.remainingNanos();
            return response;
        } catch (java.util.concurrent.TimeoutException expired) {
            throw DependencyFailure.temporary("task_deadline");
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof IOException io) throw io;
            if (failure.getCause() instanceof RuntimeException runtime) throw runtime;
            throw new IOException("HTTP request failed", failure.getCause());
        } finally {
            if (!future.isDone()) future.cancel(true);
            if (execution != null) execution.removeCancellation(cancellation);
        }
    }
}
