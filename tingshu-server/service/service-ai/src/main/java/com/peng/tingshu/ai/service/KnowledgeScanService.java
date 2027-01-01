package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.vo.album.KnowledgeSourcePage;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class KnowledgeScanService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS");
    private final JdbcTemplate jdbc;
    private final KnowledgeSyncProperties config;
    private final KnowledgeBaseService knowledge;
    private final AlbumInfoFeignClient albums;
    private final com.peng.tingshu.album.client.AssistantFeignClient assistant;

    public KnowledgeScanService(KnowledgeSyncStore store, KnowledgeSyncProperties config, KnowledgeBaseService knowledge, AlbumInfoFeignClient albums,
                                com.peng.tingshu.album.client.AssistantFeignClient assistant) {
        this.jdbc = store.jdbc();
        this.config = config;
        this.knowledge = knowledge;
        this.albums = albums;
        this.assistant = assistant;
    }

    public void scan(String kind) {
        scan(kind, config.getPagesPerRun());
    }

    public void scan(String kind, int pages) {
        scanPage(kind, pages, config.getBatchSize());
    }

    public boolean scanBounded(String kind, int limit) {
        return scanPage(kind, 1, limit);
    }

    private boolean scanPage(String kind, int pages, int batchSize) {
        String token = UUID.randomUUID().toString();
        jdbc.update("INSERT IGNORE INTO ai_kb_scan_cursor(source_kind) VALUES (?)", kind);
        if (jdbc.update("UPDATE ai_kb_scan_cursor SET lease_token=?,lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE source_kind=? AND (lease_until IS NULL OR lease_until<CURRENT_TIMESTAMP(6))", token, config.getLeaseSeconds(), kind) != 1) return false;
        try {
            int limit = Math.min("transcript".equals(kind) || "track".equals(kind) ? 100 : 500, Math.max(1, batchSize));
            for (int pageNo = 0; pageNo < Math.min(100, Math.max(1, pages)); pageNo++) {
                Map<String, Object> cursor = jdbc.queryForMap("SELECT DATE_FORMAT(cursor_time,'%Y-%m-%d %H:%i:%s.%f') AS after_time,cursor_id,DATE_FORMAT(upper_time,'%Y-%m-%d %H:%i:%s.%f') AS upper_time FROM ai_kb_scan_cursor WHERE source_kind=? AND lease_token=?", kind, token);
                cursor.put("source_kind", kind);
                KnowledgeSourcePage page = "faq".equals(kind) ? faqPage(cursor, limit) : albumPage(cursor, limit);
                validatePage(page, cursor, limit);
                for (KnowledgeSourceSnapshot source : page.records()) {
                    if (jdbc.update("UPDATE ai_kb_scan_cursor SET lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE source_kind=? AND lease_token=? AND lease_until>CURRENT_TIMESTAMP(6)", config.getLeaseSeconds(), kind, token) != 1) throw new IllegalStateException("Knowledge scan lease lost");
                    if ("faq".equals(kind)) knowledge.stageFaq(source.id());
                    else if ("track".equals(kind)) knowledge.stageTrackSnapshot(source);
                    else if ("transcript".equals(kind)) knowledge.stageTranscriptSnapshot(source);
                    else knowledge.stageAlbumSnapshot(source);
                }
                boolean finished = page.records().size() < limit;
                KnowledgeSourceSnapshot last = page.records().isEmpty() ? null : page.records().get(page.records().size() - 1);
                String next = finished ? LocalDateTime.parse(page.upperTime(), TIME).minusSeconds(Math.max(5, config.getLookbackSeconds())).format(TIME) : last.updatedAt();
                long nextId = finished ? 0 : last.id();
                if (jdbc.update("UPDATE ai_kb_scan_cursor SET cursor_time=?,cursor_id=?,upper_time=? WHERE source_kind=? AND lease_token=? AND lease_until>CURRENT_TIMESTAMP(6)", next, nextId, finished ? null : page.upperTime(), kind, token) != 1) throw new IllegalStateException("Knowledge scan checkpoint lease lost");
                if (finished) return true;
            }
            return true;
        } finally {
            jdbc.update("UPDATE ai_kb_scan_cursor SET lease_until=NULL WHERE source_kind=? AND lease_token=?", kind, token);
        }
    }

    // 只有有序、完整且未越过固定上界的页才能推进检查点，异常时留给原游标重读。
    private static void validatePage(KnowledgeSourcePage page, Map<String, Object> cursor, int limit) {
        if (page == null || page.records() == null || page.records().size() > limit || page.upperTime() == null
                || cursor.get("upper_time") != null && !page.upperTime().equals(cursor.get("upper_time"))) {
            throw new IllegalStateException("Invalid knowledge scan page");
        }
        LocalDateTime upper = LocalDateTime.parse(page.upperTime(), TIME);
        LocalDateTime previous = LocalDateTime.parse((String) cursor.get("after_time"), TIME);
        long previousId = ((Number) cursor.get("cursor_id")).longValue();
        if (upper.isBefore(previous)) throw new IllegalStateException("Knowledge scan clock moved backwards");
        var seen = new HashSet<Long>();
        for (var source : page.records()) {
            if (source == null || source.id() == null || source.id() <= 0 || !seen.add(source.id()) || source.updatedAt() == null) {
                throw new IllegalStateException("Invalid knowledge scan source");
            }
            LocalDateTime time = LocalDateTime.parse(source.updatedAt(), TIME);
            if (time.isAfter(upper) || time.isBefore(previous) || time.equals(previous) && source.id() <= previousId) {
                throw new IllegalStateException("Knowledge scan cursor out of order");
            }
            previous = time;
            previousId = source.id();
        }
    }

    private KnowledgeSourcePage faqPage(Map<String, Object> cursor, int limit) {
        String upper = (String) cursor.get("upper_time");
        if (upper == null) upper = jdbc.queryForObject("SELECT DATE_FORMAT(TIMESTAMPADD(SECOND,-5,CURRENT_TIMESTAMP(6)),'%Y-%m-%d %H:%i:%s.%f')", String.class);
        List<KnowledgeSourceSnapshot> rows = jdbc.query("SELECT id,DATE_FORMAT(update_time,'%Y-%m-%d %H:%i:%s.%f') AS changed FROM ai_kb_document WHERE source_type='faq' AND (update_time>? OR (update_time=? AND id>?)) AND update_time<=? ORDER BY update_time,id LIMIT ?",
                (row, index) -> new KnowledgeSourceSnapshot(row.getLong("id"), "", "", row.getString("changed"), false), cursor.get("after_time"), cursor.get("after_time"), cursor.get("cursor_id"), upper, limit);
        return new KnowledgeSourcePage(upper, rows);
    }

    public void reconcile(String kind) {
        String cursorKind = "check-" + kind;
        String token = UUID.randomUUID().toString();
        jdbc.update("INSERT IGNORE INTO ai_kb_scan_cursor(source_kind) VALUES (?)", cursorKind);
        if (jdbc.update("UPDATE ai_kb_scan_cursor SET lease_token=?,lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE source_kind=? AND (lease_until IS NULL OR lease_until<CURRENT_TIMESTAMP(6))", token, config.getLeaseSeconds(), cursorKind) != 1) return;
        try {
            Long after = jdbc.queryForObject("SELECT cursor_id FROM ai_kb_scan_cursor WHERE source_kind=?", Long.class, cursorKind);
            List<Long> ids = jdbc.queryForList("SELECT source_id FROM ai_kb_source_state WHERE source_kind=? AND source_id>? ORDER BY source_id LIMIT 100", Long.class, kind, after);
            if ("faq".equals(kind)) {
                for (Long id : ids) {
                    renewReconcileLease(cursorKind, token);
                    knowledge.stageFaq(id);
                }
            } else if (!ids.isEmpty()) {
                var result = "transcript".equals(kind) ? assistant.snapshots(ids)
                        : "track".equals(kind) ? assistant.trackSnapshots(ids) : albums.knowledgeSnapshots(ids);
                if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) throw new IllegalStateException("Album reconciliation source unavailable");
                var expected = new HashSet<>(ids);
                if (result.getData().size() != ids.size() || result.getData().stream().anyMatch(source ->
                        source == null || !expected.remove(source.id()))) {
                    throw new IllegalStateException("Incomplete knowledge reconciliation batch");
                }
                for (var source : result.getData()) {
                    renewReconcileLease(cursorKind, token);
                    if ("transcript".equals(kind)) knowledge.stageTranscriptSnapshot(source);
                    else if ("track".equals(kind)) knowledge.stageTrackSnapshot(source);
                    else knowledge.stageAlbumSnapshot(source);
                }
            }
            if (jdbc.update("UPDATE ai_kb_scan_cursor SET cursor_id=? WHERE source_kind=? AND lease_token=? AND lease_until>CURRENT_TIMESTAMP(6)", ids.size() < 100 ? 0 : ids.get(ids.size() - 1), cursorKind, token) != 1) {
                throw new IllegalStateException("Knowledge reconcile checkpoint lease lost");
            }
        } finally {
            jdbc.update("UPDATE ai_kb_scan_cursor SET lease_until=NULL WHERE source_kind=? AND lease_token=?", cursorKind, token);
        }
    }


    private void renewReconcileLease(String cursorKind, String token) {
        if (jdbc.update("UPDATE ai_kb_scan_cursor SET lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)) WHERE source_kind=? AND lease_token=? AND lease_until>CURRENT_TIMESTAMP(6)", config.getLeaseSeconds(), cursorKind, token) != 1) {
            throw new IllegalStateException("Knowledge reconcile lease lost");
        }
    }

    private KnowledgeSourcePage albumPage(Map<String, Object> cursor, int limit) {
        var kind = String.valueOf(cursor.get("source_kind"));
        var result = "transcript".equals(kind)
                ? assistant.changes((String) cursor.get("after_time"), ((Number) cursor.get("cursor_id")).longValue(), (String) cursor.get("upper_time"), Math.min(100, limit))
                : "track".equals(kind)
                ? assistant.trackChanges((String) cursor.get("after_time"), ((Number) cursor.get("cursor_id")).longValue(), (String) cursor.get("upper_time"), Math.min(100, limit))
                : albums.knowledgeChanges((String) cursor.get("after_time"), ((Number) cursor.get("cursor_id")).longValue(), (String) cursor.get("upper_time"), limit);
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) throw new IllegalStateException("Album change feed unavailable");
        return result.getData();
    }
}
