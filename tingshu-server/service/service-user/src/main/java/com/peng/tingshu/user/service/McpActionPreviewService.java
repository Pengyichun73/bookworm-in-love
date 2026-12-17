package com.peng.tingshu.user.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class McpActionPreviewService {
    private static final String KEY = "mcp:action:preview:";
    private static final Duration TTL = Duration.ofMinutes(10);
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public McpActionPreviewService(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public Map<String, Object> create(long userId, Map<String, Object> plan) {
        String id = UUID.randomUUID().toString();
        Map<String, Object> stored = new LinkedHashMap<>(plan);
        stored.put("userId", userId);
        stored.put("approved", false);
        stored.put("previewId", id);
        write(id, stored, TTL);
        return visible(stored);
    }

    public Map<String, Object> view(long userId, String previewId) {
        return visible(require(userId, previewId));
    }

    public Map<String, Object> approve(long userId, String previewId) {
        Map<String, Object> stored = require(userId, previewId);
        stored.put("approved", true);
        Long seconds = redis.getExpire(KEY + previewId);
        write(previewId, stored, seconds == null || seconds < 1 ? Duration.ofSeconds(30) : Duration.ofSeconds(seconds));
        return visible(stored);
    }

    public Map<String, Object> consume(long userId, String previewId) {
        Map<String, Object> stored = require(userId, previewId);
        if (!Boolean.TRUE.equals(stored.get("approved"))) throw new GuiguException(409, "需要本人在确认页同意后才能执行");
        redis.delete(KEY + previewId);
        return stored;
    }

    private Map<String, Object> require(long userId, String previewId) {
        if (previewId == null || !previewId.matches("[0-9a-fA-F-]{36}")) throw new GuiguException(400, "确认编号无效");
        String raw = redis.opsForValue().get(KEY + previewId);
        if (raw == null) throw new GuiguException(404, "确认已过期或不存在");
        try {
            Map<String, Object> stored = json.readValue(raw, new TypeReference<>() {});
            if (!(stored.get("userId") instanceof Number number) || number.longValue() != userId) throw new GuiguException(404, "确认已过期或不存在");
            return stored;
        } catch (GuiguException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new GuiguException(404, "确认已过期或不存在");
        }
    }

    private void write(String id, Map<String, Object> stored, Duration ttl) {
        try { redis.opsForValue().set(KEY + id, json.writeValueAsString(stored), ttl); }
        catch (Exception failure) { throw new GuiguException(503, "确认信息暂不可用"); }
    }

    private Map<String, Object> visible(Map<String, Object> stored) {
        Map<String, Object> visible = new LinkedHashMap<>(stored);
        visible.remove("userId");
        visible.keySet().removeIf(key -> key.startsWith("_"));
        visible.put("confirmPath", "/mcp/confirm?preview=" + stored.get("previewId"));
        visible.put("status", Boolean.TRUE.equals(stored.get("approved")) ? "approved" : "confirmation_required");
        return visible;
    }
}
