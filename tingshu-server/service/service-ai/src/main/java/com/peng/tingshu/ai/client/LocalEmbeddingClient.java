package com.peng.tingshu.ai.client;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.prompt.PromptTemplate;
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
public class LocalEmbeddingClient {

    private final AiProperties properties;
    private final HttpClient httpClient;
    private final java.util.concurrent.Semaphore background = new java.util.concurrent.Semaphore(1);

    public LocalEmbeddingClient(AiProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public boolean isConfigured() {
        var execution = com.peng.tingshu.ai.service.AiExecution.current();
        return properties.isLocalEmbeddingConfigured() && (execution == null || execution.providersAllowed());
    }

    public List<float[]> embed(List<String> texts) {
        if (!isConfigured() || texts == null || texts.isEmpty()) return new ArrayList<>();
        if (!background.tryAcquire()) throw new IllegalStateException("Local background embedding capacity exhausted");
        try {
            return embed(texts, "background");
        } finally {
            background.release();
        }
    }

    public List<float[]> embedForIndexing(List<String> texts, boolean classifiedFailures) {
        if (!classifiedFailures) return embed(texts);
        if (!isConfigured()) throw DependencyFailure.permanent("local_embedding_configuration", null);
        if (!background.tryAcquire()) throw DependencyFailure.temporary("local_embedding_capacity");
        try {
            return embed(texts, "background", true);
        } finally {
            background.release();
        }
    }

    private List<float[]> embed(List<String> texts, String workload) {
        return embed(texts, workload, false);
    }

    private List<float[]> embed(List<String> texts, String workload, boolean classifiedFailures) {
        if (!isConfigured() || texts == null || texts.isEmpty()) return new ArrayList<>();
        AiProperties.Embedding config = properties.getEmbedding();
        int batch = 32;
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < texts.size(); i += batch) {
            List<String> sub = texts.subList(i, Math.min(texts.size(), i + batch));
            List<float[]> part = call(sub, config, workload, classifiedFailures);
            if (part.size() != sub.size()) return List.of();
            out.addAll(part);
        }
        return out;
    }

    public List<float[]> embedQuery(String question) {
        return embed(List.of(PromptTemplate.EMBEDDING_QUERY.render(Map.of("question", String.valueOf(question)))), "query");
    }

    public List<String> splitTokens(String prefix, String text, int maxTokens, int overlapTokens, boolean preserveLines) {
        if (!isConfigured()) throw new IllegalStateException("Local tokenizer is not configured");
        var config = properties.getEmbedding();
        try {
            var builder = HttpRequest.newBuilder(URI.create(config.getLocalBaseUrl().replaceAll("/+$", "") + "/chunks"))
                    .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json");
            if (config.getLocalApiKey() != null && !config.getLocalApiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + config.getLocalApiKey());
            }
            var request = builder.POST(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(Map.of(
                    "model", config.getLocalModel(), "prefix", prefix, "text", text,
                    "max_tokens", maxTokens, "overlap_tokens", overlapTokens, "preserve_lines", preserveLines)), StandardCharsets.UTF_8)).build();
            var response = CancellableHttp.send(httpClient, request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("Tokenizer HTTP " + response.statusCode());
            var payload = JSON.parseObject(response.body());
            if (!config.getLocalModel().equals(payload.getString("model")) || !"bge-offset-v1".equals(payload.getString("strategy"))) {
                throw new IllegalStateException("Tokenizer contract mismatch");
            }
            var chunks = payload.getJSONArray("chunks");
            if (chunks == null || chunks.isEmpty() || chunks.size() > 16000) throw new IllegalStateException("Invalid token chunks");
            List<String> result = new ArrayList<>();
            for (int index = 0; index < chunks.size(); index++) {
                var chunk = chunks.getJSONObject(index);
                Integer count = chunk.getInteger("tokens");
                String content = chunk.getString("text");
                if (count == null || count < 1 || count > maxTokens || content == null || content.isBlank()
                        || content.length() > 16000 || !content.startsWith(prefix)) throw new IllegalStateException("Invalid tokenizer result");
                result.add(content);
            }
            return result;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("Tokenizer interrupted");
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Tokenizer unavailable", failure);
        }
    }

    public int countTokens(String text) {
        if (!isConfigured() || text == null || text.isBlank() || text.length() > 64000) {
            throw new IllegalStateException("Local token count unavailable");
        }
        var config = properties.getEmbedding();
        try {
            var builder = HttpRequest.newBuilder(URI.create(config.getLocalBaseUrl().replaceAll("/+$", "") + "/token-count"))
                    .timeout(Duration.ofSeconds(3)).header("Content-Type", "application/json");
            if (config.getLocalApiKey() != null && !config.getLocalApiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + config.getLocalApiKey());
            }
            var request = builder.POST(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(Map.of(
                    "model", config.getLocalModel(), "text", text)), StandardCharsets.UTF_8)).build();
            var response = CancellableHttp.send(httpClient, request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("Token count HTTP " + response.statusCode());
            var payload = JSON.parseObject(response.body());
            Integer count = payload.getInteger("tokens");
            if (!config.getLocalModel().equals(payload.getString("model")) || !"bge-token-count-v1".equals(payload.getString("strategy"))
                    || count == null || count < 1 || count > 256000) throw new IllegalStateException("Invalid token count");
            return count;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("Token count interrupted");
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Token count unavailable", failure);
        }
    }

    private List<float[]> call(List<String> texts, AiProperties.Embedding config, String workload, boolean classifiedFailures) {
        JSONObject body = new JSONObject();
        body.put("model", config.getLocalModel());
        body.put("input", texts);
        body.put("dimensions", config.getDimensions());
        body.put("encoding_format", "float");
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(config.getLocalBaseUrl().replaceAll("/+$", "") + "/embeddings"))
                    .timeout(Duration.ofSeconds(Math.max(60, config.getTimeoutSeconds() * 2)))
                    .header("Content-Type", "application/json")
                    .header("X-Embedding-Workload", workload)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8));
            if (config.getLocalApiKey() != null && !config.getLocalApiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + config.getLocalApiKey());
            }
            HttpRequest req = builder.build();
            HttpResponse<String> resp = CancellableHttp.send(httpClient, req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                if (classifiedFailures) throw DependencyFailure.http("local_embedding", resp);
                return List.of();
            }
            JSONArray data = JSON.parseObject(resp.body()).getJSONArray("data");
            if (data == null || data.size() != texts.size()) return List.of();
            List<float[]> vecs = new ArrayList<>(java.util.Collections.nCopies(texts.size(), null));
            for (int i = 0; i < data.size(); i++) {
                JSONObject item = data.getJSONObject(i);
                Integer index = item.getInteger("index");
                JSONArray emb = item.getJSONArray("embedding");
                if (index == null || index < 0 || index >= texts.size() || vecs.get(index) != null
                        || emb == null || emb.size() != config.getDimensions()) return List.of();
                float[] vector = new float[emb.size()];
                for (int dimension = 0; dimension < emb.size(); dimension++) {
                    if (!(emb.get(dimension) instanceof Number)) return List.of();
                    vector[dimension] = emb.getFloatValue(dimension);
                    if (!Float.isFinite(vector[dimension])) return List.of();
                }
                vecs.set(index, vector);
            }
            return vecs;
        } catch (java.util.concurrent.CancellationException cancelled) {
            throw cancelled;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("Local embedding interrupted");
        } catch (DependencyFailure failure) {
            throw failure;
        } catch (java.io.IOException failure) {
            if (classifiedFailures) throw DependencyFailure.transport("local_embedding", failure);
            return List.of();
        } catch (Exception e) {
            if (classifiedFailures) throw DependencyFailure.permanent("local_embedding_contract", e);
            log.warn("local embed failed", e);
            return List.of();
        }
    }
}
