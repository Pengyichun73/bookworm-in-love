package com.peng.tingshu.ai.service;

import com.peng.tingshu.common.execption.GuiguException;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class AiStreamRegistry {
    private final ConcurrentHashMap<String, ActiveStream> streams = new ConcurrentHashMap<>();

    public void register(String traceId, ActiveStream stream) {
        if (streams.putIfAbsent(traceId, stream) != null) throw new GuiguException(409, "该追溯号已有活跃请求，请使用新的追溯号");
    }

    public void unregister(String traceId, ActiveStream stream) { streams.remove(traceId, stream); }

    public void closeAll() {
        streams.values().forEach(stream -> {
            stream.execution.cancel();
            Future<?> task = stream.future.get();
            if (task != null && !stream.execution.isCompleted()) task.cancel(true);
        });
    }

    public String cancel(String traceId, String sessionId, Long userId) {
        if (traceId == null || !traceId.matches("[a-fA-F0-9]{32}") || sessionId == null || !sessionId.matches("[a-zA-Z0-9_-]{1,100}")) throw new GuiguException(400, "追溯号或会话标识无效");
        ActiveStream stream = streams.get(traceId.toLowerCase(java.util.Locale.ROOT));
        if (stream == null) return "not_found_or_finished";
        if (!stream.sessionId.equals(sessionId) || !Objects.equals(stream.userId, userId)) throw new GuiguException(403, "无权停止该回答");
        synchronized (stream.execution) {
            if (stream.cleaned.get() || stream.execution.isCompleted()) return "not_found_or_finished";
            stream.userCancelled.set(true);
            stream.execution.markUserCancelled();
        }
        Future<?> task = stream.future.get();
        if (task != null) task.cancel(true);
        return "cancelled";
    }

    public static final class ActiveStream {
        public final Long userId;
        public final String sessionId;
        public final String ip;
        public final AiExecution execution;
        public final AtomicReference<Future<?>> future = new AtomicReference<>();
        public final AtomicBoolean userCancelled = new AtomicBoolean();
        public final AtomicBoolean started = new AtomicBoolean();
        public final AtomicBoolean cleaned = new AtomicBoolean();
        private final StringBuilder partial = new StringBuilder();

        public ActiveStream(Long userId, String sessionId, String ip, AiExecution execution) {
            this.userId = userId; this.sessionId = sessionId; this.ip = ip; this.execution = execution;
        }

        public synchronized void append(String text) { if (partial.length() < 16000) partial.append(text, 0, Math.min(text.length(), 16000 - partial.length())); }
        public synchronized String partialAnswer() { return partial.toString(); }
    }
}
