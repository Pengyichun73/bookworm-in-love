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
        AiProperties.Embedding config = properties.getEmbedding();
        int batch = 32;
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < texts.size(); i += batch) {
            List<String> sub = texts.subList(i, Math.min(texts.size(), i + batch));
            List<float[]> part = call(sub, config);
            if (part.size() != sub.size()) return List.of();
            out.addAll(part);
        }
        return out;
    }

    public List<float[]> embedQuery(String question) {
        return embed(List.of(PromptTemplate.EMBEDDING_QUERY.render(Map.of("question", String.valueOf(question)))));
    }

    private List<float[]> call(List<String> texts, AiProperties.Embedding config) {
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
                    .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8));
            if (config.getLocalApiKey() != null && !config.getLocalApiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + config.getLocalApiKey());
            }
            HttpRequest req = builder.build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return List.of();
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
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("Local embedding interrupted");
        } catch (Exception e) {
            log.warn("local embed failed", e);
            return List.of();
        }
    }
}
