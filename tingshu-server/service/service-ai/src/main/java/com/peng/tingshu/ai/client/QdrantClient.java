package com.peng.tingshu.ai.client;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.config.AiProperties;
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

/**
 * Qdrant REST 客户端（/collections、/points/upsert、/points/search）。
 */
@Slf4j
@Component
public class QdrantClient {

    private final AiProperties properties;
    private final HttpClient httpClient;
    private volatile boolean collectionReady = false;

    public QdrantClient(AiProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    public boolean isAvailable() {
        return properties.getQdrant() != null && properties.getQdrant().getBaseUrl() != null;
    }

    public void ensureCollection() {
        if (collectionReady || !isAvailable()) {
            return;
        }
        AiProperties.Qdrant config = properties.getQdrant();
        try {
            HttpResponse<String> exists = send(HttpRequest.newBuilder()
                    .uri(URI.create(config.getBaseUrl() + "/collections/" + config.getCollection()))
                    .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                    .GET());
            if (exists.statusCode() / 100 == 2) {
                collectionReady = true;
                return;
            }
            JSONObject vectorParams = new JSONObject();
            vectorParams.put("size", config.getVectorSize());
            vectorParams.put("distance", "Cosine");
            JSONObject vectors = new JSONObject();
            vectors.put("vectors", vectorParams);

            JSONObject body = new JSONObject();
            body.put("vectors", vectorParams);
            send(HttpRequest.newBuilder()
                    .uri(URI.create(config.getBaseUrl() + "/collections/" + config.getCollection()))
                    .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8)));
            collectionReady = true;
        } catch (Exception e) {
            log.warn("Qdrant 集合初始化失败", e);
        }
    }

    public void upsert(Long pointId, float[] vector, JSONObject payload) {
        if (!isAvailable()) {
            return;
        }
        ensureCollection();
        AiProperties.Qdrant config = properties.getQdrant();
        JSONObject point = new JSONObject();
        point.put("id", pointId);
        point.put("vector", vector);
        point.put("payload", payload);
        JSONArray points = new JSONArray();
        points.add(point);
        JSONObject body = new JSONObject();
        body.put("points", points);

        try {
            send(HttpRequest.newBuilder()
                    .uri(URI.create(config.getBaseUrl() + "/collections/" + config.getCollection() + "/points/upsert?wait=true"))
                    .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8)));
        } catch (Exception e) {
            log.warn("Qdrant 写入失败, pointId={}", pointId, e);
        }
    }

    public List<Hit> search(float[] vector, int limit) {
        if (!isAvailable() || vector == null) {
            return new ArrayList<>();
        }
        ensureCollection();
        AiProperties.Qdrant config = properties.getQdrant();
        JSONObject body = new JSONObject();
        body.put("vector", vector);
        body.put("limit", limit);
        body.put("with_payload", true);
        try {
            HttpResponse<String> response = send(HttpRequest.newBuilder()
                    .uri(URI.create(config.getBaseUrl() + "/collections/" + config.getCollection() + "/points/search"))
                    .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8)));
            if (response.statusCode() / 100 != 2) {
                return new ArrayList<>();
            }
            JSONObject json = JSON.parseObject(response.body());
            JSONArray result = json.getJSONArray("result");
            List<Hit> hits = new ArrayList<>();
            if (result == null) {
                return hits;
            }
            for (int i = 0; i < result.size(); i++) {
                JSONObject item = result.getJSONObject(i);
                JSONObject payload = item.getJSONObject("payload");
                hits.add(new Hit(
                        item.getLong("id"),
                        item.getDoubleValue("score"),
                        payload == null ? null : payload.getLong("chunkId"),
                        payload == null ? null : payload.getString("title"),
                        payload == null ? null : payload.getString("content")
                ));
            }
            return hits;
        } catch (Exception e) {
            log.warn("Qdrant 检索失败", e);
            return new ArrayList<>();
        }
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    @Getter
    @lombok.AllArgsConstructor
    public static class Hit {
        private final Long pointId;
        private final double score;
        private final Long chunkId;
        private final String title;
        private final String content;
    }
}
