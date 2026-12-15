package com.peng.tingshu.ai.client;

import com.peng.tingshu.ai.prompt.PromptTemplate;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import com.peng.tingshu.ai.service.AiExecution;

/**
 * Magpie 本地网关（OpenAI 兼容 chat/completions）。
 */
@Slf4j
@Component
public class ChatClient {

    private final AiProperties properties;
    private final HttpClient httpClient;
    private final java.util.concurrent.Semaphore slots = new java.util.concurrent.Semaphore(4);
    private final java.util.concurrent.ScheduledThreadPoolExecutor deadlines = new java.util.concurrent.ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "ai-stream-deadline");
        thread.setDaemon(true);
        return thread;
    });
    private final com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics;

    public ChatClient(AiProperties properties, com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics) {
        this.properties = properties;
        this.metrics = metrics;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        deadlines.setRemoveOnCancelPolicy(true);
    }

    public boolean isConfigured() {
        AiExecution execution = AiExecution.current();
        return properties.isChatConfigured() && (execution == null || execution.providersAllowed());
    }

    public String chat(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, null);
    }

    public String plan(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, 320);
    }

    public String verifyClaims(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, 1024);
    }

    private String chat(String systemPrompt, String userPrompt, Integer planningTokens) {
        if (!slots.tryAcquire()) {
            if (planningTokens != null) log.warn("字幕核验模型调用不可用 reason=concurrency_limit");
            return null;
        }
        try {
            return complete(systemPrompt, userPrompt, planningTokens);
        } finally {
            slots.release();
        }
    }

    private String complete(String systemPrompt, String userPrompt, Integer planningTokens) {
        if (!isConfigured()) {
            if (planningTokens != null) log.warn("字幕核验模型调用不可用 reason=not_configured");
            return null;
        }
        AiProperties.Chat config = properties.getChat();

        JSONArray messages = new JSONArray();
        messages.add(message("system", systemPrompt));
        messages.add(message("user", userPrompt));

        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("messages", messages);
        body.put("max_tokens", planningTokens == null ? config.getMaxTokens() : planningTokens);
        body.put("temperature", planningTokens == null ? 0.2 : 0);
        body.put("stream", false);

        metrics.attempted("chat");
        boolean usageRecorded = false;
        AiExecution execution = AiExecution.current();
        java.util.concurrent.CompletableFuture<HttpResponse<String>> future = null;
        Runnable cancellation = null;
        try {
            int seconds = planningTokens == null ? (config.getTimeoutSeconds() == null ? 30 : config.getTimeoutSeconds())
                    : planningTokens > 320 ? 60 : 8;
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(config.getBaseUrl() + "/chat/completions"))
                    .timeout(Duration.ofSeconds(seconds))
                    .header("Content-Type", "application/json")
                    .header(com.peng.tingshu.common.trace.TraceContext.HEADER, com.peng.tingshu.common.trace.TraceContext.ensureId())
                    .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8));
            if (config.getApiKey() != null && !config.getApiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + config.getApiKey());
            }
            future = httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            var pending = future;
            cancellation = () -> pending.cancel(true);
            if (execution != null) execution.onCancel(cancellation);
            HttpResponse<String> response = future.get(seconds, TimeUnit.SECONDS);
            if (execution != null) execution.check();
            if (response.statusCode() / 100 != 2) {
                log.warn("模型网关返回异常, status={}", response.statusCode());
                return null;
            }
            JSONObject json = JSON.parseObject(response.body());
            JSONObject usage = json == null ? null : json.getJSONObject("usage");
            metrics.usage("chat", usage == null ? null : usage.getLong("prompt_tokens"), usage == null ? null : usage.getLong("completion_tokens"));
            usageRecorded = true;
            JSONArray choices = json.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                if (planningTokens != null) log.warn("字幕核验模型调用不可用 reason=empty_choices");
                return null;
            }
            if (planningTokens != null && !"stop".equals(choices.getJSONObject(0).getString("finish_reason"))) {
                String finishReason = switch (choices.getJSONObject(0).getString("finish_reason") == null
                        ? "" : choices.getJSONObject(0).getString("finish_reason")) {
                    case "length" -> "length";
                    case "content_filter" -> "content_filter";
                    case "" -> "missing";
                    default -> "other";
                };
                log.warn("字幕核验模型调用不可用 reason=finish_not_stop finishCategory={}", finishReason);
                return null;
            }
            JSONObject message = choices.getJSONObject(0).getJSONObject("message");
            String content = message == null ? null : message.getString("content");
            if (planningTokens != null && content == null) log.warn("字幕核验模型调用不可用 reason=empty_content");
            return content;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            if (execution != null) execution.check();
            if (planningTokens != null) {
                String reason = e instanceof java.util.concurrent.TimeoutException || e instanceof java.net.http.HttpTimeoutException
                        ? "timeout" : e instanceof java.io.IOException ? "transport" : "response_error";
                log.warn("字幕核验模型调用不可用 reason={} failureType={}", reason, e.getClass().getSimpleName());
            }
            log.warn("模型网关调用失败", e);
            return null;
        } finally {
            if (future != null && !future.isDone()) future.cancel(true);
            if (execution != null && cancellation != null) execution.removeCancellation(cancellation);
            if (!usageRecorded) metrics.usage("chat", null, null);
        }
    }

    public List<String> classify(String prompt) {
        String result = chat(PromptTemplate.CLASSIFIER_SYSTEM.text(), prompt);
        return result == null ? List.of() : List.of(result.trim());
    }

    public String stream(String systemPrompt, String userPrompt, Consumer<String> delta) {
        if (!slots.tryAcquire()) throw new ChatGenerationException(ChatGenerationException.Reason.PROVIDER_REJECTED, null);
        try {
            return streamAnswer(systemPrompt, userPrompt, delta);
        } finally {
            slots.release();
        }
    }

    private String streamAnswer(String systemPrompt, String userPrompt, Consumer<String> delta) {
        if (!isConfigured()) throw new IllegalStateException("Chat not configured");
        AiProperties.Chat config = properties.getChat();
        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("messages", List.of(message("system", systemPrompt), message("user", userPrompt)));
        body.put("max_tokens", Math.min(4096, Math.max(256, config.getStreamMaxTokens())));
        body.put("temperature", 0.2);
        body.put("stream", true);
        body.put("stream_options", java.util.Map.of("include_usage", true));
        AiExecution execution = AiExecution.current();
        int seconds = Math.min(90, Math.max(5, config.getStreamTimeoutSeconds()));
        if (execution != null) execution.status("answering");
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(config.getBaseUrl() + "/chat/completions"))
                .timeout(Duration.ofSeconds(seconds)).header("Content-Type", "application/json").header("Accept", "text/event-stream")
                .header(com.peng.tingshu.common.trace.TraceContext.HEADER, com.peng.tingshu.common.trace.TraceContext.ensureId())
                .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8));
        if (config.getApiKey() != null && !config.getApiKey().isBlank()) builder.header("Authorization", "Bearer " + config.getApiKey());
        metrics.attempted("chat");
        Long inputTokens = null;
        Long outputTokens = null;
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        var timedOut = new java.util.concurrent.atomic.AtomicBoolean();
        String stage = "headers";
        String finishReason = "missing";
        int contentChars = 0;
        var responseFuture = httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        Runnable cancelFuture = () -> responseFuture.cancel(true);
        if (execution != null) execution.onCancel(cancelFuture);
        try {
            var response = responseFuture.get(seconds, TimeUnit.SECONDS);
            stage = "stream";
            try (var stream = response.body()) {
                Runnable close = () -> { try { stream.close(); } catch (java.io.IOException ignored) { } };
                if (execution != null) execution.onCancel(close);
                var deadline = deadlines.schedule(() -> { timedOut.set(true); close.run(); },
                        Math.max(0, deadlineNanos - System.nanoTime()), TimeUnit.NANOSECONDS);
                try {
                    if (response.statusCode() / 100 != 2) throw new ChatGenerationException(ChatGenerationException.Reason.PROVIDER_REJECTED, null);
                    if (!response.headers().firstValue("content-type").orElse("").contains("text/event-stream")) throw new ChatGenerationException(ChatGenerationException.Reason.INVALID_STREAM, null);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
                    StringBuilder data = new StringBuilder();
                    StringBuilder answer = new StringBuilder();
                    boolean finished = false;
                    boolean stopped = false;
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (execution != null) execution.check();
                        if (line.length() > 65536 || data.length() > 65536) throw new IllegalStateException("Provider event too large");
                        if (line.startsWith("data:")) { if (!data.isEmpty()) data.append('\n'); data.append(line.substring(5).stripLeading()); }
                        else if (line.isEmpty() && !data.isEmpty()) {
                            String payload = data.toString(); data.setLength(0);
                            if ("[DONE]".equals(payload)) { finished = true; break; }
                            JSONObject event = JSON.parseObject(payload);
                            if (event.getJSONObject("error") != null) throw new ChatGenerationException(ChatGenerationException.Reason.PROVIDER_REJECTED, null);
                            JSONObject usage = event.getJSONObject("usage");
                            if (usage != null) { inputTokens = usage.getLong("prompt_tokens"); outputTokens = usage.getLong("completion_tokens"); }
                            JSONArray choices = event.getJSONArray("choices");
                            if (choices == null || choices.isEmpty()) continue;
                            JSONObject choice = choices.getJSONObject(0);
                            String finish = choice.getString("finish_reason");
                            if (stopped && finish != null) throw new IllegalStateException("Duplicate provider termination");
                            if (finish != null) finishReason = "stop".equals(finish) || "length".equals(finish) ? finish : "unsupported";
                            if (finish != null && !"stop".equals(finish)) {
                                stopped = true;
                                continue;
                            }
                            JSONObject content = choice.getJSONObject("delta");
                            String text = content == null ? null : content.getString("content");
                            if (text != null && !text.isEmpty()) {
                                if (stopped || answer.length() + text.length() > 12000) throw new IllegalStateException("Invalid provider content");
                                stage = "validation";
                                delta.accept(text);
                                stage = "stream";
                                answer.append(text);
                                contentChars = answer.length();
                            }
                            if (finish != null) stopped = true;
                        }
                    }
                    if ("length".equals(finishReason)) throw new ChatGenerationException(ChatGenerationException.Reason.OUTPUT_TRUNCATED, null);
                    if (!finished || !stopped || !"stop".equals(finishReason) || answer.isEmpty()) throw new IllegalStateException("Incomplete provider stream");
                    return answer.toString();
                } finally { deadline.cancel(false); if (execution != null) execution.removeCancellation(close); }
            }
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            if (failure instanceof java.util.concurrent.CancellationException || failure instanceof InterruptedException || execution != null && execution.isCancelled()) {
                throw new java.util.concurrent.CancellationException("AI request cancelled");
            }
            Throwable cause = failure;
            while (cause instanceof java.util.concurrent.ExecutionException && cause.getCause() != null) cause = cause.getCause();
            if ("validation".equals(stage)) log.warn("模型流输出校验失败 stage={} failureType={}", stage, cause.getClass().getSimpleName());
            ChatGenerationException.Reason reason = timedOut.get() || cause instanceof java.util.concurrent.TimeoutException
                    || cause instanceof java.net.http.HttpTimeoutException ? ChatGenerationException.Reason.TIMEOUT
                    : cause instanceof java.io.IOException ? ChatGenerationException.Reason.TRANSPORT
                    : cause instanceof ChatGenerationException classified ? classified.reason() : ChatGenerationException.Reason.INVALID_STREAM;
            metrics.add("chat.stream.failure." + reason.name().toLowerCase(java.util.Locale.ROOT), 1);
            log.warn("模型流调用失败 stage={} reason={} failureType={} finishReason={} contentChars={}", stage, reason, cause.getClass().getSimpleName(), finishReason, contentChars);
            throw new ChatGenerationException(reason, failure);
        } finally {
            responseFuture.cancel(true);
            if (execution != null) execution.removeCancellation(cancelFuture);
            metrics.usage("chat", inputTokens, outputTokens);
        }
    }

    @jakarta.annotation.PreDestroy
    public void close() {
        deadlines.shutdownNow();
    }

    private JSONObject message(String role, String content) {
        JSONObject message = new JSONObject();
        message.put("role", role);
        message.put("content", content);
        return message;
    }
}
