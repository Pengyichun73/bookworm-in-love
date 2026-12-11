package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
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
    private final QdrantClient qdrant;
    private final AiProperties ai;
    private final KnowledgeSyncProperties config;
    private final AiKnowledgeMetrics metrics;

    public KnowledgeIndexWorker(KnowledgeSyncStore store, SiliconFlowClient silicon, QdrantClient qdrant,
                                 AiProperties ai, KnowledgeSyncProperties config, AiKnowledgeMetrics metrics) {
        this.store = store;
        this.jdbc = store.jdbc();
        this.silicon = silicon;
        this.qdrant = qdrant;
        this.ai = ai;
        this.config = config;
        this.metrics = metrics;
    }

    public void process() {
        boolean allowEmbedding = silicon.isEmbeddingConfigured() && qdrant.isAvailable();
        for (int index = 0; index < Math.min(20, Math.max(1, config.getJobsPerRun())); index++) {
            Map<String, Object> job = store.claim(allowEmbedding);
            if (job == null) return;
            process(job);
        }
    }

    public boolean processSource(String kind, long id) {
        if (!List.of("faq", "album", "track", "transcript").contains(kind) || id <= 0) throw new IllegalArgumentException("Invalid source");
        Map<String, Object> job = store.claim(silicon.isEmbeddingConfigured() && qdrant.isAvailable(), kind, id);
        if (job == null) return false;
        process(job);
        return true;
    }

    private void process(Map<String, Object> job) {
            try {
                List<Map<String, Object>> chunks = store.chunks(job.get("id"));
                int batch = Math.min(64, Math.max(1, ai.getEmbedding().getBatchSize()));
                for (int from = 0; from < chunks.size(); from += batch) {
                    store.renew(job);
                    List<Map<String, Object>> page = chunks.subList(from, Math.min(chunks.size(), from + batch));
                    Map<String, float[]> vectors = vectors(page, (String) job.get("embedding_key"));
                    for (var chunk : page) {
                        store.renew(job);
                        JSONObject payload = new JSONObject();
                        payload.put("revisionId", job.get("id"));
                        payload.put("chunkId", chunk.get("id"));
                        payload.put("sourceKind", job.get("source_kind"));
                        payload.put("sourceId", job.get("source_id"));
                        qdrant.upsert((String) chunk.get("point_id"), vectors.get(chunk.get("content_hash")), payload);
                    }
                }
                if (store.activate(job)) {
                    metrics.add("sync.activated", 1);
                }
            } catch (Exception failure) {
                store.fail(job, failure);
                metrics.add("sync.failed_attempts", 1);
            }
    }

    private Map<String, float[]> vectors(List<Map<String, Object>> chunks, String embeddingKey) {
        if (!store.embeddingKey().equals(embeddingKey)) throw new IllegalStateException("Embedding configuration changed; rescan required");
        Map<String, float[]> vectors = new HashMap<>();
        Map<String, Map<String, Object>> missing = new LinkedHashMap<>();
        for (var chunk : chunks) {
            String hash = (String) chunk.get("content_hash");
            String key = KnowledgeText.hash(embeddingKey + hash);
            List<String> cached = jdbc.queryForList("SELECT vector_json FROM ai_kb_vector_cache WHERE cache_key=?", String.class, key);
            if (!cached.isEmpty()) {
                vectors.put(hash, JSON.parseObject(cached.get(0), float[].class));
                metrics.add("embedding.cache_hits", 1);
            } else missing.put(hash, chunk);
        }
        if (!missing.isEmpty()) {
            List<Map<String, Object>> rows = new ArrayList<>(missing.values());
            List<float[]> embedded = silicon.embed(rows.stream().map(chunk -> (String) chunk.get("content")).toList());
            if (embedded.size() != rows.size()) throw new IllegalStateException("Embedding batch incomplete");
            for (int index = 0; index < rows.size(); index++) {
                float[] vector = embedded.get(index);
                if (vector == null || vector.length != ai.getEmbedding().getDimensions()) throw new IllegalStateException("Invalid embedding vector");
                String hash = (String) rows.get(index).get("content_hash");
                jdbc.update("INSERT IGNORE INTO ai_kb_vector_cache(cache_key,vector_json) VALUES (?,?)", KnowledgeText.hash(embeddingKey + hash), JSON.toJSONString(vector));
                vectors.put(hash, vector);
            }
        }
        return vectors;
    }

    public void cleanup() {
        if (!qdrant.isAvailable()) return;
        for (var job : store.cleanupJobs()) {
            try {
                qdrant.deleteRevision(((Number) job.get("id")).longValue());
                store.cleanupResult(job.get("id"), true, null);
                metrics.add("cleanup.completed", 1);
            } catch (Exception failure) {
                store.cleanupResult(job.get("id"), false, failure);
                metrics.add("cleanup.failed_attempts", 1);
            }
        }
        for (var row : jdbc.queryForList("SELECT source_id FROM ai_kb_source_state WHERE source_kind='faq' AND (synced_at IS NOT NULL OR withdrawn=1) AND legacy_cleanup_state='pending' LIMIT 20")) {
            try {
                qdrant.deleteLegacyDocument(((Number) row.get("source_id")).longValue());
                jdbc.update("UPDATE ai_kb_source_state SET legacy_cleanup_state='done' WHERE source_kind='faq' AND source_id=?", row.get("source_id"));
            } catch (Exception failure) {
                jdbc.update("UPDATE ai_kb_source_state SET legacy_cleanup_attempts=legacy_cleanup_attempts+1,legacy_cleanup_state=IF(legacy_cleanup_attempts>=?,'dead','pending') WHERE source_kind='faq' AND source_id=?", config.getMaxAttempts(), row.get("source_id"));
            }
        }
    }
}
