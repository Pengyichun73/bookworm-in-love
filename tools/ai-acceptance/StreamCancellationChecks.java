import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.service.AiExecution;
import com.peng.tingshu.ai.service.AiKnowledgeMetrics;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class StreamCancellationChecks {
    public static void main(String[] args) throws Exception {
        CountDownLatch received = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        HttpServer provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var serverWorkers = Executors.newCachedThreadPool(task -> { Thread thread = new Thread(task, "mock-stream-provider"); thread.setDaemon(true); return thread; });
        var workers = Executors.newCachedThreadPool(task -> { Thread thread = new Thread(task, "cancel-check"); thread.setDaemon(true); return thread; });
        provider.setExecutor(serverWorkers);
        provider.createContext("/v1/chat/completions", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (var body = exchange.getResponseBody()) {
                body.write("data: {\"choices\":[{\"delta\":{\"content\":\"已输出片段\"}}]}\n\n".getBytes(StandardCharsets.UTF_8));
                body.flush();
                try { release.await(8, TimeUnit.SECONDS); } catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
            }
        });
        var calls = new AtomicInteger();
        var unknownUsage = new AtomicBoolean();
        var metrics = new AiKnowledgeMetrics(null, new KnowledgeSyncProperties()) {
            @Override public void attempted(String operation) { calls.incrementAndGet(); }
            @Override public void usage(String operation, Long input, Long output) { unknownUsage.set(input == null); }
        };
        provider.start();
        try {
            AiProperties properties = new AiProperties();
            properties.getChat().setBaseUrl("http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
            properties.getChat().setModel("offline-only");
            var client = new ChatClient(properties, metrics);
            var execution = new AiExecution(null, null);
            CompletableFuture<Throwable> response = CompletableFuture.supplyAsync(() -> {
                AiExecution.install(execution);
                try { client.stream("公开规则", "仅验证中断", text -> received.countDown()); return null; }
                catch (Throwable failure) { return failure; }
                finally { AiExecution.clear(); }
            }, workers);
            if (!received.await(5, TimeUnit.SECONDS)) throw new AssertionError("provider delta not received");
            var cancel = CompletableFuture.runAsync(execution::markUserCancelled, workers);
            Throwable failure = response.get(5, TimeUnit.SECONDS);
            cancel.get(5, TimeUnit.SECONDS);
            if (!(failure instanceof CancellationException)) throw new AssertionError("cancellation misclassified", failure);
            if (calls.get() != 1 || !unknownUsage.get()) throw new AssertionError("usage not retained as unknown");
            if (!execution.isCancelled() || !execution.isUserCancelled()) throw new AssertionError("missing user cancellation state");
            System.out.println("PASS local-provider-stream-started");
            System.out.println("PASS blocked-read-unblocked-by-explicit-cancel");
            System.out.println("PASS cancellation-not-incomplete-generation-error");
            System.out.println("PASS incurred-provider-call-kept-and-usage-unknown");
            System.out.println("PASSED=4");
        } finally {
            release.countDown(); provider.stop(0); workers.shutdownNow(); serverWorkers.shutdownNow(); metrics.close();
        }
    }
}
