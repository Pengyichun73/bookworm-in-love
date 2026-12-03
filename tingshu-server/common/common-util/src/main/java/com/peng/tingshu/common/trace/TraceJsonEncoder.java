package com.peng.tingshu.common.trace;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.encoder.EncoderBase;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public class TraceJsonEncoder extends EncoderBase<ILoggingEvent> {
    private static final String[] CONTEXT_KEYS = {"traceId", "userId", "requestUri", "clientIp", "durationMs", "httpStatus",
            "businessCode", "method", "event", "action", "resourceType", "resourceId", "result", "reason",
            "messageId", "queue", "roomId", "connectionId", "mapperId", "amount", "decision", "transactionPhase"};
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicBoolean failureReported = new AtomicBoolean();
    private String service = "unknown";
    private String category = "trace";

    public void setService(String service) {
        this.service = service != null && service.matches("[a-zA-Z0-9_.-]{1,128}") ? service : "unknown";
    }
    public void setCategory(String category) { this.category = "audit".equals(category) ? "audit" : "trace"; }

    @Override
    public byte[] encode(ILoggingEvent event) {
        String eventId = UUID.randomUUID().toString();
        String traceId = null;
        try {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("timestamp", Instant.ofEpochMilli(event.getTimeStamp()).toString());
            fields.put("eventId", eventId);
            fields.put("level", event.getLevel().toString());
            fields.put("service", service);
            fields.put("category", category);
            fields.put("thread", safeText(event.getThreadName(), 128));
            fields.put("logger", safeText(event.getLoggerName(), 256));
            Map<String, String> context = event.getMDCPropertyMap();
            for (String key : CONTEXT_KEYS) fields.put(key, safeContext(key, context == null ? null : context.get(key)));
            traceId = (String) fields.get("traceId");
            fields.put("message", LogRedactor.redact(event.getFormattedMessage()));
            IThrowableProxy failure = event.getThrowableProxy();
            StringBuilder stack = new StringBuilder();
            if (failure != null) appendStack(stack, failure, 0);
            fields.put("exception", failure == null ? null : stack.toString());
            return (mapper.writeValueAsString(fields) + "\n").getBytes(StandardCharsets.UTF_8);
        } catch (Exception failureToEncode) {
            if (failureReported.compareAndSet(false, true)) addError("日志编码失败，后续失败事件将输出最小安全记录");
            return ("{\"timestamp\":\"" + Instant.now() + "\",\"eventId\":\"" + eventId
                    + "\",\"level\":\"ERROR\",\"service\":\"" + service + "\",\"category\":\"" + category
                    + "\",\"traceId\":" + (traceId == null ? "null" : "\"" + traceId + "\"")
                    + ",\"event\":\"log_encoding_failed\",\"message\":\"log_encoding_failed\"}\n")
                    .getBytes(StandardCharsets.UTF_8);
        }
    }

    private String safeContext(String key, String value) {
        if (value == null) return null;
        return switch (key) {
            case "traceId" -> value.matches("[a-fA-F0-9]{32}") ? value.toLowerCase(java.util.Locale.ROOT) : null;
            case "userId" -> matching(value, "[0-9]{1,20}");
            case "durationMs" -> matching(value, "[0-9]{1,18}");
            case "httpStatus" -> matching(value, "[1-5][0-9]{2}");
            case "businessCode" -> matching(value, "-?[0-9]{1,10}");
            case "amount" -> matching(value, "[0-9]{1,14}(\\.[0-9]{1,4})?");
            case "decision" -> matching(value, "true|false");
            case "resourceId", "roomId", "connectionId", "messageId" -> matching(value, "[a-zA-Z0-9_-]{1,128}");
            case "event", "action", "resourceType", "result", "transactionPhase" -> matching(value, "[a-zA-Z0-9_.-]{1,128}");
            case "method" -> matching(value, "[A-Z]{1,16}");
            case "clientIp" -> matching(value, "[a-fA-F0-9:.%_-]{1,128}");
            case "queue", "mapperId" -> matching(value, "[a-zA-Z0-9_.$:-]{1,256}");
            case "requestUri" -> TraceContext.safePath(value);
            default -> safeText(value, 256);
        };
    }

    private String matching(String value, String pattern) {
        return value.matches(pattern) ? value : null;
    }

    private String safeText(String value, int limit) {
        String safe = LogRedactor.redact(value);
        return safe == null ? null : safe.substring(0, Math.min(safe.length(), limit)).replaceAll("[\\p{Cntrl}]", "");
    }

    private void appendStack(StringBuilder result, IThrowableProxy failure, int depth) {
        if (depth > 4 || result.length() >= 12000) return;
        result.append(failure.getClassName());
        var frames = failure.getStackTraceElementProxyArray();
        if (frames != null) for (var frame : frames) {
            if (result.length() >= 12000) break;
            result.append("\n at ").append(frame.getSTEAsString());
        }
        if (result.length() > 12000) result.setLength(12000);
        if (failure.getCause() != null && depth < 4 && result.length() < 11990) {
            result.append("\nCaused by ");
            appendStack(result, failure.getCause(), depth + 1);
        }
    }

    @Override
    public byte[] headerBytes() { return null; }
    @Override
    public byte[] footerBytes() { return null; }
}
