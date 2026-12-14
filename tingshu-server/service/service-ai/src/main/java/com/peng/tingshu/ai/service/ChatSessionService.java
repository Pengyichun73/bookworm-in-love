package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.ai.vo.MediaCardVo;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.trace.LogRedactor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class ChatSessionService {
    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final int retentionDays;
    @Value("${ai.chat-limit.namespace:}")
    private String rateNamespace = "";
    @org.springframework.beans.factory.annotation.Autowired
    private AiMediaCoverService mediaCovers;

    public ChatSessionService(StringRedisTemplate redis, JdbcTemplate jdbc, PlatformTransactionManager manager, ObjectMapper json,
                              @Value("${ai.sessions.retention-days:30}") int retentionDays) {
        this.redis = redis;
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(manager);
        this.json = json;
        this.retentionDays = Math.max(1, retentionDays);
    }

    public String ensureSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return UUID.randomUUID().toString();
        if (!sessionId.matches("[a-zA-Z0-9_-]{1,100}")) throw new GuiguException(400, "会话标识无效");
        return sessionId;
    }

    private LocalDateTime cutoff() { return LocalDateTime.now().minusDays(retentionDays); }
    private String key(Long userId, String sessionId) { return "ai:session:v3:" + userId + ":" + sessionId; }

    public SessionState load(Long userId, String sessionId) {
        if (userId == null || sessionId == null) return new SessionState();
        ensureSessionId(sessionId);
        var sessions = jdbc.queryForList("SELECT id,is_deleted,message_count,update_time FROM ai_chat_session WHERE user_id=? AND session_id=?", userId, sessionId);
        if (sessions.isEmpty()) return new SessionState();
        Map<String, Object> session = sessions.get(0);
        if (((Number) session.get("is_deleted")).intValue() != 0 || ((Timestamp) session.get("update_time")).toLocalDateTime().isBefore(cutoff())) {
            throw new GuiguException(410, "会话已删除或已过期，请开始新会话");
        }
        String version = session.get("message_count") + ":" + session.get("update_time");
        try {
            String cached = redis.opsForValue().get(key(userId, sessionId));
            if (cached != null) {
                SessionState state = JSON.parseObject(cached, SessionState.class);
                if (state != null && version.equals(state.getVersion()) && state.getTurns() != null) {
                    state.setTurns(state.getTurns().stream().filter(turn -> "completed".equals(turn.getStatus()) && turn.getCreatedAt() > System.currentTimeMillis() - Duration.ofDays(retentionDays).toMillis()).toList());
                    if (state.getTurns().isEmpty()) state.setSlots(new JSONObject());
                    return state;
                }
            }
        } catch (RuntimeException failure) { log.debug("AI会话热缓存不可用，回源数据库"); }
        var rows = jdbc.queryForList("SELECT u.content AS question,a.content AS answer,a.payload_json,a.create_time FROM ai_chat_message a JOIN ai_chat_message u ON u.user_id=a.user_id AND u.session_id=a.session_id AND u.trace_id=a.trace_id AND u.role='user' AND u.status='completed' WHERE a.user_id=? AND a.session_id=? AND a.role='assistant' AND a.status='completed' AND a.create_time>=? ORDER BY a.id DESC LIMIT 6", userId, sessionId, cutoff());
        Collections.reverse(rows);
        SessionState state = new SessionState();
        state.setVersion(version);
        for (var row : rows) {
            Turn turn = new Turn((String) row.get("question"), (String) row.get("answer"));
            turn.setCreatedAt(((Timestamp) row.get("create_time")).getTime());
            state.getTurns().add(turn);
        }
        if (!rows.isEmpty()) {
            try {
                Object payload = rows.getLast().get("payload_json");
                if (payload != null) {
                    ChatResponse snapshot = json.convertValue(JSON.parseObject(payload.toString()), ChatResponse.class);
                    state.setSlots(QuestionScope.slots(snapshot, state.getTurns().getLast().getQuestion()));
                }
            } catch (RuntimeException invalidSnapshot) { log.debug("历史消息实体上下文不可用"); }
        }
        try { redis.opsForValue().set(key(userId, sessionId), JSON.toJSONString(state), Duration.ofMinutes(30)); }
        catch (RuntimeException failure) { log.debug("AI会话热缓存写入暂不可用"); }
        return state;
    }

    public void record(Long userId, String sessionId, String question, String traceId, String status, ChatResponse response, String partialAnswer) {
        if (userId == null || sessionId == null || question == null || question.isBlank()) return;
        ensureSessionId(sessionId);
        if (traceId == null || !traceId.matches("[a-fA-F0-9]{32}") || !List.of("completed", "cancelled", "failed").contains(status)) throw new GuiguException(400, "消息终态无效");
        String cleanQuestion = safeText(question);
        String answer = safeText("completed".equals(status) && response != null ? response.getAnswer() : partialAnswer == null ? "" : partialAnswer);
        String payload = response == null || !"completed".equals(status) ? null : safePayload(response);
        transactions.executeWithoutResult(transaction -> {
            String title = cleanQuestion.substring(0, cleanQuestion.offsetByCodePoints(0, Math.min(36, cleanQuestion.codePointCount(0, cleanQuestion.length()))));
            jdbc.update("INSERT INTO ai_chat_session(user_id,session_id,title) VALUES (?,?,?) ON DUPLICATE KEY UPDATE id=id", userId, sessionId, title);
            var session = jdbc.queryForMap("SELECT id,is_deleted,update_time FROM ai_chat_session WHERE user_id=? AND session_id=? FOR UPDATE", userId, sessionId);
            if (((Number) session.get("is_deleted")).intValue() != 0 || ((Timestamp) session.get("update_time")).toLocalDateTime().isBefore(cutoff())) return;
            var previous = jdbc.queryForList("SELECT role,content,status FROM ai_chat_message WHERE user_id=? AND session_id=? AND trace_id=?", userId, sessionId, traceId);
            if (!previous.isEmpty()) {
                boolean sameQuestion = previous.stream().anyMatch(message -> "user".equals(message.get("role")) && cleanQuestion.equals(message.get("content")) && status.equals(message.get("status")));
                boolean sameAnswer = previous.stream().anyMatch(message -> "assistant".equals(message.get("role")) && status.equals(message.get("status")) && (!"completed".equals(status) || answer.equals(message.get("content"))));
                if (!sameQuestion || !sameAnswer) throw new GuiguException(409, "追溯号已用于其他问答，请使用新的追溯号");
                return;
            }
            jdbc.update("INSERT INTO ai_chat_message(user_id,session_id,trace_id,role,content,status) VALUES (?,?,?,'user',?,?)", userId, sessionId, traceId, cleanQuestion, status);
            jdbc.update("INSERT INTO ai_chat_message(user_id,session_id,trace_id,role,content,status,query_status,retrieval_mode,payload_json) VALUES (?,?,?,'assistant',?,?,?,?,?)", userId, sessionId, traceId, answer, status,
                    response == null ? null : response.getQueryStatus(), "cancelled".equals(status) ? status : response == null ? null : response.getRetrievalMode(), payload);
            jdbc.update("UPDATE ai_chat_session SET message_count=message_count+2,last_status=?,update_time=CURRENT_TIMESTAMP(3) WHERE id=?", status, session.get("id"));
        });
        invalidate(userId, sessionId);
    }

    private String safePayload(ChatResponse response) {
        JSONObject result = new JSONObject();
        result.put("citations", response.getCitations()); result.put("ranking", response.getRanking());
        result.put("businessEvidence", response.getBusinessEvidence()); result.put("toolsUsed", response.getToolsUsed());
        result.put("latencyMs", response.getLatencyMs()); result.put("hydeUsed", response.isHydeUsed());
        result.put("answerMode", response.getAnswerMode()); result.put("queryStatus", response.getQueryStatus());
        result.put("retrievalMode", response.getRetrievalMode()); result.put("traceId", response.getTraceId());
        if (!response.getMediaCards().isEmpty()) {
            result.put("mediaCards", response.getMediaCards().stream().map(card -> {
                JSONObject stable = new JSONObject();
                stable.put("kind", card.kind());
                stable.put("id", card.id());
                stable.put("title", card.title());
                stable.put("creator", card.creator());
                stable.put("meta", card.meta());
                stable.put("path", card.path());
                return stable;
            }).toList());
        }
        return JSON.toJSONString(sanitize(json.convertValue(result, Map.class)));
    }

    private Object sanitize(Object value) {
        if (value == null) return null;
        if (value instanceof String text) return safeText(text);
        if (value instanceof Map<?, ?> map) {
            JSONObject clean = new JSONObject();
            map.forEach((name, item) -> {
                if (!name.toString().matches("(?i).*(token|password|secret|openid|phone|mobile|pushurl|authorization).*")) clean.put(name.toString(), sanitize(item));
            });
            return clean;
        }
        if (value instanceof Iterable<?> items) {
            com.alibaba.fastjson.JSONArray clean = new com.alibaba.fastjson.JSONArray();
            items.forEach(item -> clean.add(sanitize(item))); return clean;
        }
        return value;
    }

    public List<Map<String, Object>> list(Long userId, int limit) {
        requireUser(userId);
        return jdbc.queryForList("SELECT s.session_id AS sessionId,s.title,(SELECT COUNT(*) FROM ai_chat_message m WHERE m.user_id=s.user_id AND m.session_id=s.session_id AND m.create_time>=?) AS messageCount,s.last_status AS lastStatus,s.update_time AS updatedAt FROM ai_chat_session s WHERE s.user_id=? AND s.is_deleted=0 AND s.update_time>=? ORDER BY s.update_time DESC,s.id DESC LIMIT ?", cutoff(), userId, cutoff(), Math.max(1, Math.min(100, limit)));
    }

    public List<Map<String, Object>> messages(Long userId, String sessionId) {
        requireUser(userId); ensureSessionId(sessionId);
        var messages = transactions.execute(transaction -> {
            var sessions = jdbc.queryForList("SELECT id FROM ai_chat_session WHERE user_id=? AND session_id=? AND is_deleted=0 AND update_time>=? FOR UPDATE", userId, sessionId, cutoff());
            if (sessions.isEmpty()) throw new GuiguException(404, "会话不存在或已过期");
            var rows = jdbc.queryForList("SELECT id,trace_id AS traceId,role,content,status,query_status AS queryStatus,retrieval_mode AS retrievalMode,payload_json,create_time AS createdAt FROM ai_chat_message WHERE user_id=? AND session_id=? AND create_time>=? ORDER BY id", userId, sessionId, cutoff());
            for (var row : rows) {
                Object payload = row.remove("payload_json");
                row.put("data", payload == null ? null : JSON.parseObject(payload.toString()));
            }
            return rows;
        });
        if (mediaCovers != null) hydrateHistory(messages);
        return messages;
    }

    private void hydrateHistory(List<Map<String, Object>> messages) {
        var cardsByMessage = new java.util.IdentityHashMap<JSONObject, List<MediaCardVo>>();
        var refs = new java.util.LinkedHashSet<AnswerMediaCards.Ref>();
        for (var message : messages) {
            if (!"assistant".equals(message.get("role")) || !"completed".equals(message.get("status"))
                    || !(message.get("data") instanceof JSONObject data)) continue;
            try {
                ChatResponse snapshot = json.convertValue(data, ChatResponse.class);
                List<MediaCardVo> cards = snapshot.getMediaCards();
                if (cards == null || cards.isEmpty()) cards = AnswerMediaCards.extract(snapshot);
                else cards = cards.stream().filter(card -> card != null && card.id() != null && card.id() > 0
                        && ("track".equals(card.kind()) || "album".equals(card.kind()))
                        && AnswerMediaCards.Ref.from(card).path().equals(card.path())).limit(50).toList();
                if (!cards.isEmpty()) {
                    cardsByMessage.put(data, cards);
                    cards.forEach(card -> refs.add(AnswerMediaCards.Ref.from(card)));
                }
            } catch (IllegalArgumentException invalidSnapshot) {
                log.debug("历史消息卡片格式不可用");
            }
            data.remove("mediaCards");
        }
        var urls = mediaCovers.history(refs);
        cardsByMessage.forEach((data, cards) -> data.put("mediaCards", AnswerMediaCards.merge(cards, urls)));
    }

    public void delete(Long userId, String sessionId) {
        requireUser(userId); ensureSessionId(sessionId);
        transactions.executeWithoutResult(transaction -> {
            jdbc.update("INSERT INTO ai_chat_session(user_id,session_id,title,is_deleted) VALUES (?,?,'已删除会话',1) ON DUPLICATE KEY UPDATE id=id", userId, sessionId);
            jdbc.queryForList("SELECT id FROM ai_chat_session WHERE user_id=? AND session_id=? FOR UPDATE", userId, sessionId);
            jdbc.update("UPDATE ai_chat_session SET is_deleted=1,title='已删除会话',message_count=0 WHERE user_id=? AND session_id=?", userId, sessionId);
            jdbc.update("DELETE FROM ai_chat_message WHERE user_id=? AND session_id=?", userId, sessionId);
        });
        invalidate(userId, sessionId);
    }

    private void requireUser(Long userId) { if (userId == null) throw new GuiguException(401, "请先登录"); }
    private String safeText(String text) {
        String safe = LogRedactor.redact(text);
        if (safe == null) return "";
        return safe.replaceAll("(?i)((?:密码|验证码|密钥|手机号|手机号码|token|api[_ -]?key)(?:是|为|[：:=]|\\s)+)[^\\s，,；;。]+", "$1[REDACTED]")
                .replaceAll("(?<!\\d)1[3-9]\\d{9}(?!\\d)", "[REDACTED_PHONE]");
    }
    private void invalidate(Long userId, String sessionId) {
        try { redis.delete(List.of(key(userId, sessionId), "ai:session:v2:" + userId + ":" + sessionId, "ai:session:" + userId + ":" + sessionId)); }
        catch (RuntimeException failure) { log.debug("AI会话缓存清理暂不可用"); }
    }

    @Scheduled(fixedDelayString = "${ai.sessions.cleanup-ms:3600000}", initialDelayString = "${ai.sessions.cleanup-initial-delay-ms:0}")
    public void cleanupExpiredMessages() {
        try {
            jdbc.update("UPDATE ai_chat_session SET is_deleted=1,title='已过期会话',message_count=0 WHERE is_deleted=0 AND update_time<? LIMIT 1000", cutoff());
            jdbc.update("DELETE FROM ai_chat_message WHERE create_time<? LIMIT 1000", cutoff());
        } catch (RuntimeException failure) { log.warn("AI会话保留期清理未完成，请检查迁移与数据库连接"); }
    }

    public boolean allow(Long userId, String ip, int userPerHour, int ipPerHour) {
        String prefix = rateNamespace.isBlank() ? "ai:rate:" : "ai:rate:" + rateNamespace + ":";
        String userKey = prefix + "user:" + (userId == null ? ip : userId);
        String ipKey = prefix + "ip:" + ip;
        Long userCount = redis.opsForValue().increment(userKey);
        if (userCount != null && userCount == 1L) redis.expire(userKey, Duration.ofHours(1));
        Long ipCount = redis.opsForValue().increment(ipKey);
        if (ipCount != null && ipCount == 1L) redis.expire(ipKey, Duration.ofHours(1));
        return (userCount == null || userCount <= userPerHour) && (ipCount == null || ipCount <= ipPerHour);
    }

    @Data
    public static class SessionState {
        private List<Turn> turns = new ArrayList<>();
        private JSONObject slots = new JSONObject();
        private String version;
    }

    @Data
    public static class Turn {
        private String question;
        private String answer;
        private String status = "completed";
        private long createdAt;
        public Turn() { }
        public Turn(String question, String answer) { this.question = question; this.answer = answer; }
    }
}
