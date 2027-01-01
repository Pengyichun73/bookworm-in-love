package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate;
import com.peng.tingshu.ai.mapper.KbDocumentMapper;
import com.peng.tingshu.ai.model.KbDocument;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class KnowledgeBaseService {
    private final KnowledgeSyncStore store;
    private final JdbcTemplate jdbc;
    private final AlbumInfoFeignClient albums;
    private final KbDocumentMapper documents;
    private final TransactionTemplate transactions;
    private final AiKnowledgeMetrics metrics;
    private final com.peng.tingshu.album.client.AssistantFeignClient assistant;
    private final com.peng.tingshu.ai.client.KnowledgeSearchClient lexical;
    private final com.peng.tingshu.ai.config.KnowledgeRetrievalProperties retrieval;

    public KnowledgeBaseService(KnowledgeSyncStore store, AlbumInfoFeignClient albums, KbDocumentMapper documents,
                                PlatformTransactionManager manager, AiKnowledgeMetrics metrics,
                                com.peng.tingshu.album.client.AssistantFeignClient assistant,
                                com.peng.tingshu.ai.client.KnowledgeSearchClient lexical,
                                com.peng.tingshu.ai.config.KnowledgeRetrievalProperties retrieval) {
        this.store = store;
        this.jdbc = store.jdbc();
        this.albums = albums;
        this.documents = documents;
        this.transactions = new TransactionTemplate(manager);
        this.metrics = metrics;
        this.assistant = assistant;
        this.lexical = lexical;
        this.retrieval = retrieval;
    }

    public KbDocument saveDocument(String title, String category, String content) {
        validate(title, content);
        return transactions.execute(status -> {
            KbDocument document = new KbDocument();
            document.setTitle(title.trim());
            document.setCategory(category);
            document.setContent(content);
            document.setSourceType("faq");
            document.setStatus("active");
            document.setVersion("1");
            document.setIsDeleted(0);
            documents.insert(document);
            stageFaq(document.getId());
            return documents.selectById(document.getId());
        });
    }

    public void updateDocument(long id, String title, String category, String content, boolean active) {
        validate(title, content);
        transactions.executeWithoutResult(status -> {
            if (jdbc.update("UPDATE ai_kb_document SET title=?,category=?,content=?,status=?,version=CAST(version AS UNSIGNED)+1,update_time=CURRENT_TIMESTAMP WHERE id=? AND source_type='faq' AND is_deleted=0",
                    title.trim(), category, content, active ? "active" : "inactive", id) != 1) throw new GuiguException(404, "FAQ文档不存在");
            stageFaq(id);
        });
    }

    public void deleteDocument(long id) {
        transactions.executeWithoutResult(status -> {
            if (jdbc.update("UPDATE ai_kb_document SET is_deleted=1,status='inactive',update_time=CURRENT_TIMESTAMP WHERE id=? AND source_type='faq'", id) != 1) throw new GuiguException(404, "FAQ文档不存在");
            stageFaq(id);
        });
    }

    public void stageFaq(long id) {
        transactions.executeWithoutResult(status -> {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT id,IF(owner_user_id IS NULL,title,'私有FAQ已排除') AS title,IF(owner_user_id IS NULL,content,'') AS content,status,is_deleted,owner_user_id,source_album_id,source_track_id,DATE_FORMAT(update_time,'%Y-%m-%d %H:%i:%s.%f') AS changed FROM ai_kb_document WHERE id=? AND source_type='faq' FOR UPDATE", id);
            if (rows.isEmpty()) {
                String now = jdbc.queryForObject("SELECT DATE_FORMAT(CURRENT_TIMESTAMP(6),'%Y-%m-%d %H:%i:%s.%f')", String.class);
                store.stage("faq", new KnowledgeSourceSnapshot(id, "已移除FAQ", "", now, false));
                return;
            }
            Map<String, Object> row = rows.get(0);
            boolean eligible = row.get("owner_user_id") == null && "active".equals(row.get("status")) && ((Number) row.get("is_deleted")).intValue() == 0
                    && !KnowledgeGovernance.isRetiredSeed((String) row.get("title"), (String) row.get("content"));
            if (eligible && row.get("source_album_id") != null) eligible = album(((Number) row.get("source_album_id")).longValue()).eligible();
            if (eligible && row.get("source_track_id") != null) {
                long trackId = ((Number) row.get("source_track_id")).longValue();
                var result = assistant.publicTracks(List.of(trackId));
                if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) throw new IllegalStateException("Public track source unavailable");
                eligible = result.getData().contains(trackId);
            }
            String outcome = store.stage("faq", new KnowledgeSourceSnapshot(id, (String) row.get("title"), eligible ? (String) row.get("content") : "", (String) row.get("changed"), eligible));
            metrics.add("sync." + outcome, 1);
        });
    }

    public KnowledgeSourceSnapshot album(long id) {
        var result = albums.knowledgeSnapshot(id);
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null
                || !Objects.equals(result.getData().id(), id)) throw new IllegalStateException("Album knowledge source unavailable");
        return result.getData();
    }

    public void stageAlbum(long id) {
        stageAlbumSnapshot(album(id));
    }

    public void stageAlbumSnapshot(KnowledgeSourceSnapshot source) {
        String outcome = store.stage("album", source);
        metrics.add("sync." + outcome, 1);
    }

    public void stageTranscriptSnapshot(KnowledgeSourceSnapshot source) {
        metrics.add("sync." + store.stage("transcript", source), 1);
    }

    public void stageTrackSnapshot(KnowledgeSourceSnapshot source) {
        metrics.add("sync." + store.stage("track", source), 1);
    }

    public void stageTranscript(long trackId) {
        var response = assistant.snapshots(List.of(trackId));
        if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null
                || response.getData().size() != 1 || response.getData().getFirst() == null
                || !Objects.equals(response.getData().getFirst().id(), trackId)) throw new IllegalStateException("Transcript source unavailable");
        stageTranscriptSnapshot(response.getData().get(0));
    }

    public void stageTrack(long trackId) {
        var response = assistant.trackSnapshots(List.of(trackId));
        if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null
                || response.getData().size() != 1 || response.getData().getFirst() == null
                || !Objects.equals(response.getData().getFirst().id(), trackId)) throw new IllegalStateException("Track source unavailable");
        stageTrackSnapshot(response.getData().get(0));
    }

    public void rebuildAll() {
        transactions.executeWithoutResult(status -> {
            for (String kind : List.of("faq", "album", "track", "transcript")) jdbc.update("INSERT IGNORE INTO ai_kb_scan_cursor(source_kind) VALUES (?)", kind);
            var cursors = jdbc.queryForList("SELECT lease_until>CURRENT_TIMESTAMP(6) AS running FROM ai_kb_scan_cursor WHERE source_kind IN ('faq','album','track','transcript') FOR UPDATE");
            if (cursors.stream().anyMatch(row -> row.get("running") != null && ((Number) row.get("running")).intValue() == 1)) throw new GuiguException(409, "扫描正在执行，请稍后再请求重建");
            jdbc.update("UPDATE ai_kb_scan_cursor SET cursor_time='1970-01-01',cursor_id=0,upper_time=NULL WHERE source_kind IN ('faq','album','track','transcript')");
        });
    }

    public List<KbDocument> listDocuments() {
        return documents.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<KbDocument>()
                .eq(KbDocument::getIsDeleted, 0).eq(KbDocument::getSourceType, "faq").orderByDesc(KbDocument::getId).last("LIMIT 200"));
    }

    public List<ChunkCandidate> vectorCandidates(List<QdrantClient.Hit> hits) {
        if (hits.isEmpty()) return List.of();
        Map<Long, QdrantClient.Hit> ids = hits.stream().filter(hit -> hit.getChunkId() != null)
                .collect(Collectors.toMap(QdrantClient.Hit::getChunkId, hit -> hit, (first, second) -> first));
        if (ids.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>(ids.keySet());
        List<Map<String, Object>> rows = jdbc.queryForList(baseQuery(true) + " AND c.id IN (" + String.join(",", Collections.nCopies(ids.size(), "?")) + ")" + visibilityClause(), args.toArray());
        Map<Long, Integer> positions = new HashMap<>();
        for (int index = 0; index < hits.size(); index++) positions.putIfAbsent(hits.get(index).getChunkId(), index);
        return currentCandidates(rows, ids).stream().sorted(Comparator.comparingInt(candidate -> positions.get(candidate.getChunkId()))).toList();
    }

    public Set<Long> verifyLexicalRows(List<Map<String, Object>> rows) {
        return currentCandidates(rows, null).stream().map(ChunkCandidate::getChunkId).collect(Collectors.toSet());
    }

    public List<ChunkCandidate> keywordCandidates(String question, int limit) {
        return keywordCandidates(question, limit, null);
    }

    public List<ChunkCandidate> keywordCandidates(String question, int limit, Long trackId) {
        return keywordCandidates(question, limit, trackId, null);
    }

    public List<ChunkCandidate> publicFaqCandidates(String question, int limit, Set<String> categories) {
        if (categories == null || categories.isEmpty() || categories.size() > 5) return List.of();
        return keywordCandidates(question, limit, null, categories);
    }

    public QueryResult<List<ChunkCandidate>> bm25Candidates(String question, int limit, Long trackId) {
        if (!retrieval.getBm25().isEnabled()) return new QueryResult<>(List.of(), QueryOutcome.CONFIGURATION_MISSING);
        if (question == null || question.isBlank()) return new QueryResult<>(List.of(), QueryOutcome.EMPTY);
        try {
            int bounded = Math.min(100, Math.max(1, limit));
            var ids = lexical.search(question, bounded * 2, trackId);
            if (ids.isEmpty()) {
                metrics.add("retrieval.bm25_empty", 1);
                return new QueryResult<>(List.of(), QueryOutcome.EMPTY);
            }
            List<Object> arguments = new ArrayList<>(ids);
            String scope = "";
            if (trackId != null) {
                scope = " AND ((r.source_kind NOT IN ('track','transcript')) OR (r.source_kind IN ('track','transcript') AND r.source_id=?))";
                arguments.add(trackId);
            }
            var rows = jdbc.queryForList(baseQuery(false) + visibilityClause() + " AND c.id IN ("
                    + String.join(",", Collections.nCopies(ids.size(), "?")) + ")" + scope, arguments.toArray());
            var verified = currentCandidates(rows, null);
            Map<Long, Integer> positions = new HashMap<>();
            for (int position = 0; position < ids.size(); position++) positions.putIfAbsent(ids.get(position), position);
            var candidates = verified.stream().sorted(Comparator.comparingInt(candidate -> positions.getOrDefault(candidate.getChunkId(), Integer.MAX_VALUE)))
                    .limit(bounded).toList();
            metrics.add("retrieval.bm25_hits", candidates.size());
            return new QueryResult<>(candidates, candidates.isEmpty() ? QueryOutcome.SOURCE_INVALID : QueryOutcome.MATCH);
        } catch (KnowledgeSourceException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            metrics.add("retrieval.bm25_unavailable", 1);
            log.warn("BM25召回分支暂不可用");
            return new QueryResult<>(List.of(), QueryOutcome.DEPENDENCY_UNAVAILABLE);
        }
    }

    public Map<Long, List<ChunkCandidate>> neighboringChunks(List<ChunkCandidate> centers, int radius) {
        if (centers == null || centers.isEmpty() || radius < 1) return Map.of();
        List<Long> centerIds = centers.stream().map(ChunkCandidate::getChunkId).distinct().toList();
        String query = "SELECT DISTINCT center.id AS center_id,c.*,r.title,r.source_kind,r.source_id,r.content_hash AS document_hash,d.source_album_id,d.source_track_id"
                + " FROM ai_kb_revision_chunk center JOIN ai_kb_revision_chunk c ON c.revision_id=center.revision_id"
                + " AND c.chunk_no BETWEEN center.chunk_no-? AND center.chunk_no+?"
                + " JOIN ai_kb_revision r ON r.id=c.revision_id"
                + " JOIN ai_kb_source_state s ON s.source_kind=r.source_kind AND s.source_id=r.source_id"
                + " LEFT JOIN ai_kb_document d ON r.source_kind='faq' AND d.id=r.source_id"
                + " WHERE center.id IN (" + String.join(",", Collections.nCopies(centerIds.size(), "?")) + ")"
                + " AND s.active_revision=r.id AND r.content_hash=s.content_hash AND r.state='active' AND r.withdrawn=0 AND s.withdrawn=0"
                + " AND (r.source_kind<>'faq' OR d.owner_user_id IS NULL)"
                + " ORDER BY center.id,c.chunk_no";
        List<Object> arguments = new ArrayList<>();
        arguments.add(radius);
        arguments.add(radius);
        arguments.addAll(centerIds);
        List<Map<String, Object>> rows = jdbc.queryForList(query, arguments.toArray());
        if (rows.isEmpty()) return Map.of();
        Map<Long, ChunkCandidate> verified = currentCandidates(rows, null).stream()
                .collect(Collectors.toMap(ChunkCandidate::getChunkId, candidate -> candidate, (first, second) -> first));
        Map<Long, List<ChunkCandidate>> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            long centerId = ((Number) row.get("center_id")).longValue();
            long neighborId = ((Number) row.get("id")).longValue();
            ChunkCandidate candidate = verified.get(neighborId);
            if (candidate != null) result.computeIfAbsent(centerId, ignored -> new ArrayList<>()).add(candidate);
        }
        result.replaceAll((ignored, values) -> values.stream().collect(Collectors.toMap(ChunkCandidate::getChunkId,
                candidate -> candidate, (first, second) -> first, LinkedHashMap::new)).values().stream().toList());
        return result;
    }

    private List<ChunkCandidate> keywordCandidates(String question, int limit, Long trackId, Set<String> categories) {
        if (question == null || question.isBlank()) return List.of();
        List<List<String>> groups = KnowledgeKeywords.groups(question);
        var quoted = java.util.regex.Pattern.compile("[《“\"]([^》”\"]{1,80})[》”\"]").matcher(question);
        String preferred = quoted.find() ? quoted.group(1) : question;
        if (groups.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>();
        List<Object> scoreArgs = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        List<String> scores = new ArrayList<>();
        for (List<String> group : groups) {
            List<String> alternatives = new ArrayList<>();
            for (String term : group) {
                alternatives.add("LOWER(c.content) LIKE ? ESCAPE '='");
                String pattern = "%" + term.replace("=", "==").replace("%", "=%").replace("_", "=_") + "%";
                args.add(pattern);
                scoreArgs.add(pattern);
            }
            String condition = "(" + String.join(" OR ", alternatives) + ")";
            clauses.add(condition);
            scores.add("CASE WHEN " + condition + " THEN 1 ELSE 0 END");
        }
        String scope = "";
        if (categories != null) {
            scope += " AND r.source_kind='faq' AND d.source_type='faq' AND d.source_album_id IS NULL AND d.source_track_id IS NULL"
                    + " AND s.active_revision=r.id AND r.content_hash=s.content_hash AND r.state='active' AND d.category IN ("
                    + String.join(",", Collections.nCopies(categories.size(), "?")) + ")";
            args.addAll(categories);
        }
        if (trackId != null) {
            scope += " AND ((r.source_kind<>'transcript' AND r.source_kind<>'track') OR r.source_id=?)";
            args.add(trackId);
        }
        args.add("%" + preferred.replace("=", "==").replace("%", "=%").replace("_", "=_") + "%");
        int pageSize = Math.min(100, Math.max(1, limit));
        List<ChunkCandidate> candidates = new ArrayList<>();
        for (int page = 0; page < 2 && candidates.size() < pageSize; page++) {
            List<Object> pageArgs = new ArrayList<>(args);
            pageArgs.addAll(scoreArgs);
            pageArgs.add(pageSize);
            pageArgs.add(page * pageSize);
            List<Map<String, Object>> rows = jdbc.queryForList(baseQuery(false) + visibilityClause() + " AND (" + String.join(" OR ", clauses)
                    + ")" + scope + " ORDER BY CASE WHEN c.content LIKE ? ESCAPE '=' THEN 1 ELSE 0 END DESC,(" + String.join(" + ", scores)
                    + ") DESC,r.id DESC,c.chunk_no LIMIT ? OFFSET ?", pageArgs.toArray());
            candidates.addAll(currentCandidates(rows, null));
            if (rows.size() < pageSize) break;
        }
        return candidates.stream().collect(Collectors.toMap(ChunkCandidate::getChunkId, candidate -> candidate, (first, second) -> first, LinkedHashMap::new))
                .values().stream().limit(pageSize).toList();
    }

    public Long currentPublicFaqRevision(ChunkCandidate candidate, Set<String> categories) {
        if (!"faq".equals(candidate.getSourceKind()) || candidate.getSourceId() == null
                || categories == null || categories.isEmpty() || categories.size() > 5) return null;
        List<Object> args = new ArrayList<>(List.of(candidate.getChunkId(), candidate.getSourceId()));
        args.addAll(categories);
        List<Long> revisions = jdbc.queryForList("SELECT r.id FROM ai_kb_revision_chunk c JOIN ai_kb_revision r ON r.id=c.revision_id"
                + " JOIN ai_kb_source_state s ON s.source_kind=r.source_kind AND s.source_id=r.source_id"
                + " JOIN ai_kb_document d ON d.id=r.source_id WHERE c.id=? AND r.source_id=? AND r.source_kind='faq'"
                + " AND s.active_revision=r.id AND r.content_hash=s.content_hash AND r.state='active' AND r.withdrawn=0 AND s.withdrawn=0"
                + " AND d.status='active' AND d.is_deleted=0 AND d.source_type='faq' AND d.owner_user_id IS NULL"
                + " AND d.source_album_id IS NULL AND d.source_track_id IS NULL AND d.category IN ("
                + String.join(",", Collections.nCopies(categories.size(), "?")) + ")", Long.class, args.toArray());
        return revisions.size() == 1 && currentIds(List.of(candidate)).contains(candidate.getChunkId()) ? revisions.get(0) : null;
    }

    public Set<Long> currentIds(List<ChunkCandidate> candidates) {
        if (candidates.isEmpty()) return Set.of();
        List<Long> ids = candidates.stream().map(ChunkCandidate::getChunkId).distinct().toList();
        var rows = jdbc.queryForList(baseQuery(false) + " AND c.id IN ("
                + String.join(",", Collections.nCopies(ids.size(), "?")) + ")" + visibilityClause(), ids.toArray());
        return currentCandidates(rows, null).stream().map(ChunkCandidate::getChunkId).collect(Collectors.toSet());
    }

    public Map<Long, String> currentContentGroups(List<ChunkCandidate> candidates) {
        if (candidates.isEmpty()) return Map.of();
        List<Long> ids = candidates.stream().map(ChunkCandidate::getChunkId).distinct().toList();
        List<Object> args = new ArrayList<>(ids);
        List<Map<String, Object>> rows = jdbc.queryForList(baseQuery(false) + " AND c.id IN (" + String.join(",", Collections.nCopies(ids.size(), "?")) + ")" + visibilityClause(), args.toArray());
        Map<Long, String> groups = new LinkedHashMap<>();
        currentCandidates(rows, null, groups);
        return groups;
    }

    public List<ChunkCandidate> transcriptContext(long trackId) {
        return currentCandidates(jdbc.queryForList(baseQuery(false)
                + " AND r.source_kind='transcript' AND r.source_id=? ORDER BY c.chunk_no LIMIT 3", trackId), null);
    }

    private String baseQuery(boolean vectors) {
        return "SELECT c.*,r.title,r.source_kind,r.source_id,r.content_hash AS document_hash,d.source_album_id,d.source_track_id FROM ai_kb_revision_chunk c JOIN ai_kb_revision r ON r.id=c.revision_id JOIN ai_kb_source_state s ON s.source_kind=r.source_kind AND s.source_id=r.source_id LEFT JOIN ai_kb_document d ON r.source_kind='faq' AND d.id=r.source_id WHERE s.withdrawn=0 AND r.withdrawn=0 AND "
                + (vectors ? "s.active_revision=r.id AND r.state='active'" : "((s.desired_revision=r.id AND r.state IN ('pending','working','active','dead')) OR (s.active_revision=r.id AND r.state='active' AND r.content_hash=s.content_hash))");
    }

    private String visibilityClause() {
        return " AND (r.source_kind<>'faq' OR d.owner_user_id IS NULL)";
    }

    private List<ChunkCandidate> currentCandidates(List<Map<String, Object>> rows, Map<Long, QdrantClient.Hit> hits) {
        return currentCandidates(rows, hits, null);
    }

    private List<ChunkCandidate> currentCandidates(List<Map<String, Object>> rows, Map<Long, QdrantClient.Hit> hits, Map<Long, String> groups) {
        Map<String, KnowledgeSourceSnapshot> sources = new HashMap<>();
        Map<String, KnowledgeText.IndexedContent> indexedSources = new HashMap<>();
        Map<String, String> sourceGroups = new HashMap<>();
        Set<String> failed = new HashSet<>();
        List<Long> linkedTracks = rows.stream().filter(row -> row.get("source_track_id") != null)
                .map(row -> ((Number) row.get("source_track_id")).longValue()).distinct().toList();
        Set<Long> publicTracks = new HashSet<>();
        boolean linkedTracksUnavailable = false;
        if (!linkedTracks.isEmpty()) {
            try {
                var response = assistant.publicTracks(linkedTracks);
                if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null) throw new IllegalStateException("Track eligibility unavailable");
                publicTracks.addAll(response.getData());
            } catch (RuntimeException failure) {
                QueryOutcome.checkCancellation();
                linkedTracksUnavailable = true;
                metrics.add("retrieval.source_unavailable", linkedTracks.size());
            }
        }
        List<Long> albumIds = rows.stream().map(row -> {
            Object identity = "album".equals(row.get("source_kind")) ? row.get("source_id") : row.get("source_album_id");
            return identity instanceof Number number ? Long.valueOf(number.longValue()) : null;
        }).filter(Objects::nonNull).distinct().toList();
        if (!albumIds.isEmpty()) {
            try {
                var result = albums.knowledgeSnapshots(albumIds);
                if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) throw new IllegalStateException("Album knowledge source unavailable");
                for (var source : result.getData()) sources.put("album:" + source.id(), source);
                for (Long id : albumIds) sources.putIfAbsent("album:" + id, null);
            } catch (RuntimeException failure) {
                QueryOutcome.checkCancellation();
                albumIds.forEach(id -> failed.add("album:" + id));
                metrics.add("retrieval.source_unavailable", albumIds.size());
            }
        }
        List<ChunkCandidate> result = new ArrayList<>();
        List<Long> transcriptIds = rows.stream().filter(row -> "transcript".equals(row.get("source_kind")))
                .map(row -> ((Number) row.get("source_id")).longValue()).distinct().toList();
        if (!transcriptIds.isEmpty()) {
            try {
                var response = assistant.snapshots(transcriptIds);
                if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null) throw new IllegalStateException();
                for (var source : response.getData()) sources.put("transcript:" + source.id(), source);
                for (Long id : transcriptIds) sources.putIfAbsent("transcript:" + id, null);
            } catch (RuntimeException failure) {
                QueryOutcome.checkCancellation();
                transcriptIds.forEach(id -> failed.add("transcript:" + id));
            }
        }
        List<Long> trackIds = rows.stream().filter(row -> "track".equals(row.get("source_kind")))
                .map(row -> ((Number) row.get("source_id")).longValue()).distinct().toList();
        if (!trackIds.isEmpty()) {
            try {
                var response = assistant.trackSnapshots(trackIds);
                if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null) throw new IllegalStateException();
                for (var source : response.getData()) sources.put("track:" + source.id(), source);
                for (Long id : trackIds) sources.putIfAbsent("track:" + id, null);
            } catch (RuntimeException failure) {
                QueryOutcome.checkCancellation();
                trackIds.forEach(id -> failed.add("track:" + id));
            }
        }
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            QdrantClient.Hit hit = hits == null ? null : hits.get(id);
            if (hits != null && (hit == null || !Objects.equals(hit.getPointId(), row.get("point_id")))) continue;
            String kind = (String) row.get("source_kind");
            long sourceId = ((Number) row.get("source_id")).longValue();
            String key = kind + ":" + sourceId;
            if (failed.contains(key)) continue;
            if (row.get("source_track_id") != null && !publicTracks.contains(((Number) row.get("source_track_id")).longValue())) continue;
            if ("faq".equals(kind) && row.get("source_album_id") != null) {
                var linkedAlbum = sources.get("album:" + ((Number) row.get("source_album_id")).longValue());
                if (linkedAlbum == null || !linkedAlbum.eligible()) continue;
            }
            try {
                if (!sources.containsKey(key) && "faq".equals(kind)) {
                    sources.put(key, faqSnapshot(sourceId));
                }
                KnowledgeSourceSnapshot source = sources.get(key);
                var indexed = source == null || !source.eligible() ? null
                        : indexedSources.computeIfAbsent(key, ignored -> KnowledgeText.indexedContent(kind, source));
                if (indexed == null || !indexed.matches(row.get("document_hash"))) {
                    metrics.add("retrieval.stale_rejected", 1);
                    continue;
                }
                var candidate = new ChunkCandidate(id, ((Number) row.get("revision_id")).longValue(),
                        (String) row.get("content"), source.title(), hit == null ? 0.0 : hit.getScore());
                candidate.setSourceKind(kind);
                candidate.setSourceId(sourceId);
                result.add(candidate);
                if (groups != null) groups.put(id, kind + ":" + sourceGroups.computeIfAbsent(key,
                                ignored -> KnowledgeText.contentGroupKey(source.title(), indexed.body()))
                        + ":" + KnowledgeText.contentGroupKey(source.title(), candidate.getContent()));
            } catch (RuntimeException failure) {
                QueryOutcome.checkCancellation();
                failed.add(key);
                metrics.add("retrieval.source_unavailable", 1);
            }
        }
        if (hits != null) metrics.add("retrieval.inactive_rejected", Math.max(0, hits.size() - rows.size()));
        metrics.add(hits == null ? "retrieval.keyword_candidates" : "retrieval.vector_candidates", hits == null ? rows.size() : hits.size());
        if (linkedTracksUnavailable || !failed.isEmpty()) throw new KnowledgeSourceException(QueryOutcome.SOURCE_UNAVAILABLE);
        if (result.isEmpty() && (!rows.isEmpty() || hits != null && !hits.isEmpty())) throw new KnowledgeSourceException(QueryOutcome.SOURCE_INVALID);
        return result;
    }

    private KnowledgeSourceSnapshot faqSnapshot(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT title,content,status,is_deleted FROM ai_kb_document WHERE id=? AND source_type='faq' AND owner_user_id IS NULL", id);
        if (rows.isEmpty()) return null;
        var row = rows.get(0);
        boolean eligible = "active".equals(row.get("status")) && ((Number) row.get("is_deleted")).intValue() == 0
                && !KnowledgeGovernance.isRetiredSeed((String) row.get("title"), (String) row.get("content"));
        return new KnowledgeSourceSnapshot(id, (String) row.get("title"), (String) row.get("content"), "", eligible);
    }

    private void validate(String title, String content) {
        if (title == null || title.isBlank() || title.length() > 200 || content == null || content.isBlank() || content.length() > 100_000) throw new GuiguException(400, "FAQ标题或正文长度无效");
    }
}
