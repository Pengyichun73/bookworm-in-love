import com.peng.tingshu.ai.client.LocalEmbeddingClient;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.service.AiKnowledgeMetrics;
import com.peng.tingshu.ai.service.KnowledgeIndexWorker;
import com.peng.tingshu.ai.service.KnowledgeSyncStore;
import com.peng.tingshu.ai.service.RetrievalService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class LocalVectorRoutingChecks {
    static class MemoryJdbc extends JdbcTemplate {
        long pending;
        final Map<String, String> cache = new HashMap<>();
        @Override public <T> T queryForObject(String sql, Class<T> type) { return type.cast(pending); }
        @Override public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
            return cache.containsKey(args[0]) ? List.of(type.cast(cache.get(args[0]))) : List.of();
        }
        @Override public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT IGNORE INTO ai_kb_vector_cache")) cache.put((String) args[0], (String) args[1]);
            return 1;
        }
    }

    static class MemoryStore extends KnowledgeSyncStore {
        final Map<String, Object> job;
        final String point = UUID.randomUUID().toString();
        boolean activated;
        MemoryStore(MemoryJdbc jdbc, AiProperties properties) {
            super(jdbc, new DataSourceTransactionManager(), new KnowledgeSyncProperties(), properties);
            job = Map.of("id", 900000001L, "source_kind", "faq", "source_id", 900000001L, "embedding_key", embeddingKey());
        }
        @Override public Map<String, Object> claim(boolean allowed, String kind, Long id) { return allowed ? job : null; }
        @Override public List<Map<String, Object>> chunks(Object revision) {
            return List.of(Map.of("id", 900000002L, "point_id", point, "content_hash", "isolated-check-hash", "content", "恋上听书支持字幕与音频内容。"));
        }
        @Override public void renew(Map<String, Object> job) {}
        @Override public boolean activate(Map<String, Object> job) { activated = true; return true; }
        @Override public void fail(Map<String, Object> job, Exception failure) { throw new AssertionError(failure); }
    }

    public static void main(String[] args) throws Exception {
        AiProperties properties = new AiProperties();
        properties.getEmbedding().setModel("Qwen/Qwen3-Embedding-0.6B");
        properties.getEmbedding().setBaseUrl("http://unused.invalid");
        properties.getEmbedding().setLocalEnabled(true);
        properties.getEmbedding().setLocalModel("BAAI/bge-large-zh-v1.5");
        properties.getEmbedding().setLocalBaseUrl("http://127.0.0.1:18081/v1");
        properties.getEmbedding().setLocalApiKey(System.getenv("AI_LOCAL_EMBEDDING_API_KEY"));
        properties.getQdrant().setBaseUrl("http://127.0.0.1:16333");
        properties.getQdrant().setCollection(args[0]);
        properties.getEmbedding().setLocalCollection(args[1]);
        MemoryJdbc jdbc = new MemoryJdbc();
        Map<String, Double> counters = new HashMap<>();
        AiKnowledgeMetrics metrics = new AiKnowledgeMetrics(jdbc, new KnowledgeSyncProperties()) {
            @Override public void add(String name, double value) { counters.merge(name, value, Double::sum); }
        };
        SiliconFlowClient remote = new SiliconFlowClient(properties, metrics, "", 0) {
            @Override public boolean isEmbeddingConfigured() { return true; }
            @Override public List<float[]> embed(List<String> texts) {
                List<float[]> result = new ArrayList<>();
                for (String text : texts) { float[] vector = new float[1024]; vector[0] = 1; result.add(vector); }
                return result;
            }
        };
        MemoryStore store = new MemoryStore(jdbc, properties);
        QdrantClient qdrant = new QdrantClient(properties);
        LocalEmbeddingClient local = new LocalEmbeddingClient(properties);
        KnowledgeIndexWorker worker = new KnowledgeIndexWorker(store, remote, qdrant, properties, new KnowledgeSyncProperties(), metrics, local);
        var selector = KnowledgeIndexWorker.class.getDeclaredMethod("shouldUseLocal");
        selector.setAccessible(true);
        for (long count : List.of(299L, 300L, 301L, 1000L)) {
            jdbc.pending = count;
            require((boolean) selector.invoke(worker) == (count > 300), "Threshold boundary " + count);
        }
        jdbc.pending = 300;
        worker.processSource("faq", 900000001L);
        require(store.activated && counters.getOrDefault("embedding.remote_chunks", 0d) == 1, "300 routes remote");
        jdbc.pending = 301;
        worker.processSource("faq", 900000001L);
        require(counters.getOrDefault("embedding.local_chunks", 0d) == 1, "301 routes local GPU");
        require(jdbc.cache.size() == 2, "Remote and local cache keys isolated");
        var query = local.embedQuery("字幕与音频").get(0);
        require(qdrant.local().search(query, 5).stream().anyMatch(hit -> hit.getChunkId() == 900000002L), "Local BGE query retrieves local GPU point");
        jdbc.cache.clear();
        LocalEmbeddingClient unavailable = new LocalEmbeddingClient(properties) {
            @Override public List<float[]> embed(List<String> texts) { return List.of(); }
        };
        KnowledgeIndexWorker fallback = new KnowledgeIndexWorker(store, remote, qdrant, properties, new KnowledgeSyncProperties(), metrics, unavailable);
        fallback.processSource("faq", 900000001L);
        require(counters.getOrDefault("embedding.local_fallback", 0d) == 1, "Local failure falls back remote");
        qdrant.deleteRevision(900000001L);
        require(qdrant.local().search(query, 5).isEmpty(), "Revision cleanup removes local points");
        RetrievalService retrieval = new RetrievalService(properties, remote, qdrant, null, null);
        var fusion = RetrievalService.class.getDeclaredMethod("fuse", List.class, int.class);
        fusion.setAccessible(true);
        var first = candidate(1L, "only BGE", 999d);
        var common = candidate(2L, "shared evidence", 0.01d);
        var third = candidate(3L, "only Qwen", 0.001d);
        @SuppressWarnings("unchecked")
        var fused = (List<SiliconFlowClient.ScoredChunk>) fusion.invoke(retrieval,
                List.of(List.of(first, common), List.of(third, common)), 10);
        require(fused.size() == 3 && fused.get(0).getCandidate().getChunkId() == 2L,
                "RRF deduplicates shared evidence and does not compare raw model scores");
        System.out.println("PASS: 299/300/301/1000 selection, real GPU local indexing/search, isolated cache, remote-stub fallback and dual-space cleanup");
        System.out.println("PASS: cross-space RRF fusion and shared-evidence deduplication");
        System.out.println("No production database or remote paid provider used; only dedicated temporary Qdrant collections written.");
    }

    static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }

    static SiliconFlowClient.ChunkCandidate candidate(long id, String content, double score) {
        var candidate = new SiliconFlowClient.ChunkCandidate(id, content, "test", score);
        candidate.setSourceKind("faq");
        candidate.setSourceId(id);
        return candidate;
    }
}
