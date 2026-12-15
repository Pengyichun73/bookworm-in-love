package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.KnowledgeSearchClient;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class KnowledgeLexicalProjection {
    private final KnowledgeSyncStore store;
    private final KnowledgeSearchClient search;
    private final KnowledgeRetrievalProperties config;
    private final KnowledgeBaseService knowledge;

    public KnowledgeLexicalProjection(KnowledgeSyncStore store, KnowledgeSearchClient search,
                                      KnowledgeRetrievalProperties config, KnowledgeBaseService knowledge) {
        this.store = store;
        this.search = search;
        this.config = config;
        this.knowledge = knowledge;
    }

    public void index(Map<String, Object> revision) {
        if (!config.getBm25().isProjectionEnabled() || ((Number) revision.get("withdrawn")).intValue() != 0) return;
        project(List.of(((Number) revision.get("id")).longValue()), false);
    }

    public void verifyForActivation(Map<String, Object> revision) {
        if (((Number) revision.get("withdrawn")).intValue() != 0) return;
        var rows = store.jdbc().queryForList("SELECT c.*,r.title,r.source_kind,r.source_id,r.content_hash AS document_hash,d.source_album_id,d.source_track_id"
                + " FROM ai_kb_revision_chunk c JOIN ai_kb_revision r ON r.id=c.revision_id"
                + " JOIN ai_kb_source_state s ON s.desired_revision=r.id AND s.source_kind=r.source_kind AND s.source_id=r.source_id"
                + " LEFT JOIN ai_kb_document d ON r.source_kind='faq' AND d.id=r.source_id"
                + " WHERE r.id=? AND r.state='working' AND r.withdrawn=0 AND s.withdrawn=0"
                + " AND r.content_hash=s.content_hash AND (r.source_kind<>'faq' OR (d.owner_user_id IS NULL AND d.status='active' AND d.is_deleted=0))",
                revision.get("id"));
        if (rows.isEmpty() || knowledge.verifyLexicalRows(rows).size() != rows.size()) {
            throw new KnowledgeSourceException(QueryOutcome.SOURCE_INVALID);
        }
    }

    public Map<String, Object> projectActiveBatch(long afterRevisionId, int limit) {
        if (!config.getBm25().isProjectionEnabled()) throw new IllegalStateException("BM25 projection is disabled");
        if (afterRevisionId < 0 || limit < 1 || limit > 100) throw new IllegalArgumentException("Invalid BM25 projection page");
        var revisions = store.jdbc().queryForList("SELECT r.id FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.source_kind=r.source_kind AND s.source_id=r.source_id"
                + " LEFT JOIN ai_kb_document d ON r.source_kind='faq' AND d.id=r.source_id"
                + " WHERE r.id>? AND r.state='active' AND r.withdrawn=0 AND s.withdrawn=0 AND s.active_revision=r.id AND s.desired_revision=r.id"
                + " AND (r.source_kind<>'faq' OR (d.owner_user_id IS NULL AND d.status='active' AND d.is_deleted=0))"
                + " ORDER BY r.id LIMIT ?", afterRevisionId, limit);
        var revisionIds = revisions.stream().map(row -> ((Number) row.get("id")).longValue()).toList();
        int indexedChunks = project(revisionIds, true);
        long lastRevisionId = revisionIds.isEmpty() ? afterRevisionId : revisionIds.getLast();
        return Map.of("processedRevisions", revisions.size(), "indexedChunks", indexedChunks,
                "lastRevisionId", lastRevisionId, "hasMore", revisions.size() == limit);
    }

    private int project(List<Long> revisionIds, boolean activeOnly) {
        if (revisionIds.isEmpty()) return 0;
        var rows = store.jdbc().queryForList("SELECT c.id,c.id AS chunk_id,c.revision_id,r.source_kind,r.source_id,r.title,r.content_hash AS document_hash,c.content,d.source_album_id,d.source_track_id"
                + " FROM ai_kb_revision_chunk c JOIN ai_kb_revision r ON r.id=c.revision_id"
                + " JOIN ai_kb_source_state s ON s.desired_revision=r.id AND s.source_kind=r.source_kind AND s.source_id=r.source_id"
                + " LEFT JOIN ai_kb_document d ON r.source_kind='faq' AND d.id=r.source_id"
                + " WHERE r.id IN (" + String.join(",", Collections.nCopies(revisionIds.size(), "?")) + ")"
                + " AND r.withdrawn=0 AND s.withdrawn=0"
                + (activeOnly ? " AND r.state='active' AND s.active_revision=r.id" : " AND r.state IN ('pending','working','active','dead')")
                + " AND (r.source_kind<>'faq' OR (d.owner_user_id IS NULL AND d.status='active' AND d.is_deleted=0)) ORDER BY r.id,c.chunk_no", revisionIds.toArray());
        var verified = knowledge.verifyLexicalRows(rows);
        rows = rows.stream().filter(row -> verified.contains(((Number) row.get("chunk_id")).longValue())).toList();
        if (rows.isEmpty()) return 0;
        int indexedChunks = rows.size();
        rows = rows.stream().map(row -> Map.<String, Object>of("chunk_id", row.get("chunk_id"),
                "revision_id", row.get("revision_id"), "source_kind", row.get("source_kind"),
                "source_id", row.get("source_id"), "title", row.get("title"), "content", row.get("content"))).toList();
        for (int start = 0; start < rows.size(); start += config.getBm25().getBatchSize()) {
            search.upsert(rows.subList(start, Math.min(rows.size(), start + config.getBm25().getBatchSize())));
        }
        return indexedChunks;
    }

    public void delete(long revisionId) {
        if (config.getBm25().isProjectionEnabled()) search.deleteRevision(revisionId);
    }
}
