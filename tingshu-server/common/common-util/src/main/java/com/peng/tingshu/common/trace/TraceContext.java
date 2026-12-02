package com.peng.tingshu.common.trace;

import org.slf4j.MDC;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TraceContext {
    public static final String HEADER = "X-Trace-Id";
    public static final String ATTRIBUTE = TraceContext.class.getName();

    private TraceContext() {
    }

    public static String normalize(String traceId) {
        return traceId != null && traceId.matches("[a-fA-F0-9]{32}")
                ? traceId.toLowerCase(java.util.Locale.ROOT) : UUID.randomUUID().toString().replace("-", "");
    }

    public static String currentId() {
        return MDC.get("traceId");
    }

    public static String ensureId() {
        if (currentId() == null) MDC.put("traceId", normalize(null));
        return currentId();
    }

    public static Map<String, String> snapshot() {
        Map<String, String> context = MDC.getCopyOfContextMap();
        return context == null ? new HashMap<>() : new HashMap<>(context);
    }

    public static Scope open(Map<String, String> context) {
        Map<String, String> previous = snapshot();
        MDC.clear();
        if (context != null && !context.isEmpty()) MDC.setContextMap(context);
        return () -> {
            MDC.clear();
            if (!previous.isEmpty()) MDC.setContextMap(previous);
        };
    }

    public static Runnable wrap(Runnable task) {
        Map<String, String> context = snapshot();
        return () -> {
            try (Scope ignored = open(context)) {
                task.run();
            }
        };
    }

    public static String safePath(String path) {
        if (path == null) return "";
        String sanitized = path.split("\\?", 2)[0]
                .replaceAll("(/wxLogin/wxLogin/)[^/]+", "$1{code}")
                .replaceAll("(/api/websocket/[^/]+/)[^/]+", "$1{token}");
        sanitized = LogRedactor.redact(sanitized);
        sanitized = sanitized.replaceAll("[\\r\\n]", "");
        return sanitized.substring(0, Math.min(sanitized.length(), 512));
    }

    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
