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
    private final java.util.concurrent.Semaphore embeddingSlots = new java.util.concurrent.Semaphore(2);
    private final java.util.concurrent.Semaphore backgroundSlots = new java.util.concurrent.Semaphore(1);
    private final java.util.concurrent.Semaphore rerankSlots = new java.util.concurrent.Semaphore(2);
    private final com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics;
    @org.springframework.beans.factory.annotation.Autowired
    private com.peng.tingshu.ai.service.RemoteRerankGate remoteRerank;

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
        return embed(texts, false);
    }

    public List<float[]> embedForIndexing(List<String> texts, boolean classifiedFailures) {
        return embed(texts, classifiedFailures);
    }

    private List<float[]> embed(List<String> texts, boolean classifiedFailures) {
        if (!isEmbeddingConfigured() || texts == null || texts.isEmpty()) {
            if (classifiedFailures && !isEmbeddingConfigured()) throw DependencyFailure.permanent("remote_embedding_configuration", null);
            return new ArrayList<>();
        }

        AiProperties.Embedding config = properties.getEmbedding();
        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("input", texts);
        body.put("dimensions", config.getDimensions());
        body.put("encoding_format", "float");

        JSONObject response = post(config.getBaseUrl() + "/embeddings", config.getApiKey(), body, config.getTimeoutSeconds(), classifiedFailures);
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
        var sample = remoteRerank == null ? null : remoteRerank.acquire();
        if (remoteRerank != null && sample == null) return List.of();
        try (sample) {
            return rerank(query, candidates, sample);
        }
    }

    private List<ScoredChunk> rerank(String query, List<ChunkCandidate> candidates, com.peng.tingshu.ai.service.RemoteRerankGate.Sample sample) {

        AiProperties.Rerank config = properties.getRerank();
        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("query", query);
        JSONArray documents = new JSONArray();
        candidates.forEach(candidate -> documents.add(candidate.getContent()));
        body.put("documents", documents);
        body.put("top_n", Math.min(config.getTopN(), candidates.size()));
        body.put("return_documents", false);

        JSONObject response = post(config.getBaseUrl() + "/rerank", config.getApiKey(), body, config.getTimeoutSeconds(), false, sample);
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
        if (sample != null && !scored.isEmpty()) sample.outcome(com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.VALID);
        return scored;
    }

    private JSONObject post(String url, String apiKey, JSONObject body, Integer timeoutSeconds) {
        return post(url, apiKey, body, timeoutSeconds, false);
    }

    private JSONObject post(String url, String apiKey, JSONObject body, Integer timeoutSeconds, boolean classifiedFailures) {
        return post(url, apiKey, body, timeoutSeconds, classifiedFailures, null);
    }

    private JSONObject post(String url, String apiKey, JSONObject body, Integer timeoutSeconds, boolean classifiedFailures,
                            com.peng.tingshu.ai.service.RemoteRerankGate.Sample sample) {
        String operation = url.endsWith("/embeddings") ? "embedding" : "rerank";
        boolean background = "embedding".equals(operation) && com.peng.tingshu.ai.service.AiExecution.current() == null;
        if (background && !backgroundSlots.tryAcquire()) {
            if (classifiedFailures) throw DependencyFailure.temporary("remote_embedding_capacity");
            return null;
        }
        var slots = "embedding".equals(operation) ? embeddingSlots : rerankSlots;
        if (!slots.tryAcquire()) {
            if (background) backgroundSlots.release();
            metrics.add(operation + ".capacity_rejected", 1);
            if (sample != null) sample.outcome(com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.REJECTED);
            if (classifiedFailures) throw DependencyFailure.temporary("remote_embedding_capacity");
            return null;
        }
        try {
            return postWithPermit(url, apiKey, body, timeoutSeconds, operation, classifiedFailures, sample);
        } finally {
            slots.release();
            if (background) backgroundSlots.release();
        }
    }

    private JSONObject postWithPermit(String url, String apiKey, JSONObject body, Integer timeoutSeconds, String operation, boolean classifiedFailures,
                                      com.peng.tingshu.ai.service.RemoteRerankGate.Sample sample) {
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
            HttpResponse<String> response = CancellableHttp.send(httpClient, request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                if (sample != null) sample.outcome(response.statusCode() == 429
                        ? com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.RATE_LIMITED : response.statusCode() >= 500
                        ? com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.SERVER_ERROR : com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.INVALID);
                if (classifiedFailures) throw DependencyFailure.http("remote_embedding", response);
                log.warn("硅基流动请求失败, status={}, url={}", response.statusCode(), url);
                return null;
            }
            JSONObject result = JSON.parseObject(response.body());
            JSONObject usage = result == null ? null : result.getJSONObject("usage");
            metrics.usage(operation, usage == null ? null : usage.getLong("total_tokens"), 0L);
            usageRecorded = true;
            return result;
        } catch (java.util.concurrent.CancellationException cancelled) {
            if (sample != null) sample.outcome(com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.CANCELLED);
            throw cancelled;
        } catch (InterruptedException interrupted) {
            if (sample != null) sample.outcome(com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.CANCELLED);
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("Remote inference interrupted");
        } catch (DependencyFailure failure) {
            throw failure;
        } catch (java.io.IOException failure) {
            if (sample != null) sample.outcome(failure instanceof java.net.http.HttpTimeoutException
                    ? com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.TIMEOUT : com.peng.tingshu.ai.service.RemoteRerankGate.Outcome.TRANSPORT);
            if (classifiedFailures) throw DependencyFailure.transport("remote_embedding", failure);
            return null;
        } catch (Exception e) {
            if (classifiedFailures) throw DependencyFailure.permanent("remote_embedding_contract", e);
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
        private final Long revisionId;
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
