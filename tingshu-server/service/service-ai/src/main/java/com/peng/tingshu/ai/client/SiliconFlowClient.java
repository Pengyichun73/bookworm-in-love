package com.peng.tingshu.ai.client;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;

/**
 * 硅基流动 Embedding / Rerank 客户端，使用 JDK HttpClient，避免新增 SDK 依赖。
 */
@Slf4j
@Component
public class SiliconFlowClient {

    private final AiProperties properties;
    private final HttpClient httpClient;
    private final com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics;

    public SiliconFlowClient(AiProperties properties, com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics,
                             @Value("${ai.provider-proxy.host:}") String proxyHost,
                             @Value("${ai.provider-proxy.port:0}") int proxyPort) {
        this.properties = properties;
        this.metrics = metrics;
        var builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10));
        if (!proxyHost.isBlank()) {
            if (proxyPort < 1 || proxyPort > 65535) throw new IllegalArgumentException("AI provider proxy port invalid");
            builder.proxy(java.net.ProxySelector.of(new java.net.InetSocketAddress(proxyHost, proxyPort)));
        }
        this.httpClient = builder.build();
    }

    public boolean isEmbeddingConfigured() {
        var execution = com.peng.tingshu.ai.service.AiExecution.current();
        return properties.isEmbeddingConfigured() && (execution == null || execution.providersAllowed());
    }

    public boolean isRerankConfigured() {
        var execution = com.peng.tingshu.ai.service.AiExecution.current();
        return properties.isRerankConfigured() && (execution == null || execution.providersAllowed());
    }

    public List<float[]> embed(List<String> texts) {
        if (!isEmbeddingConfigured() || texts == null || texts.isEmpty()) {
            return new ArrayList<>();
        }

        AiProperties.Embedding config = properties.getEmbedding();
        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("input", texts);
        body.put("dimensions", config.getDimensions());
        body.put("encoding_format", "float");

        JSONObject response = post(config.getBaseUrl() + "/embeddings", config.getApiKey(), body, config.getTimeoutSeconds());
        List<float[]> vectors = new ArrayList<>();
        JSONArray data = response == null ? null : response.getJSONArray("data");
        if (data == null) {
            return vectors;
        }
        if (data.size() != texts.size()) return List.of();
        vectors.addAll(java.util.Collections.nCopies(texts.size(), null));
        for (int i = 0; i < data.size(); i++) {
            JSONObject item = data.getJSONObject(i);
            Integer position = item.getInteger("index");
            JSONArray embedding = item.getJSONArray("embedding");
            if (position == null || position < 0 || position >= texts.size() || vectors.get(position) != null
                    || embedding == null || embedding.size() != config.getDimensions()) return List.of();
            float[] vector = new float[embedding.size()];
            for (int j = 0; j < embedding.size(); j++) {
                vector[j] = embedding.getFloatValue(j);
                if (!Float.isFinite(vector[j])) return List.of();
            }
            vectors.set(position, vector);
        }
        return vectors;
    }

    public float[] embedOne(String text) {
        List<float[]> vectors = embed(List.of(text));
        return vectors.isEmpty() ? null : vectors.get(0);
    }

    public List<ScoredChunk> rerank(String query, List<ChunkCandidate> candidates) {
        if (!isRerankConfigured() || candidates == null || candidates.isEmpty()) {
            return new ArrayList<>();
        }

        AiProperties.Rerank config = properties.getRerank();
        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("query", query);
        JSONArray documents = new JSONArray();
        candidates.forEach(candidate -> documents.add(candidate.getContent()));
        body.put("documents", documents);
        body.put("top_n", Math.min(config.getTopN(), candidates.size()));
        body.put("return_documents", false);

        JSONObject response = post(config.getBaseUrl() + "/rerank", config.getApiKey(), body, config.getTimeoutSeconds());
        JSONArray results = response == null ? null : response.getJSONArray("results");
        if (results == null) {
            return new ArrayList<>();
        }

        List<ScoredChunk> scored = new ArrayList<>();
        java.util.Set<Integer> positions = new java.util.HashSet<>();
        for (int i = 0; i < results.size(); i++) {
            JSONObject item = results.getJSONObject(i);
            Integer index = item == null ? null : item.getInteger("index");
            Double score = item == null ? null : item.getDouble("relevance_score");
            if (index == null || index < 0 || index >= candidates.size() || !positions.add(index)
                    || score == null || !Double.isFinite(score) || score < 0 || score > 1) {
                log.warn("重排响应无效，保留本次召回顺序");
                return List.of();
            }
            ChunkCandidate candidate = candidates.get(index);
            scored.add(new ScoredChunk(candidate, score));
        }
        scored.sort(Comparator.comparingDouble(ScoredChunk::getScore).reversed());
        return scored;
    }

    private JSONObject post(String url, String apiKey, JSONObject body, Integer timeoutSeconds) {
        String operation = url.endsWith("/embeddings") ? "embedding" : "rerank";
        metrics.attempted(operation);
        boolean usageRecorded = false;
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds == null ? 20 : timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                log.warn("硅基流动请求失败, status={}, url={}", response.statusCode(), url);
                return null;
            }
            JSONObject result = JSON.parseObject(response.body());
            JSONObject usage = result == null ? null : result.getJSONObject("usage");
            metrics.usage(operation, usage == null ? null : usage.getLong("total_tokens"), 0L);
            usageRecorded = true;
            return result;
        } catch (Exception e) {
            log.warn("硅基流动请求异常, url={}", url, e);
            return null;
        } finally {
            if (!usageRecorded) metrics.usage(operation, null, null);
        }
    }

    @lombok.Getter
    @lombok.RequiredArgsConstructor
    public static class ChunkCandidate {
        private final Long chunkId;
        private final String content;
        private final String title;
        private final Double vectorScore;
        @lombok.Setter
        private String sourceKind;
        @lombok.Setter
        private Long sourceId;
    }

    @lombok.Getter
    @lombok.AllArgsConstructor
    public static class ScoredChunk {
        private final ChunkCandidate candidate;
        private final double score;
    }
}
