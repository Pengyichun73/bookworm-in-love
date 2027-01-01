package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSON;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.client.LocalEmbeddingClient;
import com.peng.tingshu.ai.client.DependencyFailure;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class KnowledgeIndexWorker {
    private final KnowledgeSyncStore store;
    private final JdbcTemplate jdbc;
    private final SiliconFlowClient silicon;
    private final LocalEmbeddingClient localEmbed;
    private final QdrantClient qdrant;
    private final AiProperties ai;
    private final KnowledgeSyncProperties config;
    private final AiKnowledgeMetrics metrics;
    private final KnowledgeLexicalProjection lexical;
    private volatile long legacyCleanupNotBefore;

    public KnowledgeIndexWorker(KnowledgeSyncStore store, SiliconFlowClient silicon, QdrantClient qdrant,
                                 AiProperties ai, KnowledgeSyncProperties config, AiKnowledgeMetrics metrics,
                                 LocalEmbeddingClient localEmbed, KnowledgeLexicalProjection lexical) {
        this.store = store;
        this.jdbc = store.jdbc();
        this.silicon = silicon;
        this.localEmbed = localEmbed;
        this.qdrant = qdrant;
        this.ai = ai;
        this.config = config;
        this.metrics = metrics;
        this.lexical = lexical;
    }

    public void process() {
        boolean allowEmbedding = (silicon.isEmbeddingConfigured() || localEmbed.isConfigured()) && qdrant.isAvailable();
        for (int index = 0; index < Math.min(20, Math.max(1, config.getJobsPerRun())); index++) {
            Map<String, Object> job = store.claim(allowEmbedding);
            if (job == null) return;
            process(job);
        }
    }

    public Map<String, Object> processLocalOne() {
        if (!ai.getEmbedding().isLocalOnly() || !localEmbed.isConfigured()) {
            throw new IllegalStateException("Local-only embedding must be configured");
        }
        var eligible = config.isFairSchedulingEnabled() ? List.<Map<String, Object>>of()
                : jdbc.queryForList("SELECT r.source_kind,r.source_id FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id WHERE r.state='pending' AND r.withdrawn=0 AND s.withdrawn=0 AND r.retry_at<=CURRENT_TIMESTAMP(6) AND r.attempts<? ORDER BY r.id LIMIT 1", config.getMaxAttempts());
        Map<String, Object> job = eligible.isEmpty() ? store.claim(true)
                : store.claim(true, (String) eligible.get(0).get("source_kind"), ((Number) eligible.get(0).get("source_id")).longValue());
        if (job == null) return Map.of();
        process(job);
        var state = jdbc.queryForMap("SELECT state,last_error FROM ai_kb_revision WHERE id=?", job.get("id"));
        if (!List.of("active", "withdrawn").contains(state.get("state"))) {
            throw new IllegalStateException("Local batch revision did not activate: " + job.get("id"));
        }
        int chunks = store.chunks(job.get("id")).size();
        if ("active".equals(state.get("state")) && qdrant.local().countRevision(((Number) job.get("id")).longValue()) != chunks) {
            throw new IllegalStateException("Local Qdrant point count mismatch: " + job.get("id"));
        }
        return Map.of("revisionId", job.get("id"), "kind", job.get("source_kind"),
                "sourceId", job.get("source_id"), "state", state.get("state"),
                "chunks", chunks);
    }

    public boolean processSource(String kind, long id) {
        if (!List.of("faq", "album", "track", "transcript").contains(kind) || id <= 0) throw new IllegalArgumentException("Invalid source");
        Map<String, Object> job = store.claim((silicon.isEmbeddingConfigured() || localEmbed.isConfigured()) && qdrant.isAvailable(), kind, id);
        if (job == null) return false;
        process(job);
        return true;
    }

    public List<Map<String, Object>> processLocalBatch() {
        return processLocalBatch(null);
    }

    public List<Map<String, Object>> processLocalBatch(String kind) {
        if (!ai.getEmbedding().isLocalOnly() || !localEmbed.isConfigured()) {
            throw new IllegalStateException("Local-only embedding must be configured");
        }
        var jobs = store.claimLocalBatch(16, kind);
        if (jobs.isEmpty()) return List.of();
        List<Map<String, Object>> receipts = new ArrayList<>();
        try (var budget = KnowledgeAttemptBudget.open(config)) {
            String ids = String.join(",", Collections.nCopies(jobs.size(), "?"));
            var chunks = jdbc.queryForList("SELECT * FROM ai_kb_revision_chunk WHERE revision_id IN (" + ids + ") ORDER BY revision_id,chunk_no", jobs.stream().map(job -> job.get("id")).toArray());
            Map<Object, Map<String, Object>> owners = new HashMap<>();
            for (var job : jobs) {
                if (((Number) job.get("withdrawn")).intValue() == 0 && !store.embeddingKey().equals(job.get("embedding_key"))) {
                    throw new IllegalStateException("Embedding configuration changed; rescan required");
                }
                owners.put(job.get("id"), job);
            }
            Map<Object, Long> counts = new HashMap<>();
            for (var chunk : chunks) counts.merge(chunk.get("revision_id"), 1L, Long::sum);
            String space = localEmbeddingKey();
            for (int from = 0; from < chunks.size(); from += 32) {
                store.renewBatch(jobs);
                var page = chunks.subList(from, Math.min(chunks.size(), from + 32));
                Map<String, String> hashes = new LinkedHashMap<>();
                for (var chunk : page) hashes.put((String) chunk.get("content_hash"), (String) chunk.get("content"));
                var keys = hashes.keySet().stream().map(hash -> KnowledgeText.hash(space + hash)).toList();
                var byKey = cachedVectors(keys);
                var missing = hashes.keySet().stream().filter(hash -> !byKey.containsKey(KnowledgeText.hash(space + hash))).toList();
                if (!missing.isEmpty()) {
                    var encoded = localEmbed.embedForIndexing(missing.stream().map(hashes::get).toList(), config.getRetry().isEnabled());
                    if (encoded.size() != missing.size()) throw new IllegalStateException("Local GPU unavailable; remote prohibited");
                    List<Object[]> writes = new ArrayList<>();
                    for (int index = 0; index < missing.size(); index++) {
                        float[] vector = encoded.get(index);
                        validateVector(vector);
                        String key = KnowledgeText.hash(space + missing.get(index));
                        byKey.put(key, vector);
                        writes.add(new Object[]{key, JSON.toJSONString(vector)});
                    }
                    List<Object> values = new ArrayList<>();
                    for (Object[] write : writes) Collections.addAll(values, write);
                    jdbc.update("INSERT IGNORE INTO ai_kb_vector_cache(cache_key,vector_json) VALUES "
                            + String.join(",", Collections.nCopies(writes.size(), "(?,?)")), values.toArray());
                }
                store.renewBatch(jobs);
                List<Map<String, Object>> points = new ArrayList<>();
                for (var chunk : page) {
                    var job = owners.get(chunk.get("revision_id"));
                    float[] vector = byKey.get(KnowledgeText.hash(space + chunk.get("content_hash")));
                    points.add(point(job, chunk, vector, space));
                }
                qdrant.local().upsertBatch(points);
                metrics.add("embedding.local_chunks", page.size());
            }
            store.renewBatch(jobs);
            for (var job : jobs) {
                lexical.index(job);
                lexical.verifyForActivation(job);
                if (store.activate(job)) {
                    receipts.add(Map.of("revisionId", job.get("id"), "kind", job.get("source_kind"),
                            "sourceId", job.get("source_id"), "state", ((Number) job.get("withdrawn")).intValue() == 1 ? "withdrawn" : "active",
                            "chunks", counts.getOrDefault(job.get("id"), 0L)));
                    metrics.add("sync.activated", 1);
                }
            }
        } catch (Exception failure) {
            for (var job : jobs) store.fail(job, failure);
            metrics.add("sync.failed_attempts", jobs.size());
            recordFailure(failure, jobs.size());
            throw failure;
        }
        return receipts;
    }

    private static Map<String, Object> point(Map<String, Object> job, Map<String, Object> chunk, float[] vector, String space) {
        var payload = Map.of("pipeline", QdrantClient.PIPELINE, "revisionId", job.get("id"),
                "chunkId", chunk.get("id"), "sourceKind", job.get("source_kind"),
                "sourceId", job.get("source_id"), "embeddingSpace", space);
        return Map.of("id", chunk.get("point_id"), "vector", vector, "payload", payload);
    }

    private void validateVector(float[] vector) {
        if (vector == null || vector.length != ai.getEmbedding().getDimensions()) throw new IllegalStateException("Invalid embedding vector");
        for (float value : vector) if (!Float.isFinite(value)) throw new IllegalStateException("Non-finite embedding vector");
    }

    private Map<String, float[]> cachedVectors(Collection<String> keys) {
        var entries = jdbc.queryForList("SELECT cache_key,vector_json FROM ai_kb_vector_cache WHERE cache_key IN ("
                + String.join(",", Collections.nCopies(keys.size(), "?")) + ")", keys.toArray());
        Map<String, float[]> cached = new HashMap<>();
        for (var entry : entries) {
            float[] vector = JSON.parseObject((String) entry.get("vector_json"), float[].class);
            validateVector(vector);
            cached.put((String) entry.get("cache_key"), vector);
        }
        return cached;
    }

    private void process(Map<String, Object> job) {
            try (var budget = KnowledgeAttemptBudget.open(config)) {
                List<Map<String, Object>> chunks = store.chunks(job.get("id"));
                boolean useLocal = !chunks.isEmpty() && shouldUseLocal();
                int batch = Math.min(64, Math.max(1, ai.getEmbedding().getBatchSize()));
                for (int from = 0; from < chunks.size(); from += batch) {
                    store.renew(job);
                    List<Map<String, Object>> page = chunks.subList(from, Math.min(chunks.size(), from + batch));
                    VectorBatch result = vectors(page, (String) job.get("embedding_key"), useLocal);
                    QdrantClient target = result.local() ? qdrant.local() : qdrant;
                    String space = result.local() ? localEmbeddingKey() : (String) job.get("embedding_key");
                    var points = page.stream().map(chunk -> point(job, chunk,
                            result.vectors().get(chunk.get("content_hash")), space)).toList();
                    for (int offset = 0; offset < points.size(); offset += 32) {
                        store.renew(job);
                        target.upsertBatch(points.subList(offset, Math.min(offset + 32, points.size())));
                    }
                    metrics.add(result.local() ? "embedding.local_chunks" : "embedding.remote_chunks", page.size());
                }
                lexical.index(job);
                lexical.verifyForActivation(job);
                if (store.activate(job)) {
                    metrics.add("sync.activated", 1);
                }
            } catch (Exception failure) {
                store.fail(job, failure);
                metrics.add("sync.failed_attempts", 1);
                recordFailure(failure, 1);
            }
    }

    private VectorBatch vectors(List<Map<String, Object>> chunks, String embeddingKey, boolean useLocal) {
        if (ai.getEmbedding().isLocalOnly() && !useLocal) throw new IllegalStateException("Remote embedding prohibited in local-only mode");
        if (!store.embeddingKey().equals(embeddingKey)) throw new IllegalStateException("Embedding configuration changed; rescan required");
        String cacheSpace = useLocal ? localEmbeddingKey() : embeddingKey;
        Map<String, float[]> vectors = new HashMap<>();
        Map<String, String> cacheKeys = new LinkedHashMap<>();
        for (var chunk : chunks) {
            String hash = (String) chunk.get("content_hash");
            cacheKeys.computeIfAbsent(hash, key -> KnowledgeText.hash(cacheSpace + key));
        }
        var cached = cachedVectors(cacheKeys.values());
        Map<String, Map<String, Object>> missing = new LinkedHashMap<>();
        int hits = 0;
        for (var chunk : chunks) {
            String hash = (String) chunk.get("content_hash");
            float[] vector = cached.get(cacheKeys.get(hash));
            if (vector != null) {
                vectors.put(hash, vector);
                hits++;
            } else missing.put(hash, chunk);
        }
        if (hits > 0) metrics.add("embedding.cache_hits", hits);
        if (!missing.isEmpty()) {
            List<Map<String, Object>> rows = new ArrayList<>(missing.values());
            List<String> contents = rows.stream().map(c -> (String) c.get("content")).toList();
            List<float[]> embedded;
            try {
                embedded = useLocal
                        ? localEmbed.embedForIndexing(contents, config.getRetry().isEnabled())
                        : silicon.embedForIndexing(contents, config.getRetry().isEnabled());
            } catch (DependencyFailure failure) {
                if (!useLocal || ai.getEmbedding().isLocalOnly() || !failure.retryable()
                        || "task_deadline".equals(failure.code())) throw failure;
                metrics.add("embedding.local_fallback", 1);
                return vectors(chunks, embeddingKey, false);
            }
            if (useLocal && embedded.size() != rows.size()) {
                if (ai.getEmbedding().isLocalOnly()) throw new IllegalStateException("Local-only embedding unavailable; remote fallback prohibited");
                metrics.add("embedding.local_fallback", 1);
                return vectors(chunks, embeddingKey, false);
            }
            if (embedded.size() != rows.size()) throw new IllegalStateException("Embedding batch incomplete");
            for (int index = 0; index < rows.size(); index++) {
                float[] vector = embedded.get(index);
                validateVector(vector);
                String hash = (String) rows.get(index).get("content_hash");
                jdbc.update("INSERT IGNORE INTO ai_kb_vector_cache(cache_key,vector_json) VALUES (?,?)", cacheKeys.get(hash), JSON.toJSONString(vector));
                vectors.put(hash, vector);
            }
        }
        return new VectorBatch(vectors, useLocal);
    }

    private String localEmbeddingKey() {
        return KnowledgeText.hash("local|" + ai.getEmbedding().getLocalModel() + "|" + ai.getEmbedding().getDimensions()
                + "|cls-normalized-fp32-512-v1");
    }

    private record VectorBatch(Map<String, float[]> vectors, boolean local) {}

    private void recordFailure(Exception failure, int count) {
        if (!config.getRetry().isEnabled()) return;
        var decision = KnowledgeFailurePolicy.classify(failure);
        metrics.add("sync.failure." + decision.code(), count);
        metrics.add(decision.retryable() ? "sync.failure.retryable" : "sync.failure.permanent", count);
    }

    private boolean shouldUseLocal() {
        if (ai.getEmbedding().isLocalOnly()) {
            if (!localEmbed.isConfigured()) throw new IllegalStateException("Local-only embedding unavailable");
            return true;
        }
        if (!ai.isLocalEmbeddingConfigured()) return false;
        return pendingEmbeddingCount() > Math.max(0, ai.getEmbedding().getLocalThreshold());
    }

    private long pendingEmbeddingCount() {
        Long pending = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision = r.id WHERE r.state IN ('pending','working') AND r.withdrawn=0 AND s.withdrawn=0",
                Long.class);
        return pending == null ? 0 : pending;
    }

    public Map<String, Object> embeddingRouting() {
        long pending = pendingEmbeddingCount();
        int threshold = Math.max(0, ai.getEmbedding().getLocalThreshold());
        return Map.of("pendingEmbeddingJobs", pending, "threshold", threshold,
                "localConfigured", ai.isLocalEmbeddingConfigured(), "workerEnabled", config.isEnabled(),
                "selected", ai.getEmbedding().isLocalOnly() || ai.isLocalEmbeddingConfigured() && pending > threshold ? "local" : "remote",
                "localCollection", ai.getEmbedding().getLocalCollection());
    }

    public void cleanup() {
        if (!qdrant.isAvailable()) return;
        for (var job : store.cleanupJobs()) {
            try (var budget = KnowledgeAttemptBudget.open(config)) {
                qdrant.deleteRevision(((Number) job.get("id")).longValue());
                lexical.delete(((Number) job.get("id")).longValue());
                store.cleanupResult(job.get("id"), true, null);
                metrics.add("cleanup.completed", 1);
            } catch (Exception failure) {
                store.cleanupResult(job.get("id"), false, failure);
                metrics.add("cleanup.failed_attempts", 1);
                recordFailure(failure, 1);
            }
        }
        if (config.getRetry().isEnabled() && legacyCleanupNotBefore != 0 && System.nanoTime() - legacyCleanupNotBefore < 0) return;
        for (var row : jdbc.queryForList("SELECT source_id,legacy_cleanup_attempts FROM ai_kb_source_state WHERE source_kind='faq' AND (synced_at IS NOT NULL OR withdrawn=1) AND legacy_cleanup_state='pending' LIMIT 20")) {
            try (var budget = KnowledgeAttemptBudget.open(config)) {
                qdrant.deleteLegacyDocument(((Number) row.get("source_id")).longValue());
                jdbc.update("UPDATE ai_kb_source_state SET legacy_cleanup_state='done' WHERE source_kind='faq' AND source_id=?", row.get("source_id"));
            } catch (Exception failure) {
                if (config.getRetry().isEnabled()) {
                    var decision = KnowledgeFailurePolicy.classify(failure);
                    int attempt = ((Number) row.get("legacy_cleanup_attempts")).intValue() + 1;
                    int delay = KnowledgeFailurePolicy.delaySeconds(attempt, decision, config.getRetry());
                    jdbc.update("UPDATE ai_kb_source_state SET legacy_cleanup_attempts=legacy_cleanup_attempts+1,"
                                    + "legacy_cleanup_state=IF(? OR legacy_cleanup_attempts>=?,'dead','pending')"
                                    + " WHERE source_kind='faq' AND source_id=? AND legacy_cleanup_state='pending'",
                            !decision.retryable(), config.getMaxAttempts(), row.get("source_id"));
                    recordFailure(failure, 1);
                    legacyCleanupNotBefore = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(delay);
                    break;
                }
                jdbc.update("UPDATE ai_kb_source_state SET legacy_cleanup_attempts=legacy_cleanup_attempts+1,legacy_cleanup_state=IF(legacy_cleanup_attempts>=?,'dead','pending') WHERE source_kind='faq' AND source_id=?", config.getMaxAttempts(), row.get("source_id"));
            }
        }
    }

    public boolean cleanupRevision(long revisionId) {
        if (revisionId <= 0) throw new IllegalArgumentException("Invalid revision");
        var jobs = jdbc.queryForList("SELECT r.id FROM ai_kb_revision r LEFT JOIN ai_kb_source_state s ON s.active_revision=r.id WHERE r.id=? AND r.state IN ('retired','withdrawn') AND r.cleanup_state='pending' AND r.cleanup_after<=CURRENT_TIMESTAMP(6) AND s.active_revision IS NULL", revisionId);
        if (jobs.isEmpty()) return false;
        if (!qdrant.isAvailable()) throw new IllegalStateException("Qdrant cleanup unavailable");
        try (var budget = KnowledgeAttemptBudget.open(config)) {
            qdrant.deleteRevision(revisionId);
            lexical.delete(revisionId);
            store.cleanupResult(revisionId, true, null);
            metrics.add("cleanup.completed", 1);
            return true;
        } catch (Exception failure) {
            store.cleanupResult(revisionId, false, failure);
            metrics.add("cleanup.failed_attempts", 1);
            recordFailure(failure, 1);
            throw failure;
        }
    }
}
