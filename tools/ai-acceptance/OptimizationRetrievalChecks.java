package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.KnowledgeSearchClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.*;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public final class OptimizationRetrievalChecks {
    private static int passed;
    private static void check(boolean valid, String name) {
        if (!valid) throw new AssertionError(name);
        passed++;
        System.out.println("PASS " + name);
    }

    private static SiliconFlowClient.ChunkCandidate candidate(long id, double score) {
        var candidate = new SiliconFlowClient.ChunkCandidate(id, "original fixture " + id, "fixture", score);
        candidate.setSourceKind("album");
        candidate.setSourceId(id);
        return candidate;
    }

    @SuppressWarnings("unchecked")
    private static void rrf() throws Exception {
        var config = new KnowledgeRetrievalProperties();
        var service = new RetrievalService(null, null, null, null, null, null, config, null);
        var branchType = Class.forName("com.peng.tingshu.ai.service.RetrievalService$RankedBranch");
        var constructor = branchType.getDeclaredConstructor(List.class, double.class);
        constructor.setAccessible(true);
        var fuse = RetrievalService.class.getDeclaredMethod("fuseWeighted", List.class, int.class);
        fuse.setAccessible(true);
        var first = candidate(1, -1000);
        var second = candidate(2, 1000000);
        var third = candidate(3, 0.9);
        var branches = List.of(constructor.newInstance(List.of(first, second), 1.0),
                constructor.newInstance(List.of(first, third), 1.0), constructor.newInstance(List.of(third, second), 1.0));
        var result = (List<SiliconFlowClient.ScoredChunk>) fuse.invoke(service, branches, 10);
        check(result.size() == 3 && result.getFirst().getCandidate().getChunkId() == 1L, "three-branch-rrf-uses-ranks-not-raw-scores");
        check(Math.abs(result.getFirst().getScore() - 2.0 / 61) < 1e-12, "rrf-shared-candidate-sums-independent-branches");
        var duplicate = (List<SiliconFlowClient.ScoredChunk>) fuse.invoke(service,
                List.of(constructor.newInstance(List.of(first, first, second), 1.0)), 10);
        check(Math.abs(duplicate.getFirst().getScore() - 1.0 / 61) < 1e-12, "same-branch-duplicate-not-counted-twice");
        var zero = (List<SiliconFlowClient.ScoredChunk>) fuse.invoke(service,
                List.of(constructor.newInstance(List.of(first), 0.0), constructor.newInstance(List.of(second), 1.0)), 1);
        check(zero.size() == 1 && zero.getFirst().getCandidate().getChunkId() == 2L, "disabled-branch-and-result-limit-respected");
    }

    private static void projection() {
        var source = new AtomicReference<>(new KnowledgeSourceSnapshot(1L, "Original public fixture", "Original fixture body", "now", true));
        var rows = List.<Map<String, Object>>of(new HashMap<>(Map.of("id", 101L, "chunk_id", 101L, "revision_id", 11L,
                "source_kind", "album", "source_id", 1L, "title", source.get().title(), "content", source.get().content(),
                "document_hash", KnowledgeText.fingerprint(source.get().title(), source.get().content(), true))));
        var jdbc = new JdbcTemplate() {
            @Override public List<Map<String, Object>> queryForList(String sql, Object... arguments) {
                if (sql.startsWith("SELECT r.id")) return List.of(Map.of("id", 11L));
                if (!sql.contains("s.active_revision=r.id") || !sql.contains("r.state='active'")
                        || !sql.contains("r.withdrawn=0") || !sql.contains("s.source_id=r.source_id")) {
                    throw new AssertionError("Projection current/public boundary absent");
                }
                return rows;
            }
        };
        var config = new KnowledgeRetrievalProperties();
        config.getBm25().setProjectionEnabled(true);
        var transactions = new DataSourceTransactionManager();
        var store = new KnowledgeSyncStore(jdbc, transactions, new KnowledgeSyncProperties(), new AiProperties(), new KnowledgeChunker(config, null));
        var albums = (AlbumInfoFeignClient) Proxy.newProxyInstance(AlbumInfoFeignClient.class.getClassLoader(), new Class<?>[]{AlbumInfoFeignClient.class},
                (proxy, method, arguments) -> Result.ok(List.of(source.get())));
        var metrics = new AiKnowledgeMetrics(null, new KnowledgeSyncProperties()) {
            @Override public void add(String name, double value) { }
        };
        var knowledge = new KnowledgeBaseService(store, albums, null, transactions, metrics, null, null, config);
        var written = new ArrayList<Map<String, Object>>();
        var deleted = new ArrayList<Long>();
        var search = new KnowledgeSearchClient(config) {
            @Override public void upsert(List<Map<String, Object>> values) { written.addAll(values); }
            @Override public void deleteRevision(long revision) { deleted.add(revision); }
        };
        var projection = new KnowledgeLexicalProjection(store, search, config, knowledge);
        var result = projection.projectActiveBatch(0, 100);
        check(result.get("indexedChunks").equals(1) && written.size() == 1, "current-public-fingerprint-matching-source-is-projected");
        check(written.getFirst().keySet().equals(Set.of("chunk_id", "revision_id", "source_kind", "source_id", "title", "content")),
                "projection-writes-only-explicit-index-fields");
        source.set(new KnowledgeSourceSnapshot(1L, "Original public fixture", "changed fixture", "later", true));
        try {
            projection.projectActiveBatch(0, 100);
            throw new AssertionError("Stale fingerprint accepted");
        } catch (KnowledgeSourceException expected) {
            check(written.size() == 1, "changed-source-fingerprint-cannot-be-projected");
        }
        source.set(new KnowledgeSourceSnapshot(1L, "Original public fixture", "Original fixture body", "later", false));
        try {
            projection.projectActiveBatch(0, 100);
            throw new AssertionError("Withdrawn source accepted");
        } catch (KnowledgeSourceException expected) {
            check(written.size() == 1, "withdrawn-public-source-cannot-be-projected");
        }
        projection.index(Map.of("id", 11L, "withdrawn", 1));
        check(written.size() == 1, "withdrawn-revision-index-call-is-ignored");
        projection.delete(11);
        check(deleted.equals(List.of(11L)), "withdrawal-cleanup-targets-exact-revision");
        config.getBm25().setProjectionEnabled(false);
        projection.delete(12);
        check(deleted.equals(List.of(11L)), "disabled-projection-does-not-write-cleanup");
    }

    public static void main(String[] arguments) throws Exception {
        rrf();
        projection();
        System.out.println("PASSED=" + passed);
        System.out.println("Scope: current retrieval and projection with isolated transport/storage substitutes; no business writes or model calls.");
    }
}
