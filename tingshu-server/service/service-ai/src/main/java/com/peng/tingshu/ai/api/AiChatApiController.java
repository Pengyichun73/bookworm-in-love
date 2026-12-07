package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.service.AiChatService;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import com.peng.tingshu.ai.service.AiExecution;
import com.peng.tingshu.common.trace.TraceContext;
import java.util.Map;
import java.util.concurrent.*;

@Tag(name = "AI 客服接口")
@RestController
@RequestMapping("api/ai")
@SuppressWarnings({"unchecked", "rawtypes"})
public class AiChatApiController {

    private final AiChatService aiChatService;
    private final com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), task -> { Thread thread = new Thread(task, "ai-stream-worker"); thread.setDaemon(true); return thread; }, new ThreadPoolExecutor.AbortPolicy());
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(task -> { Thread thread = new Thread(task, "ai-stream-heartbeat"); thread.setDaemon(true); return thread; });

    public AiChatApiController(AiChatService aiChatService, com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics) {
        this.aiChatService = aiChatService;
        this.metrics = metrics;
    }

    @PostMapping("/chat")
    @Operation(summary = "AI 客服问答")
    @TingshuLogin(required = false)
    public Result<ChatResponse> chat(@RequestBody ChatRequest request, HttpServletRequest servletRequest) {
        String ip = servletRequest.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank()) {
            ip = servletRequest.getRemoteAddr();
        }
        long start = System.nanoTime();
        metrics.beginRequest();
        AiExecution execution = new AiExecution(null, servletRequest.getHeader("token"));
        AiExecution.install(execution);
        ChatResponse response = null;
        try {
            response = aiChatService.chat(request, AuthContextHolder.getUserId(), ip);
            return Result.ok(response);
        } finally {
            metrics.saveRequest(response, (System.nanoTime() - start) / 1_000_000, metrics.endRequest());
            execution.cancel(); AiExecution.clear();
        }
    }

    @PostMapping(value = "/chat/stream", produces = "text/event-stream")
    @TingshuLogin(required = false)
    public SseEmitter stream(@RequestBody ChatRequest request, HttpServletRequest servletRequest, jakarta.servlet.http.HttpServletResponse httpResponse) {
        httpResponse.setHeader("Cache-Control", "no-store, no-transform");
        httpResponse.setHeader("X-Accel-Buffering", "no");
        String traceId = TraceContext.ensureId();
        Long userId = AuthContextHolder.getUserId();
        String token = servletRequest.getHeader("token");
        String ip = servletRequest.getRemoteAddr();
        var context = TraceContext.snapshot();
        SseEmitter emitter = new SseEmitter(120000L);
        Object sendLock = new Object();
        java.util.function.BiConsumer<String, Object> send = (event, value) -> {
            synchronized (sendLock) {
                try { emitter.send(SseEmitter.event().name(event).data(value)); }
                catch (Exception failure) { throw new IllegalStateException("Client stream closed", failure); }
            }
        };
        AiExecution execution = new AiExecution(text -> send.accept("delta", Map.of("text", text)), token);
        execution.onStatus(stage -> send.accept("status", Map.of("stage", stage)));
        var future = new java.util.concurrent.atomic.AtomicReference<Future<?>>();
        Runnable cancel = () -> { execution.cancel(); Future<?> task = future.get(); if (task != null) task.cancel(true); };
        emitter.onCompletion(cancel);
        emitter.onTimeout(cancel);
        emitter.onError(failure -> cancel.run());
        send.accept("meta", Map.of("traceId", traceId));
        ScheduledFuture<?> pulse = heartbeat.scheduleAtFixedRate(() -> {
            try { synchronized (sendLock) { emitter.send(SseEmitter.event().comment("keepalive")); } }
            catch (Exception failure) { cancel.run(); emitter.complete(); }
        }, 10, 10, TimeUnit.SECONDS);
        emitter.onCompletion(() -> pulse.cancel(false));
        emitter.onTimeout(() -> { pulse.cancel(false); emitter.complete(); });
        emitter.onError(failure -> pulse.cancel(false));
        try {
            Future<?> task = workers.submit(() -> {
                long start = System.nanoTime();
                ChatResponse answer = null;
                try (var ignored = TraceContext.open(context)) {
                    AuthContextHolder.setUserId(userId);
                    AiExecution.install(execution);
                    metrics.beginRequest();
                    try {
                        execution.check();
                        send.accept("status", Map.of("stage", "retrieving"));
                        answer = aiChatService.chat(request, userId, ip);
                        execution.check();
                        if (!execution.emitted()) execution.emit(answer.getAnswer() == null ? "" : answer.getAnswer());
                        send.accept("result", answer);
                        send.accept("done", Map.of("traceId", traceId));
                        emitter.complete();
                    } catch (Exception failure) {
                        try { send.accept("error", Map.of("traceId", traceId, "code", "AI_STREAM_INCOMPLETE", "message", "回答未完成，已停止输出。请保留追溯号核对，不自动重试。")); }
                        catch (Exception ignoredFailure) { }
                        emitter.complete();
                    } finally {
                        metrics.saveRequest(answer, (System.nanoTime() - start) / 1_000_000, metrics.endRequest());
                        AiExecution.clear();
                        AuthContextHolder.removeUserId();
                        execution.cancel();
                        pulse.cancel(false);
                    }
                }
            });
            future.set(task);
            try { execution.check(); } catch (CancellationException failure) { task.cancel(true); }
        } catch (RejectedExecutionException failure) {
            pulse.cancel(false);
            send.accept("error", Map.of("traceId", traceId, "code", "AI_CAPACITY", "message", "咨询服务繁忙，请稍后再试。"));
            emitter.complete();
        }
        return emitter;
    }

    @jakarta.annotation.PreDestroy
    public void close() { workers.shutdownNow(); heartbeat.shutdownNow(); }
}
