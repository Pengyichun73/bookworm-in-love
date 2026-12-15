package com.peng.tingshu.ai.client;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@Component
public class KnowledgeSearchClient {
    private final KnowledgeRetrievalProperties config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private volatile boolean ready;

    public KnowledgeSearchClient(KnowledgeRetrievalProperties config) {
        this.config = config;
    }

    public List<Long> search(String question, int limit, Long trackId) {
        if (question == null || question.isBlank() || limit < 1) throw new IllegalArgumentException("Invalid BM25 query");
        List<Object> filters = new ArrayList<>();
        if (trackId != null) {
            var nonTrack = Map.of("bool", Map.of("must_not", Map.of("terms", Map.of("source_kind", List.of("track", "transcript")))));
            var selectedTrack = Map.of("bool", Map.of("filter", List.of(
                    Map.of("terms", Map.of("source_kind", List.of("track", "transcript"))),
                    Map.of("term", Map.of("source_id", trackId)))));
            filters.add(Map.of("bool", Map.of("should", List.of(nonTrack, selectedTrack), "minimum_should_match", 1)));
        }
        var query = Map.of("bool", Map.of("must", Map.of("multi_match", Map.of("query", question,
                "fields", List.of("title^2", "content"), "type", "best_fields")), "filter", filters));
        JSONObject response = send("POST", "/_search", JSON.toJSONString(Map.of("size", Math.min(200, limit),
                "track_total_hits", false, "_source", false, "query", query,
                "sort", List.of(Map.of("_score", "desc"), Map.of("chunk_id", "asc")))));
        Object timedOut = response.get("timed_out");
        JSONObject shards = response.getJSONObject("_shards");
        Object failedShards = shards == null ? null : shards.get("failed");
        JSONObject hits = response.getJSONObject("hits");
        var rows = hits == null ? null : hits.getJSONArray("hits");
        if (!(timedOut instanceof Boolean) || !(failedShards instanceof Number) || rows == null) {
            throw DependencyFailure.permanent("bm25_response_contract", null);
        }
        if ((Boolean) timedOut || ((Number) failedShards).intValue() > 0) {
            throw DependencyFailure.temporary("bm25_search_incomplete");
        }
        var ids = new ArrayList<Long>(rows.size());
        var unique = new HashSet<Long>();
        for (Object row : rows) {
            if (!(row instanceof JSONObject item)) throw DependencyFailure.permanent("bm25_response_contract", null);
            String rawId = item.getString("_id");
            if (rawId == null || !rawId.matches("[1-9][0-9]{0,18}")) {
                throw DependencyFailure.permanent("bm25_response_contract", null);
            }
            long id;
            try {
                id = Long.parseLong(rawId);
            } catch (NumberFormatException invalid) {
                throw DependencyFailure.permanent("bm25_response_contract", invalid);
            }
            if (!unique.add(id)) throw DependencyFailure.permanent("bm25_response_contract", null);
            ids.add(id);
        }
        return List.copyOf(ids);
    }

    public synchronized void ensureIndex() {
        if (ready) return;
        JSONObject expected;
        try (var input = new ClassPathResource("knowledge/bm25-index.json").getInputStream()) {
            expected = JSON.parseObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Missing BM25 mapping", failure);
        }
        send("PUT", "", expected.toJSONString(), true);
        JSONObject mapping = send("GET", "/_mapping", null).getJSONObject(config.getBm25().getIndex()).getJSONObject("mappings");
        if (!expected.getJSONObject("mappings").equals(mapping)) throw new IllegalStateException("BM25 mapping differs; use a new index");
        ready = true;
    }

    public void upsert(List<Map<String, Object>> rows) {
        if (rows.isEmpty()) return;
        ensureIndex();
        StringBuilder bulk = new StringBuilder();
        for (var row : rows) {
            bulk.append(JSON.toJSONString(Map.of("index", Map.of("_id", row.get("chunk_id"))))).append('\n');
            bulk.append(JSON.toJSONString(row)).append('\n');
        }
        JSONObject result = send("POST", "/_bulk", bulk.toString());
        var items = result.getJSONArray("items");
        if (items == null || items.size() != rows.size()) throw DependencyFailure.permanent("bm25_bulk_contract", null);
        DependencyFailure rejected = null;
        for (int index = 0; index < items.size(); index++) {
            var item = items.getJSONObject(index).getJSONObject("index");
            if (item == null || item.getInteger("status") == null) throw DependencyFailure.permanent("bm25_bulk_contract", null);
            int status = item.getIntValue("status");
            if (status / 100 == 2) continue;
            var failure = DependencyFailure.status("bm25_bulk", status);
            if (!failure.retryable()) throw failure;
            rejected = failure;
        }
        if (rejected != null) throw rejected;
        if (result.getBooleanValue("errors")) throw DependencyFailure.permanent("bm25_bulk_contract", null);
    }

    public void deleteRevision(long revision) {
        ensureIndex();
        JSONObject result = send("POST", "/_delete_by_query?conflicts=proceed", JSON.toJSONString(Map.of(
                "query", Map.of("term", Map.of("revision_id", revision)))));
        if (result.getBooleanValue("timed_out") || result.getIntValue("version_conflicts") > 0
                || result.getJSONArray("failures") == null || !result.getJSONArray("failures").isEmpty()) {
            var failures = result.getJSONArray("failures");
            if (failures == null) throw DependencyFailure.permanent("bm25_cleanup_contract", null);
            if (failures != null) {
                for (int index = 0; index < failures.size(); index++) {
                    Integer status = failures.getJSONObject(index).getInteger("status");
                    if (status == null) throw DependencyFailure.permanent("bm25_cleanup_contract", null);
                    var failure = DependencyFailure.status("bm25_cleanup", status);
                    if (!failure.retryable()) throw failure;
                }
            }
            throw DependencyFailure.temporary("bm25_cleanup_incomplete");
        }
    }

    private JSONObject send(String method, String path, String body) {
        return send(method, path, body, false);
    }

    private JSONObject send(String method, String path, String body, boolean allowExisting) {
        var settings = config.getBm25();
        if (settings.getBaseUrl() == null || settings.getBaseUrl().isBlank()) throw new IllegalStateException("BM25 endpoint missing");
        try {
            var builder = HttpRequest.newBuilder(URI.create(settings.getBaseUrl().replaceAll("/+$", "") + "/" + settings.getIndex() + path))
                    .timeout(Duration.ofSeconds(settings.getTimeoutSeconds()))
                    .header("Content-Type", path.startsWith("/_bulk") ? "application/x-ndjson" : "application/json");
            if (settings.getApiKey() != null && !settings.getApiKey().isBlank()) builder.header("Authorization", "ApiKey " + settings.getApiKey());
            var response = CancellableHttp.send(http, builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(), HttpResponse.BodyHandlers.ofString());
            if (allowExisting && response.statusCode() == 400) {
                try {
                    var existing = JSON.parseObject(response.body());
                    if (existing != null && existing.getJSONObject("error") != null
                            && "resource_already_exists_exception".equals(existing.getJSONObject("error").getString("type"))) return existing;
                } catch (com.alibaba.fastjson.JSONException invalid) { }
            }
            if (response.statusCode() / 100 != 2) throw DependencyFailure.http("bm25", response);
            JSONObject payload = JSON.parseObject(response.body());
            if (payload == null) throw DependencyFailure.permanent("bm25_response_contract", null);
            return payload;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("BM25 interrupted");
        } catch (java.io.IOException failure) {
            throw DependencyFailure.transport("bm25", failure);
        }
    }
}
