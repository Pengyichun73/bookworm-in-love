package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class KnowledgeSyncStore {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final KnowledgeSyncProperties config;
    private final AiProperties ai;

    public KnowledgeSyncStore(JdbcTemplate jdbc, PlatformTransactionManager manager, KnowledgeSyncProperties config, AiProperties ai) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(manager);
        this.config = config;
        this.ai = ai;
    }

    public String embeddingKey() {
        return KnowledgeText.hash(ai.getEmbedding().getBaseUrl() + "|" + ai.getEmbedding().getModel() + "|" + ai.getEmbedding().getDimensions());
    }

    public String stage(String kind, KnowledgeSourceSnapshot source) {
        if (!List.of("faq", "album", "track", "transcript").contains(kind) || source.id() == null || source.title() == null || source.title().length() > 200) {
            throw new IllegalArgumentException("Invalid knowledge source");
        }
        String body = source.content() == null ? "" : source.content();
        String hash = KnowledgeText.fingerprint(source.title(), body, source.eligible());
        String embeddingKey = embeddingKey();
        return transactions.execute(status -> {
            jdbc.update("INSERT IGNORE INTO ai_kb_source_state(source_kind,source_id,source_time) VALUES (?,?,?)", kind, source.id(), source.updatedAt());
            Map<String, Object> current = jdbc.queryForMap("SELECT *,DATE_FORMAT(source_time,'%Y-%m-%d %H:%i:%s.%f') AS time_text FROM ai_kb_source_state WHERE source_kind=? AND source_id=? FOR UPDATE", kind, source.id());
            if (source.updatedAt().compareTo((String) current.get("time_text")) < 0) return "obsolete_source";
            if (hash.equals(current.get("content_hash"))) {
                List<String> keys = jdbc.queryForList("SELECT embedding_key FROM ai_kb_revision WHERE id=?", String.class, current.get("desired_revision"));
                if (!keys.isEmpty() && embeddingKey.equals(keys.get(0))) {
                    jdbc.update("UPDATE ai_kb_source_state SET source_time=? WHERE source_kind=? AND source_id=?", source.updatedAt(), kind, source.id());
                    return "hash_skipped";
                }
            }
            long revision = insertRevision(kind, source, hash, embeddingKey, current.get("desired_revision") == null);
            int chunkNo = 0;
            boolean oversized = source.eligible() && source.title().length() + body.length() > ("transcript".equals(kind) ? 1_000_000 : 100_000);
            if (oversized) {
                jdbc.update("UPDATE ai_kb_revision SET state='dead',attempts=?,last_error='document_too_large' WHERE id=?", config.getMaxAttempts(), revision);
            }
            if (source.eligible() && !oversized) {
                for (String chunk : "transcript".equals(kind) ? KnowledgeText.splitTranscript(source.title(), body) : KnowledgeText.split(source.title() + "\n" + body)) {
                    jdbc.update("INSERT INTO ai_kb_revision_chunk(revision_id,chunk_no,content,content_hash,point_id) VALUES (?,?,?,?,?)",
                            revision, chunkNo++, chunk, KnowledgeText.hash(chunk), UUID.randomUUID().toString());
                }
            }
            jdbc.update("UPDATE ai_kb_revision SET state='retired',cleanup_state='pending',cleanup_after=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE source_kind=? AND source_id=? AND id<>? AND state IN ('pending','working','dead')", config.getLeaseSeconds() + 60, kind, source.id(), revision);
            if (!source.eligible()) {
                jdbc.update("UPDATE ai_kb_revision SET state='retired',cleanup_state='pending' WHERE id=?", current.get("active_revision"));
            }
            jdbc.update("UPDATE ai_kb_source_state SET desired_revision=?,content_hash=?,source_time=?,withdrawn=?,active_revision=IF(?,active_revision,NULL) WHERE source_kind=? AND source_id=?",
                    revision, hash, source.updatedAt(), !source.eligible(), source.eligible(), kind, source.id());
            return "changed";
        });
    }

    private long insertRevision(String kind, KnowledgeSourceSnapshot source, String hash, String embeddingKey, boolean initial) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement insert = connection.prepareStatement("INSERT INTO ai_kb_revision(source_kind,source_id,title,content_hash,embedding_key,withdrawn,initial_load) VALUES (?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS);
            insert.setString(1, kind);
            insert.setLong(2, source.id());
            insert.setString(3, source.title());
            insert.setString(4, hash);
            insert.setString(5, embeddingKey);
            insert.setBoolean(6, !source.eligible());
            insert.setBoolean(7, initial);
            return insert;
        }, keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }

    public Map<String, Object> claim(boolean allowEmbedding) {
        return claim(allowEmbedding, null, null);
    }

    public Map<String, Object> claim(boolean allowEmbedding, String kind, Long sourceId) {
        return transactions.execute(status -> {
            jdbc.update("UPDATE ai_kb_revision SET state=IF(attempts>=?,'dead','pending'),last_error='lease_expired' WHERE state='working' AND lease_until<CURRENT_TIMESTAMP(6)", config.getMaxAttempts());
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT r.* FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id WHERE r.state='pending' AND r.retry_at<=CURRENT_TIMESTAMP(6) AND r.attempts<? AND (? OR r.withdrawn=1) AND (? IS NULL OR r.source_kind=?) AND (? IS NULL OR r.source_id=?) ORDER BY CASE WHEN r.source_kind='faq' THEN 0 ELSE 1 END, r.id DESC LIMIT 1 FOR UPDATE SKIP LOCKED", config.getMaxAttempts(), allowEmbedding, kind, kind, sourceId, sourceId);
            if (rows.isEmpty()) return null;
            Map<String, Object> row = rows.get(0);
            String token = UUID.randomUUID().toString();
            jdbc.update("UPDATE ai_kb_revision SET state='working',attempts=attempts+1,lease_token=?,lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE id=?", token, config.getLeaseSeconds(), row.get("id"));
            row.put("lease_token", token);
            return row;
        });
    }

    public void renew(Map<String, Object> job) {
        if (jdbc.update("UPDATE ai_kb_revision SET lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE id=? AND state='working' AND lease_token=? AND lease_until>CURRENT_TIMESTAMP(6)", config.getLeaseSeconds(), job.get("id"), job.get("lease_token")) != 1) {
            throw new IllegalStateException("Knowledge lease lost");
        }
    }

    public List<Map<String, Object>> claimLocalBatch(int limit) {
        return claimLocalBatch(limit, null);
    }

    public List<Map<String, Object>> claimLocalBatch(int limit, String kind) {
        if (kind != null && !List.of("faq", "album", "track", "transcript").contains(kind)) {
            throw new IllegalArgumentException("Invalid batch source kind");
        }
        return transactions.execute(status -> {
            jdbc.update("UPDATE ai_kb_revision SET state=IF(attempts>=?,'dead','pending'),last_error='lease_expired' WHERE state='working' AND lease_until<CURRENT_TIMESTAMP(6) AND (? IS NULL OR source_kind=?)", config.getMaxAttempts(), kind, kind);
            var jobs = jdbc.queryForList("SELECT r.* FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id WHERE r.state='pending' AND r.retry_at<=CURRENT_TIMESTAMP(6) AND r.attempts<? AND (? IS NULL OR r.source_kind=?) ORDER BY r.withdrawn,CASE WHEN r.source_kind='faq' THEN 0 ELSE 1 END,r.id DESC LIMIT ? FOR UPDATE SKIP LOCKED", config.getMaxAttempts(), kind, kind, Math.min(16, Math.max(1, limit)));
            if (jobs.isEmpty()) return jobs;
            String token = UUID.randomUUID().toString();
            var arguments = new java.util.ArrayList<Object>();
            arguments.add(token);
            arguments.add(config.getLeaseSeconds());
            for (var job : jobs) {
                arguments.add(job.get("id"));
                job.put("lease_token", token);
            }
            String ids = String.join(",", java.util.Collections.nCopies(jobs.size(), "?"));
            int changed = jdbc.update("UPDATE ai_kb_revision SET state='working',attempts=attempts+1,lease_token=?,lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE state='pending' AND id IN (" + ids + ")", arguments.toArray());
            if (changed != jobs.size()) throw new IllegalStateException("Batch claim lost");
            return jobs;
        });
    }

    public void renewBatch(List<Map<String, Object>> jobs) {
        if (jobs.isEmpty()) return;
        var arguments = new java.util.ArrayList<Object>();
        arguments.add(config.getLeaseSeconds());
        arguments.add(jobs.get(0).get("lease_token"));
        for (var job : jobs) arguments.add(job.get("id"));
        String ids = String.join(",", java.util.Collections.nCopies(jobs.size(), "?"));
        int changed = jdbc.update("UPDATE ai_kb_revision SET lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE state='working' AND lease_token=? AND lease_until>CURRENT_TIMESTAMP(6) AND id IN (" + ids + ")", arguments.toArray());
        if (changed != jobs.size()) throw new IllegalStateException("Batch lease lost");
    }

    public List<Map<String, Object>> chunks(Object revision) {
        return jdbc.queryForList("SELECT * FROM ai_kb_revision_chunk WHERE revision_id=? ORDER BY chunk_no", revision);
    }

    public boolean activate(Map<String, Object> job) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            Map<String, Object> source = jdbc.queryForMap("SELECT * FROM ai_kb_source_state WHERE source_kind=? AND source_id=? FOR UPDATE", job.get("source_kind"), job.get("source_id"));
            if (!Objects.equals(source.get("desired_revision"), job.get("id"))) return false;
            boolean withdrawn = ((Number) job.get("withdrawn")).intValue() == 1;
            int changed = jdbc.update("UPDATE ai_kb_revision SET state=?,cleanup_state=?,activated_at=CURRENT_TIMESTAMP(6),ready_duration_ms=TIMESTAMPDIFF(MICROSECOND,create_time,CURRENT_TIMESTAMP(6))/1000,sync_lag_ms=GREATEST(0,TIMESTAMPDIFF(MICROSECOND,?,CURRENT_TIMESTAMP(6))/1000) WHERE id=? AND state='working' AND lease_token=? AND lease_until>CURRENT_TIMESTAMP(6)", withdrawn ? "withdrawn" : "active", withdrawn ? "pending" : "keep", source.get("source_time"), job.get("id"), job.get("lease_token"));
            if (changed != 1) return false;
            jdbc.update("UPDATE ai_kb_revision SET state='retired',cleanup_state='pending',cleanup_after=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE id=? AND id<>?", config.getLeaseSeconds() + 60, source.get("active_revision"), job.get("id"));
            jdbc.update("UPDATE ai_kb_source_state SET active_revision=?,synced_at=CURRENT_TIMESTAMP(6) WHERE source_kind=? AND source_id=?", withdrawn ? null : job.get("id"), job.get("source_kind"), job.get("source_id"));
            return true;
        }));
    }

    public void fail(Map<String, Object> job, Exception failure) {
        jdbc.update("UPDATE ai_kb_revision SET state=IF(attempts>=?,'dead','pending'),retry_at=TIMESTAMPADD(SECOND,LEAST(300,10*POW(2,attempts)),CURRENT_TIMESTAMP(6)),last_error=? WHERE id=? AND state='working' AND lease_token=?", config.getMaxAttempts(), failure.getClass().getSimpleName(), job.get("id"), job.get("lease_token"));
    }

    public List<Map<String, Object>> cleanupJobs() {
        return jdbc.queryForList("SELECT r.id FROM ai_kb_revision r LEFT JOIN ai_kb_source_state s ON s.active_revision=r.id WHERE r.state IN ('retired','withdrawn') AND r.cleanup_state='pending' AND r.cleanup_after<=CURRENT_TIMESTAMP(6) AND s.active_revision IS NULL ORDER BY r.cleanup_after LIMIT 20");
    }

    public void cleanupResult(Object revision, boolean success, Exception failure) {
        jdbc.update("UPDATE ai_kb_revision SET cleanup_state=IF(?,'done',IF(cleanup_attempts+1>=?,'dead','pending')),cleanup_attempts=cleanup_attempts+1,cleanup_after=TIMESTAMPADD(SECOND,60,CURRENT_TIMESTAMP(6)),last_error=? WHERE id=? AND cleanup_state='pending' AND state IN ('retired','withdrawn')",
                success, config.getMaxAttempts(), failure == null ? null : failure.getClass().getSimpleName(), revision);
    }

    public void retry(long revision) {
        jdbc.update("UPDATE ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id SET r.state='pending',r.attempts=0,r.retry_at=CURRENT_TIMESTAMP(6),r.last_error=NULL WHERE r.id=? AND r.state='dead' AND COALESCE(r.last_error,'')<>'document_too_large'", revision);
        jdbc.update("UPDATE ai_kb_revision SET cleanup_state='pending',cleanup_attempts=0,cleanup_after=CURRENT_TIMESTAMP(6) WHERE id=? AND cleanup_state='dead' AND state IN ('retired','withdrawn')", revision);
    }

    public void rebuildVectors() {
        jdbc.update("UPDATE ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id SET r.state='pending',r.attempts=0,r.retry_at=CURRENT_TIMESTAMP(6),r.last_error=NULL WHERE r.state IN ('active','dead') AND COALESCE(r.last_error,'')<>'document_too_large'");
    }

    public void retryLegacy(long document) {
        jdbc.update("UPDATE ai_kb_source_state SET legacy_cleanup_state='pending',legacy_cleanup_attempts=0 WHERE source_kind='faq' AND source_id=? AND legacy_cleanup_state='dead'", document);
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }
}
