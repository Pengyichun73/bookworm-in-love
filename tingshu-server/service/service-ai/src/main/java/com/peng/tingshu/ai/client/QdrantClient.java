package com.peng.tingshu.ai.client;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.config.AiProperties;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class QdrantClient {
    public static final String PIPELINE = "bookworm-kb-v2";
    private final AiProperties properties;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private volatile boolean collectionReady;
    private volatile QdrantClient localClient;
    private volatile QdrantClient localSpaceClient;

    public QdrantClient(AiProperties properties) {
        this.properties = properties;
    }

    public boolean isLocalAvailable() {
        return isAvailable() && properties.isLocalEmbeddingConfigured();
    }

    public synchronized QdrantClient local() {
        if (!isLocalAvailable()) throw new IllegalStateException("Local vector space is not configured");
        if (localClient == null) {
            AiProperties localProperties = new AiProperties();
            var target = localProperties.getQdrant();
            var source = properties.getQdrant();
            target.setBaseUrl(source.getBaseUrl());
            target.setApiKey(source.getApiKey());
            target.setTimeoutSeconds(source.getTimeoutSeconds());
            target.setVectorSize(properties.getEmbedding().getDimensions());
            target.setCollection(properties.getEmbedding().getLocalCollection());
            localClient = new QdrantClient(localProperties);
        }
        return localClient;
    }

    public boolean isAvailable() {
        return properties.getQdrant() != null && properties.getQdrant().getBaseUrl() != null
                && !properties.getQdrant().getBaseUrl().isBlank();
    }

    public void ensureCollection() {
        verifyCollection(true);
    }

    private synchronized void verifyCollection(boolean allowCreation) {
        if (collectionReady) return;
        if (!isAvailable()) throw new IllegalStateException("Qdrant is not configured");
        var config = properties.getQdrant();
        HttpResponse<String> exists = send("GET", "", null);
        if (exists.statusCode() == 404) {
            if (!allowCreation) throw new IllegalStateException("Qdrant collection is not initialized");
            checked(send("PUT", "", JSON.toJSONString(Map.of("vectors", Map.of("size", config.getVectorSize(), "distance", "Cosine")))));
        } else {
            JSONObject result = checked(exists).getJSONObject("result");
            JSONObject vectors = result.getJSONObject("config").getJSONObject("params").getJSONObject("vectors");
            if (!Integer.valueOf(config.getVectorSize()).equals(vectors.getInteger("size")) || !"Cosine".equals(vectors.getString("distance"))) {
                throw new IllegalStateException("Qdrant collection dimensions or distance mismatch");
            }
        }
        collectionReady = true;
    }

    public void upsert(String pointId, float[] vector, JSONObject payload) {
        ensureCollection();
        if (vector == null || vector.length != properties.getQdrant().getVectorSize()) {
            throw new IllegalArgumentException("Embedding dimensions mismatch");
        }
        payload.put("pipeline", PIPELINE);
        JSONObject result = checked(send("PUT", "/points?wait=true", JSON.toJSONString(Map.of("points", List.of(Map.of("id", pointId, "vector", vector, "payload", payload))))));
        requireCompleted(result);
    }

    public void deleteRevision(long revision) {
        Map<String, Object> filter = Map.of("must", List.of(match("pipeline", PIPELINE), match("revisionId", revision)));
        deleteIfPresent(filter);
        if (countIfPresent(revision) != 0) throw DependencyFailure.temporary("qdrant_revision_remaining");
        QdrantClient localSpace = distinctLocalSpace();
        if (localSpace != null) {
            localSpace.deleteIfPresent(filter);
            if (localSpace.countIfPresent(revision) != 0) throw DependencyFailure.temporary("qdrant_revision_remaining");
        }
    }

    private QdrantClient distinctLocalSpace() {
        var embedding = properties.getEmbedding();
        var qdrant = properties.getQdrant();
        if (embedding == null || qdrant == null || qdrant.getBaseUrl() == null || qdrant.getBaseUrl().isBlank()) return null;
        String localCollection = embedding.getLocalCollection();
        if (localCollection == null || localCollection.isBlank() || localCollection.equals(qdrant.getCollection())) return null;
        if (localSpaceClient == null) {
            AiProperties localProperties = new AiProperties();
            var target = localProperties.getQdrant();
            target.setBaseUrl(qdrant.getBaseUrl());
            target.setApiKey(qdrant.getApiKey());
            target.setTimeoutSeconds(qdrant.getTimeoutSeconds());
            target.setVectorSize(embedding.getDimensions() == null ? qdrant.getVectorSize() : embedding.getDimensions());
            target.setCollection(localCollection);
            localProperties.getEmbedding().setLocalCollection(localCollection);
            localSpaceClient = new QdrantClient(localProperties);
        }
        return localSpaceClient;
    }

    private void deleteIfPresent(Map<String, Object> filter) {
        if (!collectionExists()) return;
        delete(filter);
    }

    private long countIfPresent(long revision) {
        return collectionExists() ? countRevision(revision) : 0;
    }

    private boolean collectionExists() {
        HttpResponse<String> response = send("GET", "", null);
        if (response.statusCode() == 404) return false;
        checked(response);
        return true;
    }

    public long countRevision(long revision) {
        ensureCollection();
        JSONObject result = checked(send("POST", "/points/count", JSON.toJSONString(Map.of(
                "exact", true, "filter", Map.of("must", List.of(match("pipeline", PIPELINE), match("revisionId", revision)))))));
        return result.getJSONObject("result").getLongValue("count");
    }

    public void upsertBatch(List<Map<String, Object>> points) {
        if (points.isEmpty()) return;
        if (points.size() > 32) throw new IllegalArgumentException("Vector batch too large");
        for (var point : points) {
            if (!(point.get("vector") instanceof float[] vector) || vector.length != properties.getQdrant().getVectorSize()) {
                throw new IllegalArgumentException("Embedding dimensions mismatch");
            }
        }
        ensureCollection();
        requireCompleted(checked(send("PUT", "/points?wait=true", JSON.toJSONString(Map.of("points", points)))));
        var ids = points.stream().map(point -> point.get("id")).toList();
        JSONObject response = checked(send("POST", "/points", JSON.toJSONString(Map.of("ids", ids, "with_payload", true, "with_vector", false))));
        JSONArray returned = response.getJSONArray("result");
        if (returned == null || returned.size() != points.size()) throw new IllegalStateException("Batch vector readback incomplete");
        Map<String, JSONObject> actual = new java.util.HashMap<>();
        for (int index = 0; index < returned.size(); index++) {
            JSONObject point = returned.getJSONObject(index);
            actual.put(point.getString("id"), point.getJSONObject("payload"));
        }
        for (var point : points) {
            JSONObject expected = JSON.parseObject(JSON.toJSONString(point.get("payload")));
            JSONObject payload = actual.get(String.valueOf(point.get("id")));
            if (payload == null || !expected.equals(payload)) throw new IllegalStateException("Batch vector payload mismatch");
        }
    }

    public void deleteLegacyDocument(long documentId) {
        delete(Map.of("must", List.of(match("documentId", documentId), Map.of("is_empty", Map.of("key", "pipeline")))));
    }

    private void delete(Map<String, Object> filter) {
        ensureCollection();
        requireCompleted(checked(send("POST", "/points/delete?wait=true", JSON.toJSONString(Map.of("filter", filter)))));
    }

    public List<Hit> search(float[] vector, int limit) {
        return search(vector, limit, null, 0);
    }

    public List<Hit> search(float[] vector, int limit, Long trackId, int offset) {
        if (!isAvailable()) throw new IllegalStateException("Qdrant is not configured");
        if (vector == null) throw new IllegalArgumentException("Embedding is required");
        verifyCollection(false);
        Map<String, Object> filter = new java.util.LinkedHashMap<>();
        filter.put("must", List.of(match("pipeline", PIPELINE)));
        if (trackId != null) filter.put("should", List.of(match("sourceKind", "faq"), match("sourceKind", "album"), match("sourceKind", "track"),
                Map.of("must", List.of(match("sourceKind", "transcript"), match("sourceId", trackId)))));
        JSONObject body = checked(send("POST", "/points/search", JSON.toJSONString(Map.of("vector", vector, "limit", limit,
                "offset", offset, "with_payload", true, "filter", filter))));
        JSONArray rows = body.getJSONArray("result");
        if (rows == null) throw new IllegalStateException("Qdrant search response invalid");
        List<Hit> hits = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            JSONObject row = rows.getJSONObject(index);
            if (row == null) throw new IllegalStateException("Qdrant search hit invalid");
            JSONObject payload = row.getJSONObject("payload");
            Double score = row.getDouble("score");
            if (payload == null || score == null || !Double.isFinite(score)
                    || row.getString("id") == null || payload.getLong("chunkId") == null) {
                throw new IllegalStateException("Qdrant search hit invalid");
            }
            hits.add(new Hit(row.getString("id"), score, payload.getLong("chunkId"), payload.getString("title"), payload.getString("content")));
        }
        return hits;
    }

    private Map<String, Object> match(String key, Object value) {
        return Map.of("key", key, "match", Map.of("value", value));
    }

    private HttpResponse<String> send(String method, String suffix, String body) {
        var config = properties.getQdrant();
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(config.getBaseUrl().replaceAll("/$", "") + "/collections/" + config.getCollection() + suffix))
                    .timeout(Duration.ofSeconds(config.getTimeoutSeconds())).header("Content-Type", "application/json");
            if (config.getApiKey() != null && !config.getApiKey().isBlank()) request.header("api-key", config.getApiKey());
            return CancellableHttp.send(http, request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.util.concurrent.CancellationException cancelled) {
            throw cancelled;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("Qdrant request interrupted");
        } catch (java.io.IOException failure) {
            collectionReady = false;
            throw DependencyFailure.transport("qdrant", failure);
        } catch (Exception failure) {
            collectionReady = false;
            throw new IllegalStateException("Qdrant transport failure", failure);
        }
    }

    private JSONObject checked(HttpResponse<String> response) {
        if (response.statusCode() / 100 != 2) {
            collectionReady = false;
            throw DependencyFailure.http("qdrant", response);
        }
        JSONObject body = JSON.parseObject(response.body());
        if (body == null || !"ok".equals(body.getString("status"))) throw new IllegalStateException("Qdrant operation rejected");
        return body;
    }

    private void requireCompleted(JSONObject body) {
        JSONObject result = body.getJSONObject("result");
        if (result == null) throw DependencyFailure.permanent("qdrant_write_contract", null);
        if ("acknowledged".equals(result.getString("status"))) throw DependencyFailure.temporary("qdrant_write_incomplete");
        if (!"completed".equals(result.getString("status"))) throw DependencyFailure.permanent("qdrant_write_contract", null);
    }

    @Getter
    @AllArgsConstructor
    public static class Hit {
        private final String pointId;
        private final double score;
        private final Long chunkId;
        private final String title;
        private final String content;
    }
}
