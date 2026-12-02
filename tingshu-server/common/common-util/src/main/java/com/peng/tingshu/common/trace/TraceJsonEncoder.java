package com.peng.tingshu.common.trace;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.encoder.EncoderBase;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public class TraceJsonEncoder extends EncoderBase<ILoggingEvent> {
    private final ObjectMapper mapper = new ObjectMapper();
    private String service = "unknown";
    private String category = "trace";

    public void setService(String service) { this.service = service; }
    public void setCategory(String category) { this.category = category; }

    @Override
    public byte[] encode(ILoggingEvent event) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("timestamp", Instant.ofEpochMilli(event.getTimeStamp()).toString());
        fields.put("eventId", java.util.UUID.randomUUID().toString());
        fields.put("level", event.getLevel().toString());
        fields.put("service", service);
        fields.put("category", category);
        fields.put("thread", event.getThreadName());
        fields.put("logger", event.getLoggerName());
        fields.put("message", LogRedactor.redact(event.getFormattedMessage()));
        String[] keys = {"traceId", "userId", "requestUri", "clientIp", "durationMs", "httpStatus",
                "businessCode", "method", "event", "action", "resourceType", "resourceId", "result", "reason",
                "messageId", "queue", "roomId", "connectionId", "mapperId", "amount", "decision", "transactionPhase"};
        for (String key : keys) fields.put(key, event.getMDCPropertyMap().get(key));
        IThrowableProxy failure = event.getThrowableProxy();
        fields.put("exception", failure == null ? null : stack(failure, 0));
        try {
            return (mapper.writeValueAsString(fields) + "\n").getBytes(StandardCharsets.UTF_8);
        } catch (Exception failureToEncode) {
            return "{\"level\":\"ERROR\",\"message\":\"log_encoding_failed\"}\n".getBytes(StandardCharsets.UTF_8);
        }
    }

    private String stack(IThrowableProxy failure, int depth) {
        StringBuilder result = new StringBuilder(failure.getClassName());
        var frames = failure.getStackTraceElementProxyArray();
        if (frames != null) for (var frame : frames) {
            if (result.length() > 12000) break;
            result.append("\n at ").append(frame.getSTEAsString());
        }
        if (failure.getCause() != null && depth < 4) result.append("\nCaused by ").append(stack(failure.getCause(), depth + 1));
        return result.toString();
    }

    @Override
    public byte[] headerBytes() { return null; }
    @Override
    public byte[] footerBytes() { return null; }
}
