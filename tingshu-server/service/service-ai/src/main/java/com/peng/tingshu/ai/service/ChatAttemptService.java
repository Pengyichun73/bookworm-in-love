package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSON;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.trace.TraceContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.UUID;

@Service
public class ChatAttemptService {
    private final JdbcTemplate jdbc;
    private final ChatSessionService sessions;
    private final ObjectMapper json;

    public ChatAttemptService(JdbcTemplate jdbc, ChatSessionService sessions, ObjectMapper json) {
        this.jdbc = jdbc;
        this.sessions = sessions;
        this.json = json;
    }

    public record Accepted(String questionId, ChatSessionService.SessionState history) {}

    public static final class RevisionChanged extends GuiguException {
        private final long revision;
        RevisionChanged(long revision) {
            super(409, "字幕已更新，请确认使用版本 " + revision);
            this.revision = revision;
        }
        public long revision() { return revision; }
    }

    @Transactional
    public void feedback(Long userId, String sessionId, String traceId, Boolean helpful, String reason) {
        if (userId == null) throw new GuiguException(401, "游客评价仅保存在本地");
        if (traceId == null || !traceId.matches("[a-fA-F0-9]{32}") || reason != null && reason.length() > 500)
            throw new GuiguException(400, "反馈格式无效");
        var answers = jdbc.queryForList("""
                SELECT v.answer_key,u.content AS question,a.content AS answer FROM ai_chat_attempt v
                JOIN ai_chat_session s ON s.user_id=v.user_id AND s.session_id=v.session_id
                JOIN ai_chat_message u ON u.user_id=v.user_id AND u.session_id=v.session_id AND u.trace_id=v.trace_id AND u.role='user'
                JOIN ai_chat_message a ON a.user_id=v.user_id AND a.session_id=v.session_id AND a.trace_id=v.trace_id AND a.role='assistant'
                WHERE v.user_id=? AND v.trace_id=? AND (? IS NULL OR v.session_id=?) AND v.status='completed'
                  AND v.question_time>=? AND s.is_deleted=0 AND s.update_time>=? FOR UPDATE
                """, userId, traceId, sessionId, sessionId, sessions.cutoff(), sessions.cutoff());
        if (answers.isEmpty()) throw new GuiguException(404, "没有可评价的已完成回答");
        var answer = answers.getFirst();
        if (answers.stream().anyMatch(row -> !row.get("answer_key").equals(answer.get("answer_key"))))
            throw new GuiguException(409, "请指定要评价的会话");
        if (helpful == null) {
            jdbc.update("UPDATE ai_feedback SET helpful=NULL,reason=NULL WHERE user_id=? AND answer_key=?",
                    userId, answer.get("answer_key"));
            return;
        }
        jdbc.update("""
                INSERT INTO ai_feedback(user_id,trace_id,answer_key,question,answer_digest,helpful,reason)
                VALUES (?,?,?,LEFT(?,500),LEFT(?,500),?,LEFT(?,500))
                ON DUPLICATE KEY UPDATE helpful=VALUES(helpful),reason=VALUES(reason)
                """, userId, traceId, answer.get("answer_key"), answer.get("question"), answer.get("answer"),
                helpful, reason == null ? null : ChatSessionService.safeText(reason));
    }

    @Transactional
    public String continueFrom(Long userId, String sessionId, String traceId) {
        if (userId == null) throw new GuiguException(401, "请先登录");
        sessions.ensureSessionId(sessionId);
        sessions.lockSession(userId, sessionId);
        sessions.requireIdle(userId, sessionId);
        var cutoff = sessions.cutoff();
        var targets = jdbc.queryForList("""
                SELECT turn_no,question_id FROM ai_chat_attempt WHERE user_id=? AND session_id=? AND trace_id=?
                  AND status='completed' AND question_time>=?
                """, userId, sessionId, traceId, cutoff);
        if (targets.isEmpty()) throw new GuiguException(404, "没有可继续的已完成回答");
        var target = targets.getFirst();
        Object turn = target.get("turn_no");
        if (jdbc.queryForList("SELECT 1 FROM ai_chat_attempt WHERE user_id=? AND session_id=? AND turn_no>? LIMIT 1",
                userId, sessionId, turn).isEmpty()) {
            sessions.clearAdoption(userId, sessionId, target.get("question_id"));
            jdbc.update("UPDATE ai_chat_attempt SET adopted=1 WHERE user_id=? AND session_id=? AND trace_id=?",
                    userId, sessionId, traceId);
            jdbc.update("UPDATE ai_chat_session SET update_time=CURRENT_TIMESTAMP(3) WHERE user_id=? AND session_id=?",
                    userId, sessionId);
            sessions.invalidate(userId, sessionId);
            return sessionId;
        }
        String branch = sessions.ensureSessionId(null);
        jdbc.update("""
                INSERT INTO ai_chat_session(user_id,session_id,title,parent_session_id,parent_trace_id)
                SELECT user_id,?,title,session_id,? FROM ai_chat_session WHERE user_id=? AND session_id=?
                """, branch, traceId, userId, sessionId);
        // 保留版本标识和原始时间，分支独立保存正文，不复用原请求编号。
        int count = jdbc.update("""
                INSERT INTO ai_chat_attempt(user_id,session_id,trace_id,question_id,turn_no,answer_key,adopted,
                       snapshot_json,status,question_time,accepted_at)
                SELECT user_id,?,trace_id,question_id,turn_no,answer_key,1,snapshot_json,status,question_time,accepted_at
                FROM ai_chat_attempt WHERE user_id=? AND session_id=? AND question_time>=? AND status='completed'
                  AND ((turn_no<? AND adopted=1) OR trace_id=?)
                """, branch, userId, sessionId, cutoff, turn, traceId);
        int copied = jdbc.update("""
                INSERT INTO ai_chat_message(user_id,session_id,trace_id,role,content,status,query_status,retrieval_mode,payload_json,create_time)
                SELECT m.user_id,?,m.trace_id,m.role,m.content,m.status,m.query_status,m.retrieval_mode,m.payload_json,m.create_time
                FROM ai_chat_message m JOIN ai_chat_attempt v ON v.user_id=m.user_id AND v.session_id=? AND v.trace_id=m.trace_id
                WHERE m.user_id=? AND m.session_id=? ORDER BY v.turn_no,m.id
                """, branch, branch, userId, sessionId);
        if (count == 0 || copied != count * 2) throw new GuiguException(409, "原会话内容不完整，请刷新历史");
        jdbc.update("UPDATE ai_chat_session SET message_count=? WHERE user_id=? AND session_id=?", copied, userId, branch);
        return branch;
    }

    public ChatRequest prepare(Long userId, ChatRequest input, String traceId) {
        if (input.getRequestId() == null) input.setRequestId(traceId);
        checkRequestId(input.getRequestId());
        if (input.getRetryTraceId() == null) return input;
        if (!input.getRetryTraceId().matches("[a-f0-9]{32}") || input.getRetryTraceId().equals(traceId))
            throw new GuiguException(400, "请使用原回答的追溯号和新的请求标识");
        if (userId == null) {
            if (input.getQuestion() == null || input.getQuestion().isBlank())
                throw new GuiguException(400, "游客没有服务端快照，请从本地恢复提问条件");
            return input;
        }
        var snapshots = jdbc.queryForList("""
                SELECT a.snapshot_json FROM ai_chat_attempt a JOIN ai_chat_session s
                  ON s.user_id=a.user_id AND s.session_id=a.session_id
                WHERE a.user_id=? AND a.session_id=? AND a.trace_id=? AND a.question_time>=?
                  AND s.is_deleted=0 AND s.update_time>=?
                """, userId, input.getSessionId(), input.getRetryTraceId(), sessions.cutoff(), sessions.cutoff());
        if (snapshots.isEmpty()) throw new GuiguException(404, "原回答不存在或已过期");
        Object snapshot = snapshots.getFirst().get("snapshot_json");
        if (snapshot == null) throw new GuiguException(409, "缺少原始提问条件，请编辑后重新提问");
        ChatRequest restored = json.convertValue(JSON.parseObject(snapshot.toString()), ChatRequest.class);
        restored.setSessionId(input.getSessionId());
        restored.setRequestId(input.getRequestId());
        restored.setRetryTraceId(input.getRetryTraceId());
        restored.setConfirmedRevisionId(input.getConfirmedRevisionId());
        return restored;
    }

    public static void checkRequestId(String id) {
        if (id == null || !id.matches("[a-zA-Z0-9_-]{1,100}")) throw new GuiguException(400, "请求标识无效");
    }

    public Accepted startGuest(ChatRequest request, String traceId) {
        var history = guestHistory(request);
        sessions.startGuest(request.getSessionId(), request.getRequestId());
        return new Accepted(traceId, history);
    }

    @Transactional
    public Accepted start(Long userId, ChatRequest request, String traceId) {
        String sessionId = request.getSessionId();
        String title = ChatSessionService.safeText(request.getQuestion());
        title = title.substring(0, title.offsetByCodePoints(0, Math.min(36, title.codePointCount(0, title.length()))));
        jdbc.update("INSERT INTO ai_chat_session(user_id,session_id,title) VALUES (?,?,?) ON DUPLICATE KEY UPDATE id=id",
                userId, sessionId, title);
        sessions.lockSession(userId, sessionId);
        sessions.requireIdle(userId, sessionId);
        String questionId;
        long turn;
        Object created;
        if (request.getRetryTraceId() != null) {
            var rows = jdbc.queryForList("""
                    SELECT question_id,turn_no,question_time FROM ai_chat_attempt
                    WHERE user_id=? AND session_id=? AND trace_id=? AND question_time>=? AND snapshot_json IS NOT NULL
                    """, userId, sessionId, request.getRetryTraceId(), sessions.cutoff());
            if (rows.isEmpty()) throw new GuiguException(410, "原问题已过期，请编辑后重新提问");
            var original = rows.getFirst();
            questionId = (String) original.get("question_id");
            turn = ((Number) original.get("turn_no")).longValue();
            created = original.get("question_time");
        } else {
            questionId = UUID.randomUUID().toString().replace("-", "");
            turn = jdbc.queryForObject("SELECT COALESCE(MAX(turn_no),0)+1 FROM ai_chat_attempt WHERE user_id=? AND session_id=?",
                    Long.class, userId, sessionId);
            created = null;
        }
        var history = sessions.loadBefore(userId, sessionId, turn);
        ChatRequest snapshot = request.getRetryTraceId() == null && QuestionScope.parts(request.getQuestion()).size() == 1
                ? QuestionScope.resolve(request, history) : QuestionScope.copy(request, request.getQuestion());
        snapshot.setPlaybackPositionMs(request.getPlaybackPositionMs());
        if (request.getRetryTraceId() == null) snapshot.setSourceVersion(null);
        try {
            jdbc.update("""
                    INSERT INTO ai_chat_attempt(user_id,session_id,trace_id,request_id,question_id,turn_no,
                        answer_key,snapshot_json,status,question_time)
                    VALUES (?,?,?,?,?,?,?,?,'generating',COALESCE(?,CURRENT_TIMESTAMP(3)))
                    """, userId, sessionId, traceId, request.getRequestId(), questionId, turn,
                    UUID.randomUUID().toString().replace("-", ""), snapshot(snapshot), created);
        } catch (DuplicateKeyException duplicate) {
            throw new GuiguException(409, "该请求已受理，请先核对结果");
        }
        jdbc.update("UPDATE ai_chat_session SET last_status='generating',update_time=CURRENT_TIMESTAMP(3) WHERE user_id=? AND session_id=?",
                userId, sessionId);
        return new Accepted(questionId, history);
    }

    static void checkRevision(ChatRequest request, long revision) {
        if (!Long.toString(revision).equals(request.getSourceVersion())
                && !Long.valueOf(revision).equals(request.getConfirmedRevisionId()))
            throw new RevisionChanged(revision);
    }

    void transcript(Long userId, ChatRequest request, String traceId, long trackId, long revision) {
        if (request.getRetryTraceId() != null && request.getSourceVersion() != null) {
            if (!Long.valueOf(trackId).equals(request.getTrackId())) throw new GuiguException(409, "原声音已变化，请重新选择");
            checkRevision(request, revision);
        }
        if (userId != null) jdbc.update("""
                UPDATE ai_chat_attempt SET snapshot_json=JSON_SET(snapshot_json,'$.trackId',?,'$.sourceVersion',?)
                WHERE user_id=? AND session_id=? AND trace_id=? AND status='generating'
                """, trackId, Long.toString(revision), userId, request.getSessionId(), traceId);
    }

    private String snapshot(ChatRequest request) {
        request.setSessionId(null);
        request.setRetryTraceId(null);
        if (request.getPagePath() != null)
            request.setPagePath(TraceContext.safePath(request.getPagePath().split("#", 2)[0]));
        var fields = json.convertValue(request, java.util.Map.class);
        fields.remove("guestContextConsent");
        return JSON.toJSONString(sessions.sanitize(fields));
    }

    private ChatSessionService.SessionState guestHistory(ChatRequest input) {
        var history = new ChatSessionService.SessionState();
        var turns = input.getGuestTurns();
        if (turns == null || turns.isEmpty()) return history;
        var ids = new HashSet<String>();
        for (var turn : turns) {
            if (turn == null || !"completed".equals(turn.status()) || turn.questionId() == null
                    || !turn.questionId().matches("[a-zA-Z0-9_-]{1,100}") || !ids.add(turn.questionId())
                    || turn.answer() == null || turn.answer().isBlank() || turn.answer().length() > 16000)
                throw new GuiguException(400, "游客上下文含有重复或无效回答");
            String question = AiRequestContext.normalizeQuestion(turn.question());
            if (question.isBlank() || question.length() > 500) throw new GuiguException(400, "游客历史问题无效");
            history.getTurns().add(new ChatSessionService.Turn(ChatSessionService.safeText(question),
                    ChatSessionService.safeText(turn.answer())));
        }
        return history;
    }
}
