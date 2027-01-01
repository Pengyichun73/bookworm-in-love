package com.peng.tingshu.ai.service;

import com.peng.tingshu.common.execption.GuiguException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class KnowledgeOperations {
    private final JdbcTemplate jdbc;
    public KnowledgeOperations(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private int limit(int size) { return Math.max(1, Math.min(100, size)); }
    private long offset(int page, int size) { if (page < 1 || page > 100000) throw new GuiguException(400, "分页参数无效"); return (long) (page - 1) * size; }

    public List<Map<String, Object>> sources(String kind, Long sourceId, int page, int size) {
        size = limit(size);
        if (kind != null && !List.of("faq", "album", "track", "transcript").contains(kind)) throw new GuiguException(400, "来源类型无效");
        if (sourceId != null && (sourceId <= 0 || kind == null)) throw new GuiguException(400, "请同时指定来源类型和有效来源 ID");
        return jdbc.queryForList("SELECT s.source_kind,s.source_id,r.title,s.desired_revision,s.active_revision,s.withdrawn,s.source_time,s.synced_at,r.state,r.last_error "
                + "FROM ai_kb_source_state s LEFT JOIN ai_kb_revision r ON r.id=s.desired_revision LEFT JOIN ai_kb_document d ON s.source_kind='faq' AND d.id=s.source_id "
                + "WHERE (s.source_kind<>'faq' OR d.owner_user_id IS NULL AND d.id IS NOT NULL) AND (? IS NULL OR s.source_kind=?)"
                + " AND (? IS NULL OR s.source_id=?) ORDER BY s.source_time DESC,s.source_kind,s.source_id LIMIT ? OFFSET ?",
                kind, kind, sourceId, sourceId, size, offset(page, size));
    }

    public List<Map<String, Object>> revisions(int page, int size) {
        size = limit(size);
        return jdbc.queryForList("SELECT r.id,r.source_kind,r.source_id,r.state,r.attempts,r.cleanup_state,r.cleanup_attempts,r.last_error,r.create_time,r.activated_at FROM ai_kb_revision r "
                + "LEFT JOIN ai_kb_document d ON r.source_kind='faq' AND d.id=r.source_id WHERE r.source_kind<>'faq' OR d.owner_user_id IS NULL AND d.id IS NOT NULL ORDER BY r.id DESC LIMIT ? OFFSET ?", size, offset(page, size));
    }

    public List<Map<String, Object>> feedback(int page, int size) {
        size = limit(size);
        return jdbc.queryForList("SELECT f.id,f.helpful,f.question,f.reason,f.trace_id,f.create_time,COALESCE(r.state,'open') AS resolution_state,r.note,r.faq_id "
                + "FROM ai_feedback f LEFT JOIN ai_feedback_resolution r ON r.feedback_id=f.id WHERE f.helpful IS NOT NULL ORDER BY f.id DESC LIMIT ? OFFSET ?", size, offset(page, size));
    }

    @Transactional
    public void resolve(long id, String state, String note, Long faqId) {
        if (!List.of("open", "reviewed", "knowledge_updated", "not_a_gap").contains(state == null ? "" : state) || note == null || note.isBlank() || note.length() > 1000) throw new GuiguException(400, "请提供有效处理状态和说明");
        if (jdbc.queryForList("SELECT id FROM ai_feedback WHERE id=? AND helpful IS NOT NULL FOR UPDATE", id).isEmpty()) throw new GuiguException(404, "反馈不存在");
        if ("knowledge_updated".equals(state) && faqId == null) throw new GuiguException(400, "知识修订需关联真实FAQ");
        if (faqId != null && jdbc.queryForList("SELECT id FROM ai_kb_document WHERE id=? AND owner_user_id IS NULL AND is_deleted=0 AND source_type='faq'", faqId).isEmpty()) throw new GuiguException(400, "关联FAQ不是有效公共来源");
        jdbc.update("INSERT INTO ai_feedback_resolution(feedback_id,state,note,faq_id) VALUES (?,?,?,?) ON DUPLICATE KEY UPDATE state=VALUES(state),note=VALUES(note),faq_id=VALUES(faq_id),update_time=CURRENT_TIMESTAMP", id, state, note.trim(), faqId);
    }
}
