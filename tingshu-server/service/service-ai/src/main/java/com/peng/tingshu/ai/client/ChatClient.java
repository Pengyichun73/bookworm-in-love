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
        return chat(systemPrompt, userPrompt, null, "chat");
    }

    public String plan(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, 320, "plan");
    }

    public String verifyClaims(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, 1024, "verify_claims");
    }

    private String chat(String systemPrompt, String userPrompt, Integer planningTokens, String purpose) {
        if (!slots.tryAcquire()) {
            log.warn("模型调用不可用 purpose={} reason=concurrency_limit", purpose);
            return null;
        }
        try {
            return complete(systemPrompt, userPrompt, planningTokens, purpose);
        } finally {
            slots.release();
        }
    }

    private String complete(String systemPrompt, String userPrompt, Integer planningTokens, String purpose) {
        if (!isConfigured()) {
            log.warn("模型调用不可用 purpose={} reason=not_configured", purpose);
            return null;
        }
        AiProperties.Chat config = properties.getChat();
        try {
            int seconds = planningTokens == null ? (config.getTimeoutSeconds() == null ? 30 : config.getTimeoutSeconds())
                    : Math.min(60, Math.max(8, config.getStreamTimeoutSeconds() == null
                    ? 60 : config.getStreamTimeoutSeconds()));
            int maxTokens = planningTokens == null ? config.getMaxTokens() : planningTokens;
            double temperature = planningTokens == null ? 0.2 : 0;
            StringBuilder answer = new StringBuilder();
            return streamCompletion(systemPrompt, userPrompt, maxTokens, temperature, seconds, purpose, answer::append);
        } catch (java.util.concurrent.CancellationException cancelled) {
            throw cancelled;
        } catch (ChatGenerationException failure) {
            AiExecution execution = AiExecution.current();
            if (execution != null) execution.check();
            log.warn("模型调用不可用 purpose={} reason={}", purpose, failure.reason().name().toLowerCase(java.util.Locale.ROOT));
            return null;
        }
    }

    private void logGatewayFailure(int statusCode, java.net.http.HttpHeaders headers, String responseBody,
                                   String purpose, long started, int requestBytes, int maxTokens) {
        String errorType = "missing";
        String errorCode = "missing";
        String errorParam = "missing";
        String gatewayCode = "missing";
        String diagnostic = "unparsed";
        if (responseBody != null && responseBody.length() <= 65536) {
            try {
                var root = new com.fasterxml.jackson.databind.ObjectMapper().reader()
                        .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                        .readTree(responseBody);
                if (root != null && root.isObject()) {
                    var error = root.path("error");
                    errorType = safeErrorField(error.path("type"));
                    errorCode = safeErrorField(error.path("code"));
                    errorParam = safeErrorField(error.path("param"));
                    gatewayCode = safeErrorField(root.path("code"));
                    diagnostic = "parsed";
                }
            } catch (java.io.IOException | RuntimeException ignored) {
                diagnostic = "invalid_json";
            }
        }
        String contentType = headers.firstValue("content-type").orElse("").split(";", 2)[0].strip();
        contentType = safeDiagnostic(contentType, "[A-Za-z0-9!#$&^_.+-]{1,48}/[A-Za-z0-9!#$&^_.+-]{1,48}");
        String requestId = safeDiagnostic(headers.firstValue("x-request-id").orElse(""), "[A-Za-z0-9_-]{1,64}");
        log.warn("模型网关拒绝请求 purpose={} status={} elapsedMs={} requestBytes={} maxTokens={} stream=true contentType={} requestId={} diagnostic={} errorType={} errorCode={} errorParam={} gatewayCode={}",
                purpose, statusCode, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), requestBytes,
                maxTokens, contentType, requestId, diagnostic, errorType, errorCode, errorParam, gatewayCode);
    }

    private static String safeErrorField(com.fasterxml.jackson.databind.JsonNode field) {
        if (field.isMissingNode() || field.isNull()) return "missing";
        if (!field.isTextual() && !field.isIntegralNumber()) return "redacted";
        return switch (field.asText()) {
            case "stream_required", "invalid_request_error", "invalid_request", "rate_limit_exceeded",
                    "model_not_found", "context_length_exceeded", "unsupported_value",
                    "unsupported_parameter", "insufficient_quota", "server_error", "provider_error",
                    "messages", "stream", "max_tokens", "temperature" -> field.asText();
            default -> "redacted";
        };
    }

    private static String safeDiagnostic(String value, String pattern) {
        if (value == null || value.isEmpty()) return "missing";
        return value.matches(pattern) ? value : "redacted";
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
        int seconds = Math.min(90, Math.max(5, config.getStreamTimeoutSeconds()));
        return streamCompletion(systemPrompt, userPrompt,
                Math.min(4096, Math.max(256, config.getStreamMaxTokens())), 0.2,
                seconds, "chat", delta);
    }

    private String streamCompletion(String systemPrompt, String userPrompt, int maxTokens, double temperature,
                                    int seconds, String purpose, Consumer<String> delta) {
        if (!isConfigured()) throw new ChatGenerationException(ChatGenerationException.Reason.PROVIDER_REJECTED, null);
        AiProperties.Chat config = properties.getChat();
        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("messages", List.of(message("system", systemPrompt), message("user", userPrompt)));
        body.put("max_tokens", maxTokens);
        body.put("temperature", temperature);
        body.put("stream", true);
        body.put("stream_options", java.util.Map.of("include_usage", true));
        String bodyJson = body.toJSONString();
        int requestBytes = bodyJson.getBytes(StandardCharsets.UTF_8).length;
        long started = System.nanoTime();
        AiExecution execution = AiExecution.current();
        if (execution != null && "chat".equals(purpose)) execution.status("answering");
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(config.getBaseUrl() + "/chat/completions"))
                .timeout(Duration.ofSeconds(seconds)).header("Content-Type", "application/json").header("Accept", "text/event-stream")
                .header(com.peng.tingshu.common.trace.TraceContext.HEADER, com.peng.tingshu.common.trace.TraceContext.ensureId())
                .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8));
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
                    if (response.statusCode() / 100 != 2) {
                        byte[] diagnosticBytes = stream.readNBytes(65537);
                        String diagnosticBody = diagnosticBytes.length <= 65536
                                ? new String(diagnosticBytes, StandardCharsets.UTF_8) : null;
                        logGatewayFailure(response.statusCode(), response.headers(), diagnosticBody,
                                purpose, started, requestBytes, maxTokens);
                        throw new ChatGenerationException(ChatGenerationException.Reason.PROVIDER_REJECTED, null);
                    }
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
            log.warn("模型流调用失败 purpose={} stage={} reason={} failureType={} finishReason={} contentChars={}", purpose, stage, reason, cause.getClass().getSimpleName(), finishReason, contentChars);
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
