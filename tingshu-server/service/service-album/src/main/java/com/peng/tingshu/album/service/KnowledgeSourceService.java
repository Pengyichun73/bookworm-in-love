package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.vo.album.KnowledgeSourcePage;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class KnowledgeSourceService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS");
    private static final String COLUMNS = "id,IF(is_open='1' AND status='0301' AND is_deleted=0,album_title,'已移除专辑') AS album_title,IF(is_open='1' AND status='0301' AND is_deleted=0,album_intro,'') AS content,DATE_FORMAT(update_time,'%Y-%m-%d %H:%i:%s.%f') AS changed,is_open='1' AND status='0301' AND is_deleted=0 AS eligible";
    private final JdbcTemplate jdbc;

    public KnowledgeSourceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public KnowledgeSourcePage changes(String afterTime, long afterId, String upperTime, int limit) {
        validateTime(afterTime);
        String upper = upperTime == null || upperTime.isBlank() ? clock() : upperTime;
        validateTime(upper);
        if (afterId < 0 || limit < 1 || limit > 500) {
            throw new GuiguException(400, "知识变更游标或页大小无效");
        }
        List<KnowledgeSourceSnapshot> rows = jdbc.query("SELECT " + COLUMNS + " FROM album_info WHERE (update_time>? OR (update_time=? AND id>?)) AND update_time<=? ORDER BY update_time,id LIMIT ?",
                (row, index) -> new KnowledgeSourceSnapshot(row.getLong("id"), row.getString("album_title"), row.getString("content"), row.getString("changed"), row.getBoolean("eligible")),
                afterTime, afterTime, afterId, upper, limit);
        return new KnowledgeSourcePage(upper, rows);
    }

    public KnowledgeSourceSnapshot snapshot(Long id) {
        if (id == null || id <= 0) {
            throw new GuiguException(400, "专辑编号无效");
        }
        List<KnowledgeSourceSnapshot> rows = jdbc.query("SELECT " + COLUMNS + " FROM album_info WHERE id=?",
                (row, index) -> new KnowledgeSourceSnapshot(row.getLong("id"), row.getString("album_title"), row.getString("content"), row.getString("changed"), row.getBoolean("eligible")), id);
        return rows.isEmpty() ? new KnowledgeSourceSnapshot(id, "已移除专辑", "", jdbc.queryForObject("SELECT DATE_FORMAT(CURRENT_TIMESTAMP(6),'%Y-%m-%d %H:%i:%s.%f')", String.class), false) : rows.get(0);
    }

    public List<KnowledgeSourceSnapshot> snapshots(List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(id -> id == null || id <= 0)) throw new GuiguException(400, "知识来源批量编号无效");
        List<KnowledgeSourceSnapshot> result = jdbc.query("SELECT " + COLUMNS + " FROM album_info WHERE id IN (" + String.join(",", java.util.Collections.nCopies(ids.size(), "?")) + ")",
                (row, index) -> new KnowledgeSourceSnapshot(row.getLong("id"), row.getString("album_title"), row.getString("content"), row.getString("changed"), row.getBoolean("eligible")), ids.toArray());
        java.util.Set<Long> found = result.stream().map(KnowledgeSourceSnapshot::id).collect(java.util.stream.Collectors.toSet());
        String now = jdbc.queryForObject("SELECT DATE_FORMAT(CURRENT_TIMESTAMP(6),'%Y-%m-%d %H:%i:%s.%f')", String.class);
        for (Long id : ids) if (!found.contains(id)) result.add(new KnowledgeSourceSnapshot(id, "已移除专辑", "", now, false));
        return result;
    }

    private String clock() {
        return jdbc.queryForObject("SELECT DATE_FORMAT(TIMESTAMPADD(SECOND,-5,CURRENT_TIMESTAMP(6)),'%Y-%m-%d %H:%i:%s.%f')", String.class);
    }

    private void validateTime(String value) {
        try {
            LocalDateTime.parse(value, TIME);
        } catch (RuntimeException failure) {
            throw new GuiguException(400, "知识游标时间格式无效");
        }
    }
}
