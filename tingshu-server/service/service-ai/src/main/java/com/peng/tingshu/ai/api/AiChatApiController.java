package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.service.AiChatService;
import com.peng.tingshu.ai.service.AiExecution;
import com.peng.tingshu.ai.service.AiKnowledgeMetrics;
import com.peng.tingshu.ai.service.AiStreamRegistry;
import com.peng.tingshu.ai.service.ChatSessionService;
import com.peng.tingshu.ai.service.ChatAttemptService;
import com.peng.tingshu.ai.vo.CancelChatRequest;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.TraceContext;
import com.peng.tingshu.common.util.AuthContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@Tag(name = "AI 客服接口")
@RestController
@RequestMapping("api/ai")
public class AiChatApiController {
    private final AiChatService aiChatService;
    private final AiKnowledgeMetrics metrics;
    private final ChatSessionService sessions;
    private final AiStreamRegistry registry;
    private final com.peng.tingshu.ai.service.AiRequestCapacity capacity;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), task -> { Thread thread = new Thread(task, "ai-stream-worker"); thread.setDaemon(true); return thread; }, new ThreadPoolExecutor.AbortPolicy());
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(task -> { Thread thread = new Thread(task, "ai-stream-heartbeat"); thread.setDaemon(true); return thread; });

    public AiChatApiController(AiChatService aiChatService, AiKnowledgeMetrics metrics, ChatSessionService sessions, AiStreamRegistry registry,
                              com.peng.tingshu.ai.service.AiRequestCapacity capacity) {
        this.aiChatService = aiChatService; this.metrics = metrics; this.sessions = sessions; this.registry = registry;
        this.capacity = capacity;
    }

    @PostMapping("/chat")
    @Operation(summary = "AI 客服问答")
    @TingshuLogin(required = false)
    public Result<ChatResponse> chat(@RequestBody ChatRequest request, HttpServletRequest servletRequest) {
        request.setSessionId(sessions.ensureSessionId(request.getSessionId()));
        long start = System.nanoTime();
        Long userId = AuthContextHolder.getUserId();
        String traceId = TraceContext.ensureId();
        metrics.beginRequest();
        AiExecution execution = new AiExecution(null, servletRequest.getHeader("token"));
        AiExecution.install(execution);
        ChatResponse response = null;
        try (var permit = capacity.acquire(execution)) {
            response = aiChatService.chat(request, userId, servletRequest.getRemoteAddr());
            return Result.ok(response);
        } catch (ChatAttemptService.RevisionChanged changed) {
            ChatResponse conflict = new ChatResponse();
            conflict.setTraceId(traceId);
            conflict.setSessionId(request.getSessionId());
            conflict.setRequestId(request.getRequestId());
            conflict.setCurrentRevisionId(changed.revision());
            return Result.build(conflict, 409, changed.getMessage());
        } catch (CancellationException failure) {
            if (execution.isTimedOut()) throw new com.peng.tingshu.common.execption.GuiguException(504, "咨询处理超时，请稍后重试。");
            throw failure;
        } finally {
            try {
                recordInterrupted(request, userId, traceId, execution, "");
                metrics.saveRequest(response, (System.nanoTime() - start) / 1_000_000, metrics.endRequest(), execution.isCancelled() ? "cancelled" : null);
            } finally { execution.cancel(); AiExecution.clear(); }
        }
    }

    @PostMapping("/chat/cancel")
    @TingshuLogin(required = false)
    public Result<Map<String, String>> cancel(@RequestBody CancelChatRequest request) {
        String status = registry.cancel(request.getTraceId(), request.getSessionId(), AuthContextHolder.getUserId());
        return Result.ok(Map.of("traceId", request.getTraceId(), "status", status));
    }

    @GetMapping("/chat/result")
    @TingshuLogin(required = false)
    public Result<Map<String, Object>> result(@RequestParam String sessionId, @RequestParam String requestId,
                                              jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
        return Result.ok(sessions.result(AuthContextHolder.getUserId(), sessionId, requestId));
    }

    @PostMapping(value = "/chat/stream", produces = "text/event-stream")
    @TingshuLogin(required = false)
    public SseEmitter stream(@RequestBody ChatRequest request, HttpServletRequest servletRequest, jakarta.servlet.http.HttpServletResponse httpResponse) {
        request.setSessionId(sessions.ensureSessionId(request.getSessionId()));
        httpResponse.setHeader("Cache-Control", "no-store, no-transform");
        httpResponse.setHeader("X-Accel-Buffering", "no");
        String traceId = TraceContext.ensureId().toLowerCase(java.util.Locale.ROOT);
        if (request.getRequestId() == null) request.setRequestId(traceId);
        ChatAttemptService.checkRequestId(request.getRequestId());
        Long userId = AuthContextHolder.getUserId();
        String ip = servletRequest.getRemoteAddr();
        var context = TraceContext.snapshot();
        SseEmitter emitter = new SseEmitter(120000L);
        Object sendLock = new Object();
        AtomicBoolean closed = new AtomicBoolean();
        AtomicReference<AiStreamRegistry.ActiveStream> holder = new AtomicReference<>();
        java.util.function.BiConsumer<String, Object> send = (event, value) -> {
            synchronized (sendLock) {
                if (closed.get()) throw new CancellationException("Client stream closed");
                try { emitter.send(SseEmitter.event().name(event).data(value)); }
                catch (Exception failure) { throw new CancellationException("Client stream closed"); }
            }
        };
        AiExecution execution = new AiExecution(text -> {
            synchronized (sendLock) { send.accept("delta", Map.of("text", text)); holder.get().append(text); }
        }, servletRequest.getHeader("token"));
        execution.onStatus(stage -> send.accept("status", Map.of("stage", stage)));
        execution.onAccepted(questionId -> send.accept("accepted", Map.of("sessionId", request.getSessionId(),
                "traceId", traceId, "requestId", request.getRequestId(), "questionId", questionId)));
        execution.onCards(items -> send.accept("cards", Map.of("items", items)));
        execution.onMediaPatch(patches -> send.accept("media_patch", Map.of("patches", patches)));
        var active = new AiStreamRegistry.ActiveStream(userId, request.getSessionId(), ip, execution);
        holder.set(active);
        registry.register(traceId, active);
        AtomicReference<ScheduledFuture<?>> pulse = new AtomicReference<>();
        Runnable disconnect = () -> {
            closed.set(true);
            if (active.cleaned.get() || execution.isCompleted()) return;
            execution.cancel();
            Future<?> task = active.future.get();
            if (task != null) task.cancel(true);
        };
        Runnable finish = () -> {
            if (!active.cleaned.compareAndSet(false, true)) return;
            try {
                recordInterrupted(request, userId, traceId, execution, active.partialAnswer());
                if (execution.isCancelled() && !closed.get()) {
                    try {
                        if (execution.isTimedOut()) send.accept("error", Map.of("traceId", traceId, "code", "AI_TIMEOUT", "message", "咨询处理超时，已停止输出，请稍后重试。"));
                        else send.accept("cancelled", Map.of("traceId", traceId, "reason", execution.isUserCancelled() ? "user_cancelled" : "client_disconnected"));
                    }
                    catch (RuntimeException ignored) { }
                }
            } finally {
                ScheduledFuture<?> timer = pulse.get();
                if (timer != null) timer.cancel(false);
                registry.unregister(traceId, active);
                emitter.complete();
            }
        };
        FutureTask<Void> task = new FutureTask<>(() -> {
            if (!active.started.compareAndSet(false, true)) return null;
            long start = System.nanoTime();
            ChatResponse answer = null;
            try (var ignored = TraceContext.open(context)) {
                AuthContextHolder.setUserId(userId);
                AiExecution.install(execution);
                metrics.beginRequest();
                try (var permit = capacity.acquire(execution)) {
                    execution.check();
                    answer = aiChatService.chat(request, userId, ip);
                    execution.check();
                    if (!execution.hasQuestion()) {
                        String code = "rate_limited".equals(answer.getQueryStatus()) ? "AI_RATE_LIMIT" : "AI_INVALID_QUESTION";
                        send.accept("error", Map.of("traceId", traceId, "code", code, "message", answer.getAnswer()));
                        return null;
                    }
                    if (!execution.emitted()) execution.emit(answer.getAnswer() == null ? "" : answer.getAnswer());
                    send.accept("result", answer);
                    send.accept("done", Map.of("traceId", traceId));
                } catch (Exception failure) {
                    if (failure instanceof CancellationException || execution.isCancelled()) execution.cancel();
                    else if (failure instanceof com.peng.tingshu.common.execption.GuiguException rejected && Integer.valueOf(429).equals(rejected.getCode())) {
                        try { send.accept("error", Map.of("traceId", traceId, "code", "AI_CAPACITY", "message", "咨询服务繁忙，请稍后再试。")); }
                        catch (RuntimeException ignoredFailure) { }
                    }
                    else if (failure instanceof ChatAttemptService.RevisionChanged changed) {
                        try { send.accept("error", Map.of("traceId", traceId, "code", "AI_REVISION_CHANGED",
                                "currentRevisionId", changed.revision(), "message", changed.getMessage())); }
                        catch (RuntimeException ignoredFailure) { }
                    } else if (failure instanceof GuiguException rejected) {
                        try { send.accept("error", Map.of("traceId", traceId, "code", "AI_REQUEST_REJECTED",
                                "status", rejected.getCode(), "message", rejected.getMessage())); }
                        catch (RuntimeException ignoredFailure) { }
                    } else {
                        try { send.accept("error", Map.of("traceId", traceId, "code", "AI_STREAM_INCOMPLETE", "message", "回答未完成，已停止输出。请保留追溯号核对，不自动重试。")); }
                        catch (RuntimeException ignoredFailure) { }
                    }
                } finally {
                    try {
                        try { finish.run(); }
                        finally { metrics.saveRequest(answer, (System.nanoTime() - start) / 1_000_000, metrics.endRequest(), execution.isCancelled() ? "cancelled" : null); }
                    } finally {
                        AiExecution.clear(); AuthContextHolder.removeUserId(); execution.cancel();
                    }
                }
            }
            return null;
        }) {
            @Override protected void done() {
                if (active.started.compareAndSet(false, true)) {
                    try (var ignored = TraceContext.open(context)) {
                        finish.run();
                        if (execution.isCancelled()) metrics.saveRequest(null, 0, Map.of("providerCalls", 0, "reportedTokens", 0, "usageComplete", true, "estimatedCost", java.math.BigDecimal.ZERO), "cancelled");
                    }
                }
            }
        };
        active.future.set(task);
        execution.onCancel(() -> workers.remove(task));
        emitter.onCompletion(disconnect);
        emitter.onTimeout(() -> { disconnect.run(); emitter.complete(); });
        emitter.onError(failure -> disconnect.run());
        try {
            send.accept("meta", Map.of("traceId", traceId, "sessionId", request.getSessionId(), "requestId", request.getRequestId()));
            pulse.set(heartbeat.scheduleAtFixedRate(() -> {
                try { synchronized (sendLock) { if (!closed.get()) emitter.send(SseEmitter.event().comment("keepalive")); } }
                catch (Exception failure) { disconnect.run(); emitter.complete(); }
            }, 10, 10, TimeUnit.SECONDS));
            if (active.cleaned.get()) { pulse.get().cancel(false); return emitter; }
            workers.execute(task);
            if (task.isCancelled()) workers.remove(task);
        } catch (RejectedExecutionException failure) {
            try { send.accept("error", Map.of("traceId", traceId, "code", "AI_CAPACITY", "message", "咨询服务繁忙，请稍后再试。")); }
            catch (RuntimeException ignored) { }
            task.cancel(false);
        } catch (RuntimeException failure) {
            disconnect.run(); task.cancel(true);
        }
        return emitter;
    }

    private void recordInterrupted(ChatRequest request, Long userId, String traceId, AiExecution execution, String partial) {
        if (!execution.hasQuestion() || execution.isCompleted()) return;
        boolean interrupted = Thread.interrupted();
        try {
            sessions.record(userId, request.getSessionId(), request.getRequestId(), execution.requestContext().question(), traceId,
                    execution.isCancelled() && !execution.isTimedOut() ? "cancelled" : "failed", null, partial);
        } catch (RuntimeException failure) { log.error("AI消息终态留存失败，traceId={}", traceId); }
        finally { if (interrupted) Thread.currentThread().interrupt(); }
    }

    @jakarta.annotation.PreDestroy
    public void close() {
        registry.closeAll();
        for (Runnable task : workers.shutdownNow()) if (task instanceof Future<?> future) future.cancel(true);
        heartbeat.shutdownNow();
    }
}
