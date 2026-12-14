package com.peng.tingshu.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.client.ChatGenerationException;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public final class QueryRoutingPolicyChecks {
    private static int passed;

    private static void require(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        require(QuestionScope.parts("这段歌词表达什么？只按字幕回答").size() == 1, "answer constraint stays attached");
        require(QuestionScope.parts("歌词什么意思？请不要猜测。字幕怎么上传？").size() == 2, "independent task retained");
        require(QuestionScope.parts("谁唱的？字幕怎么上传？").size() == 2, "two questions retained");
        require(QuestionScope.parts("解释《为何？》；不要编造").size() == 1, "quoted punctuation preserved");
        require(SongQuestionService.parse("有没有《晚风》专辑") == null, "album is not a song assertion");
        require("title".equals(SongQuestionService.parse("有《晚风》这首歌吗").mode()), "literal song retained");
        require(!SongCandidateEvidence.matches("不存在的测试曲目ZXQ123", "意料不到的测试"), "identifier mismatch rejected");
        require(!SongCandidateEvidence.matches("星河漫步", "测试课程"), "unrelated names rejected");
        require(SongCandidateEvidence.matches("星河漫步", "星河漫步 — 演唱署名"), "literal title admitted");
        require(SongCandidateEvidence.matches("夜色里的远航", "夜色里的航行"), "partial lexical support admitted as candidate only");
        require(!SongCandidateEvidence.matches("人", "人芝居"), "single character does not trigger fuzzy candidates");

        var properties = new AiProperties();
        class Planner extends ChatClient {
            String plan;
            int calls;
            Planner() { super(properties, null); }
            @Override public boolean isConfigured() { return true; }
            @Override public String plan(String system, String user) { calls++; return plan; }
        }
        var planner = new Planner();
        var audio = new AudioContentService(null, null, null, new ObjectMapper(), null, planner, properties, true, 1000, 60);
        var router = new IntentRouter(new SongQuestionService(null), new CreatorQuestionService(null), new RankingQueryService(null, null),
                new FaqAnswerService(null), audio, new CatalogQuestionService(null), planner, new ObjectMapper());
        var request = new ChatRequest();
        request.setTrackId(7L);
        request.setAnalysisMode("question");
        request.setQuestion("根据已审核字幕说明歌曲的场景");
        planner.plan = "{\"tool\":\"audio_question\",\"term\":\"\"}";
        require(router.decide(request, true).intent() == QuestionIntent.AUDIO_CONTENT && planner.calls == 1, "FAQ collision requires semantic choice");
        request.setQuestion("字幕上传需要什么格式？");
        planner.plan = "{\"tool\":\"faq\",\"term\":\"\"}";
        require(router.decide(request, true).intent() == QuestionIntent.FAQ, "playback does not force content route");
        request.setQuestion("这首歌的歌手是谁");
        int before = planner.calls;
        require(router.decide(request, true).intent() == QuestionIntent.SONG && planner.calls == before, "exact performer stays deterministic");
        request.setQuestion("这首歌的歌手唱功怎么样");
        before = planner.calls;
        require(router.decide(request, true).intent() == QuestionIntent.AUDIO_CONTENT && planner.calls == before,
                "unsupported performance does not become performer identity or invoke planner");
        request.setTrackId(null);
        request.setAnalysisMode(null);
        String title = "目录样本" + java.util.UUID.randomUUID().toString().substring(0, 8);
        request.setQuestion("帮我查查曲库里有没有《" + title + "》");
        planner.plan = "{\"tool\":\"song_title\",\"term\":\"" + title + "\"}";
        var selected = router.decide(request, true);
        require(selected.intent() == QuestionIntent.SONG && selected.question().contains(title), "arbitrary title is not tied to catalog fixture");
        planner.plan = "{\"tool\":\"song_title\",\"term\":\"模型编造的作品\"}";
        require(router.decide(request, true).clarification(), "invented term rejected");
        planner.plan = "{\"tool\":\"execute_sql\",\"term\":\"\"}";
        require(router.decide(request, true).clarification(), "unknown tool rejected");
        require(router.decide(request, false).clarification(), "unresolved entity does not default to album");

        var frame = new AtomicReference<String>();
        var sentBudget = new AtomicReference<Integer>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            var payload = new ObjectMapper().readTree(exchange.getRequestBody());
            sentBudget.set(payload.path("max_tokens").asInt());
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            byte[] bytes = frame.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
        try {
            properties.getChat().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            properties.getChat().setModel("isolated-fixture");
            var metrics = new AiKnowledgeMetrics(null, new KnowledgeSyncProperties()) {
                @Override public void add(String name, double amount) { }
            };
            var client = new ChatClient(properties, metrics);
            frame.set("data: {\"choices\":[{\"delta\":{\"content\":\"已核对\"},\"finish_reason\":null}]}\n\n"
                    + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n"
                    + "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":12}}\n\n"
                    + "data: [DONE]\n\n");
            metrics.beginRequest();
            require("已核对".equals(client.stream("system", "user", text -> { })), "valid stream preserved");
            require(Integer.valueOf(4096).equals(sentBudget.get()), "separate bounded streaming budget");
            require(Long.valueOf(22).equals(metrics.endRequest().get("reportedTokens")), "successful usage counted");
            frame.set("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"length\"}]}\n\n"
                    + "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":800}}\n\n"
                    + "data: [DONE]\n\n");
            metrics.beginRequest();
            try {
                client.stream("system", "user", text -> { throw new AssertionError("truncated text must not be emitted"); });
                throw new AssertionError("truncation must fail");
            } catch (ChatGenerationException expected) {
                require(expected.reason() == ChatGenerationException.Reason.OUTPUT_TRUNCATED, "truncation separately classified");
            }
            require(Long.valueOf(810).equals(metrics.endRequest().get("reportedTokens")), "truncated usage trailer preserved");
            frame.set("data: {\"choices\":[{\"delta\":{\"content\":\"partial\"},\"finish_reason\":null}]}\n\n");
            try {
                client.stream("system", "user", text -> { });
                throw new AssertionError("missing termination must fail");
            } catch (ChatGenerationException expected) {
                require(expected.reason() == ChatGenerationException.Reason.INVALID_STREAM, "missing DONE remains invalid");
            }
        } finally { server.stop(0); }
        System.out.println(passed + " isolated routing and stream checks passed; no external model or database used");
    }
}
