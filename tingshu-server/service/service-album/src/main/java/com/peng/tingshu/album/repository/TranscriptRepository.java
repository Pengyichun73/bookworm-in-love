package com.peng.tingshu.album.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class TranscriptRepository {
    private final JdbcTemplate jdbc;

    public TranscriptRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Map<String, Object>> revisions(long trackId, long userId, boolean admin) {
        return jdbc.queryForList("SELECT id,track_id,format,source_name,status,review_reason,create_time FROM track_transcript_revision WHERE track_id=?"
                + (admin ? "" : " AND submitter_id=?") + " ORDER BY id DESC LIMIT 30", admin ? new Object[]{trackId} : new Object[]{trackId, userId});
    }

    public Map<String, Object> revision(long id) {
        var rows = jdbc.queryForList("SELECT * FROM track_transcript_revision WHERE id=?", id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> published(long trackId) {
        var rows = jdbc.queryForList("SELECT r.* FROM track_transcript_publication p JOIN track_transcript_revision r ON r.id=p.revision_id WHERE p.track_id=? AND r.status='approved'", trackId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public long submit(long trackId, String media, long userId, String format, String source, String raw, String cues, String hash) {
        jdbc.update("INSERT INTO track_transcript_revision(track_id,media_file_id,submitter_id,format,source_name,raw_content,cues_json,content_hash) VALUES (?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id", trackId, media, userId, format, source, raw, cues, hash);
        return jdbc.queryForObject("SELECT id FROM track_transcript_revision WHERE track_id=? AND media_file_id=? AND submitter_id=? AND content_hash=?", Long.class, trackId, media, userId, hash);
    }

    public void lockTrack(long id) {
        jdbc.queryForList("SELECT id FROM track_info WHERE id=? FOR UPDATE", id);
    }

    public void review(long id, long trackId, long reviewer, String decision, String reason) {
        if ("approved".equals(decision)) {
            jdbc.update("UPDATE track_transcript_revision SET status='superseded' WHERE track_id=? AND status='approved' AND id<>?", trackId, id);
            jdbc.update("INSERT INTO track_transcript_publication(track_id,revision_id) VALUES (?,?) ON DUPLICATE KEY UPDATE revision_id=VALUES(revision_id),update_time=CURRENT_TIMESTAMP(6)", trackId, id);
        } else if ("withdrawn".equals(decision)) {
            jdbc.update("UPDATE track_transcript_publication SET revision_id=NULL,update_time=CURRENT_TIMESTAMP(6) WHERE track_id=? AND revision_id=?", trackId, id);
        }
        jdbc.update("UPDATE track_transcript_revision SET status=?,reviewer_id=?,review_reason=? WHERE id=?", decision, reviewer, reason, id);
    }

    public record Change(long trackId, String updatedAt) {}

    public List<Change> changed(String afterTime, long afterId, String upper, int limit) {
        return jdbc.query("SELECT track_id,DATE_FORMAT(update_time,'%Y-%m-%d %H:%i:%s.%f') AS changed"
                        + " FROM track_transcript_publication WHERE (update_time>? OR (update_time=? AND track_id>?))"
                        + " AND update_time<=? ORDER BY update_time,track_id LIMIT ?",
                (row, index) -> new Change(row.getLong("track_id"), row.getString("changed")), afterTime, afterTime, afterId, upper, limit);
    }

    public String clock() { return jdbc.queryForObject("SELECT DATE_FORMAT(TIMESTAMPADD(SECOND,-5,CURRENT_TIMESTAMP(6)),'%Y-%m-%d %H:%i:%s.%f')", String.class); }

}
