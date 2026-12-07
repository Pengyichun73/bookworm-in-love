import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.config.AiManagementFilter;
import com.peng.tingshu.ai.service.*;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.album.client.PublishedTranscriptFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import com.peng.tingshu.vo.album.TranscriptCue;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class AcceptanceChecks {
    static int passed;
    static final ObjectMapper json = new ObjectMapper();
    static void check(boolean condition, String label) { if (!condition) throw new AssertionError(label); passed++; System.out.println("PASS " + label); }
    static void rejected(Runnable action, String label) { try { action.run(); } catch (RuntimeException expected) { check(true, label); return; } throw new AssertionError(label); }

    @SuppressWarnings("unchecked")
    static class MemoryRedis extends StringRedisTemplate {
        final Map<String, String> values = new HashMap<>();
        final ValueOperations<String, String> operations = (ValueOperations<String, String>) Proxy.newProxyInstance(ValueOperations.class.getClassLoader(), new Class[]{ValueOperations.class}, (proxy, method, args) -> switch (method.getName()) {
            case "get" -> values.get(args[0]);
            case "set" -> { values.put((String) args[0], (String) args[1]); yield null; }
            case "setIfAbsent" -> values.putIfAbsent((String) args[0], (String) args[1]) == null;
            default -> throw new UnsupportedOperationException(method.getName());
        });
        @Override public ValueOperations<String, String> opsForValue() { return operations; }
        @Override public Boolean delete(String key) { return values.remove(key) != null; }
        @Override public <T> T execute(org.springframework.data.redis.core.script.RedisScript<T> script, List<String> keys, Object... args) {
            if (Objects.equals(values.get(keys.get(0)), args[0])) values.remove(keys.get(0));
            return null;
        }
    }

    public static void main(String[] args) throws Exception {
        var quality = EvaluationQuality.retrieval(Set.of("a", "b"), List.of("x", "a", "a", "b"), 4);
        check(quality.recall() == 1 && quality.precision() == .5 && quality.mrr() == .5, "retrieval-metrics-deduplicate-fixed-k");
        check(EvaluationQuality.retrieval(Set.of(), List.of("a"), 4).recall() == null, "empty-gold-is-na");
        check(EvaluationQuality.retrieval(Set.of("a"), List.of(), 4).precision() == 0, "empty-answerable-result-is-zero");
        StringBuilder visible = new StringBuilder();
        var segments = new AnswerSegments("价格为19.9元，声音数量为12集", visible::append, () -> {});
        segments.accept("价格为19."); check(visible.isEmpty(), "decimal-is-not-prematurely-emitted");
        segments.accept("9元。"); check(visible.toString().equals("价格为19.9元。"), "grounded-decimal-streamed");
        rejected(() -> AnswerSegments.requireNumbers("价格为99元。", "价格为199元"), "number-substring-is-not-evidence");
        rejected(() -> AnswerSegments.requireNumbers("于2027-01-01发布。", "于2026-01-01发布"), "unsupported-date-rejected");
        AnswerSegments.requireNumbers("1. 免费内容。", "免费内容"); check(true, "list-number-is-not-business-fact");
        var cancelled = new AiExecution(null, null); cancelled.cancel(); rejected(cancelled::check, "execution-cancellation");
        var budget = new AiExecution(null, null, 1); budget.providerCall(); rejected(budget::providerCall, "model-call-budget");
        check(!new KnowledgeGovernanceProbe().retired("自定义会员", "自定义说明"), "custom-faq-not-retired");
        var legacyField = KnowledgeGovernance.class.getDeclaredField("RETIRED_SEEDS"); legacyField.setAccessible(true);
        var legacySeeds = (Map<String, String>) legacyField.get(null);
        for (var seed : legacySeeds.entrySet()) {
            check(KnowledgeGovernance.isRetiredSeed(seed.getKey(), seed.getValue()), "known-legacy-seed-excluded");
            check(!KnowledgeGovernance.isRetiredSeed(seed.getKey(), seed.getValue() + "已人工修订"), "customized-seed-not-overwritten");
        }
        rejected(() -> AnswerSegments.requireNumbers("2027. 发布。", "2026年发布"), "year-not-treated-as-list-number");
        var vectors = new com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate(1L, "甲", "甲", .9);
        vectors.setSourceKind("faq"); vectors.setSourceId(1L);
        var shared = new com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate(2L, "乙", "乙", .8);
        shared.setSourceKind("faq"); shared.setSourceId(2L);
        var keywords = new com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate(3L, "丙", "丙", 0.0);
        keywords.setSourceKind("faq"); keywords.setSourceId(3L);
        var fusion = RetrievalService.class.getDeclaredMethod("fuse", List.class, int.class); fusion.setAccessible(true);
        var merged = (List<?>) fusion.invoke(new RetrievalService(null, null, null, null, null), List.of(List.of(vectors, vectors, shared), List.of(shared, keywords)), 2);
        check(merged.size() == 2 && ((com.peng.tingshu.ai.client.SiliconFlowClient.ScoredChunk) merged.get(0)).getCandidate().getChunkId() == 2L, "rrf-shared-evidence-and-bounded-pool");
        managementCheck("/api/ai/kb/metrics", null, 403);
        managementCheck("/api/ai/kb/metrics", "x".repeat(40), 0);
        managementCheck("/api/ai/chat/stream", null, 0);

        AtomicInteger calls = new AtomicInteger();
        HttpServer provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            try {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (!body.contains("\"stream\":true")) throw new IllegalStateException("Not a streaming request");
                calls.incrementAndGet();
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream"); exchange.sendResponseHeaders(200, 0);
                var output = exchange.getResponseBody();
                String answer = body.contains("CITY-UNKNOWN") ? "未查到确切信息。" : "字幕描述了沿河岸散步。【1】\n";
                int split = answer.length() / 2;
                for (String text : List.of(answer.substring(0, split), answer.substring(split))) {
                    output.write(("data: " + json.writeValueAsString(Map.of("choices", List.of(Map.of("delta", Map.of("content", text))))) + "\n\n").getBytes(StandardCharsets.UTF_8)); output.flush(); Thread.sleep(120);
                }
                Thread.sleep(200);
                output.write(("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: {\"choices\":[],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}\n\ndata: [DONE]\n\n").getBytes(StandardCharsets.UTF_8)); output.close();
            } catch (Exception failure) { exchange.close(); }
        });
        provider.start();
        var metrics = new AiKnowledgeMetrics(new JdbcTemplate() { @Override public int update(String sql, Object... args) { return 1; } }, new KnowledgeSyncProperties());
        try {
            AiProperties properties = new AiProperties();
            properties.getChat().setBaseUrl("http://127.0.0.1:" + provider.getAddress().getPort() + "/v1"); properties.getChat().setModel("acceptance-fixture");
            ChatClient chat = new ChatClient(properties, metrics);
            AiExecution.install(new AiExecution(null, null, 0));
            check(!chat.isConfigured(), "evaluation-no-model-mode-disables-provider");
            AiExecution.clear();
            JdbcTemplate faqJdbc = new JdbcTemplate() {
                @Override public int update(String sql, Object... values) { return 1; }
                @Override public List<Map<String, Object>> queryForList(String sql, Object... values) {
                    return List.of(Map.of("title", "普通公共FAQ", "content", "真实规则", "status", "active", "is_deleted", 0));
                }
            };
            var faqStore = new KnowledgeSyncStore(faqJdbc, new org.springframework.jdbc.datasource.DataSourceTransactionManager(), new KnowledgeSyncProperties(), properties);
            var knowledge = new KnowledgeBaseService(faqStore, null, null, new org.springframework.jdbc.datasource.DataSourceTransactionManager(), metrics, null);
            Map<String, Object> faqRow = new HashMap<>(Map.of("id", 1L, "source_kind", "faq", "source_id", 1L, "content", "真实规则",
                    "document_hash", KnowledgeText.fingerprint("普通公共FAQ", "真实规则", true)));
            var candidatesMethod = KnowledgeBaseService.class.getDeclaredMethod("currentCandidates", List.class, Map.class); candidatesMethod.setAccessible(true);
            check(((List<?>) candidatesMethod.invoke(knowledge, List.of(faqRow), null)).size() == 1, "unlinked-public-faq-no-null-unboxing");
            long start = System.nanoTime();
            long[] first = {0};
            metrics.beginRequest();
            String streamed = chat.stream("test", "test", text -> { if (first[0] == 0) first[0] = System.nanoTime(); });
            long done = System.nanoTime();
            var usage = metrics.endRequest();
            check(first[0] > start && first[0] < done - 150_000_000L, "provider-delta-arrives-before-completion");
            check(streamed.contains("河岸") && ((Number) usage.get("reportedTokens")).longValue() == 15, "stream-utf8-and-tail-usage");
            MemoryRedis redis = new MemoryRedis();
            boolean[] eligible = {true};
            long[] revision = {1};
            List<TranscriptCue> cues = List.of(new TranscriptCue(0, 4000, "雨停以后，我们沿着河岸慢慢走。"), new TranscriptCue(4000, 8000, "桥边有一盏暖黄的灯。"));
            java.util.function.Supplier<KnowledgeSourceSnapshot> snapshot = () -> {
                StringBuilder content = new StringBuilder("审核字幕；专辑ID=1；声音ID=1；版本=" + revision[0] + "\n");
                cues.forEach(cue -> content.append('[').append(cue.startMs()).append("ms–").append(cue.endMs()).append("ms] ").append(cue.text()).append('\n'));
                return new KnowledgeSourceSnapshot(1L, "原创验收字幕", content.toString(), "2026-12-07 00:00:00.000000", eligible[0]);
            };
            AssistantFeignClient assistant = (AssistantFeignClient) Proxy.newProxyInstance(AssistantFeignClient.class.getClassLoader(), new Class[]{AssistantFeignClient.class}, (proxy, method, values) -> Result.ok(List.of(snapshot.get())));
            PublishedTranscriptFeignClient published = id -> Result.ok(Map.of("trackId", 1L, "available", true, "revisionId", revision[0], "cues", cues));
            AudioContentService audio = new AudioContentService(assistant, published, redis, json, metrics, chat, properties, true, 100000, 3600);
            int before = calls.get();
            var answer = audio.query("总结当前声音", 1L, "summary", 4000L);
            check("audio-semantic".equals(answer.getRetrievalMode()) && answer.getCitations().get(0).getEndMs() <= 4000, "semantic-summary-bounded-citation");
            check(!answer.getAnswer().contains("暖黄"), "later-cue-not-in-answer");
            check(answer.getCitations().get(0).getRevisionId() == 1, "citation-revision-bound");
            var cached = audio.query("总结当前声音", 1L, "summary", 4000L);
            check("audio-semantic-cache".equals(cached.getRetrievalMode()) && calls.get() == before + 1, "verified-cache-no-second-model-call");
            revision[0] = 2;
            audio.query("总结当前声音", 1L, "summary", 4000L);
            check(calls.get() == before + 2, "revision-change-invalidates-analysis-cache");
            eligible[0] = false;
            var withdrawn = audio.query("总结当前声音", 1L, "summary", 4000L);
            check(withdrawn.getCitations().isEmpty() && calls.get() == before + 2, "withdrawn-source-rejects-old-cache");
            eligible[0] = true;
            var empty = audio.query("总结当前声音", 1L, "summary", 3000L);
            check(empty.getCitations().isEmpty() && "empty".equals(empty.getQueryStatus()), "cross-boundary-cue-excluded");
            check("clarification".equals(audio.query("不要剧透，讲讲内容", 1L).getQueryStatus()), "ambiguous-spoiler-scope-clarified");
            check("clarification".equals(audio.query("总结当前声音", null).getQueryStatus()), "missing-track-clarified");
            check("clarification".equals(audio.query("总结当前声音", 1L, "unknown", null).getQueryStatus()), "unknown-analysis-mode-rejected");
            check("clarification".equals(audio.query("总结当前声音", 1L, "summary", -1L).getQueryStatus()), "negative-spoiler-bound-rejected");
            var refusal = audio.query("原文问答：CITY-UNKNOWN", 1L, "question", 4000L);
            check(refusal.getCitations().isEmpty() && "empty".equals(refusal.getQueryStatus())
                    && refusal.getAnswer().contains("还没找到足够可靠的依据") && refusal.getAnswer().contains("补充一句原文"), "unknown-fact-not-invented");
        } finally { metrics.close(); provider.stop(0); }
        System.out.println("ACCEPTANCE_CHECKS_PASSED=" + passed);
        System.out.println("Scope: synthetic local transport and code boundaries, not production model accuracy");
    }

    static class KnowledgeGovernanceProbe { boolean retired(String title, String text) { return KnowledgeGovernance.isRetiredSeed(title, text); } }

    static void managementCheck(String path, String supplied, int expectedStatus) throws Exception {
        AtomicInteger status = new AtomicInteger();
        AtomicInteger chained = new AtomicInteger();
        var attributes = new HashMap<String, Object>();
        var request = (jakarta.servlet.http.HttpServletRequest) Proxy.newProxyInstance(AcceptanceChecks.class.getClassLoader(), new Class[]{jakarta.servlet.http.HttpServletRequest.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getRequestURI" -> path;
            case "getHeader" -> supplied;
            case "getDispatcherType" -> jakarta.servlet.DispatcherType.REQUEST;
            case "getAttribute" -> attributes.get(args[0]);
            case "setAttribute" -> { attributes.put((String) args[0], args[1]); yield null; }
            case "removeAttribute" -> { attributes.remove(args[0]); yield null; }
            case "isAsyncStarted" -> false;
            default -> null;
        });
        var response = (jakarta.servlet.http.HttpServletResponse) Proxy.newProxyInstance(AcceptanceChecks.class.getClassLoader(), new Class[]{jakarta.servlet.http.HttpServletResponse.class}, (proxy, method, args) -> switch (method.getName()) {
            case "setStatus" -> { status.set((Integer) args[0]); yield null; }
            case "getWriter" -> new java.io.PrintWriter(new java.io.StringWriter());
            default -> null;
        });
        new AiManagementFilter("x".repeat(40)).doFilter(request, response, (first, second) -> chained.incrementAndGet());
        check(status.get() == expectedStatus && chained.get() == (expectedStatus == 0 ? 1 : 0), "management-boundary-" + path + "-" + expectedStatus);
    }
}
