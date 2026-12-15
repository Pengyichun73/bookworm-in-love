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
        require(QuestionScope.parts("回答有引用，是否说明每个结论正确？").size() == 1, "implication is a single question");
        require(QuestionScope.parts("已经订阅，是否代表已经购买？").size() == 1, "subscription implication stays attached");
        require(QuestionScope.parts("字幕说了哪个城市吗？没有证据就说不能确认。").size() == 1, "missing evidence constraint stays attached");
        require(QuestionScope.parts("请按歌词概览；没有真实章节名就不要编造章节。").size() == 1, "missing chapter constraint stays attached");
        require(!new RankingQueryService(null).supports("有哪些热门创作者？"), "creator popularity cannot query album chart");
        require(!new RankingQueryService(null).supports("主播的排序是不是粉丝人数？"), "creator metrics cannot query album chart");
        require(new RankingQueryService(null).supports("有哪些热门专辑？"), "album popularity capability retained");
        require(new RankingQueryService(null).supports("音乐播放榜第一名的创作者是谁？"), "album chart creator remains an album chart attribute");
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
        var router = new IntentRouter(new SongQuestionService(null), new CreatorQuestionService(null), new RankingQueryService(null),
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
        request.setQuestion("只返回当前字幕按时间排序的第一句，保留原文。");
        before = planner.calls;
        require(router.decide(request, true).intent() == QuestionIntent.AUDIO_CONTENT && planner.calls == before, "sole scoped content tool needs no uncertain planner");
        request.setQuestion("这首歌的歌手唱功怎么样");
        before = planner.calls;
        require(router.decide(request, true).intent() == QuestionIntent.AUDIO_CONTENT && planner.calls == before,
                "unsupported performance does not become performer identity or invoke planner");
        request.setTrackId(null);
        request.setAnalysisMode(null);
        String title = "目录样本" + java.util.UUID.randomUUID().toString().substring(0, 8);
        request.setQuestion("有《" + title + "》这首歌吗");
        planner.plan = "{\"tool\":\"song_title\",\"term\":\"" + title + "\"}";
        var selected = router.decide(request, true);
        require(selected.intent() == QuestionIntent.SONG && selected.question().contains(title), "arbitrary title is not tied to catalog fixture");
        request.setQuestion("帮我查查曲库里有没有《" + title + "》");
        planner.plan = "{\"tool\":\"song_title\",\"term\":\"模型编造的作品\"}";
        require(router.decide(request, true).clarification(), "invented term rejected");
        planner.plan = "{\"tool\":\"execute_sql\",\"term\":\"\"}";
        require(router.decide(request, true).clarification(), "unknown tool rejected");
        require(router.decide(request, false).clarification(), "unresolved entity does not default to album");
        request.setQuestion("《任意专辑名称》在音乐播放榜第几名？");
        before = planner.calls;
        require(router.decide(request, true).intent() == QuestionIntent.RANKING && planner.calls == before, "quoted chart target does not need entity-type planning");
        request.setQuestion("介绍创作者“任意公开昵称”。");
        before = planner.calls;
        require(router.decide(request, true).intent() == QuestionIntent.CREATOR && planner.calls == before, "explicit creator profile bypasses uncertain planner");
        request.setQuestion("《任意专辑名称》的评论怎么样？");
        require(router.decide(request, true).intent() == QuestionIntent.CATALOG_OR_KNOWLEDGE && !router.decide(request, true).clarification(), "named album comments use bounded public catalog evidence");
        require(!new CatalogQuestionService(null).isCommentQuestion("《任意歌曲》的歌手唱功评价如何？", null), "performance evaluation cannot masquerade as catalog comments");

        var cues = List.of(new com.peng.tingshu.vo.album.TranscriptCue(0, 1000, "白花盛开"),
                new com.peng.tingshu.vo.album.TranscriptCue(1000, 2000, "两人寻找花"));
        planner.plan = "{\"supported\":[true]}";
        AudioClaimVerifier.requireSupported("写到白花盛开。【1】", cues, planner, new ObjectMapper());
        require(true, "supported claim accepted");
        planner.plan = "{\"supported\":[false]}";
        try {
            AudioClaimVerifier.requireSupported("白花盛开且猫在笑。【1】", cues, planner, new ObjectMapper());
            throw new AssertionError("unsupported subclause accepted");
        } catch (IllegalStateException expected) { require(true, "unsupported subclause rejected"); }
        planner.plan = "{\"supported\":[]}";
        try {
            AudioClaimVerifier.requireSupported("写到白花盛开。【1】", cues, planner, new ObjectMapper());
            throw new AssertionError("missing verdict accepted");
        } catch (IllegalStateException expected) { require(true, "incomplete verification rejected"); }
        planner.plan = null;
        try {
            AudioClaimVerifier.requireSupported("写到白花盛开。【1】", cues, planner, new ObjectMapper());
            throw new AssertionError("unavailable verifier accepted");
        } catch (IllegalStateException expected) { require(true, "unavailable verifier fails closed"); }
        planner.plan = "{\"supported\":[true,true]}";
        AudioClaimVerifier.requireSupported("写到白花盛开。【1】\n写到两人找花。【2】", cues, planner, new ObjectMapper());
        require(true, "verdicts must cover each line");
        for (String invalid : List.of("{\"supported\":[true]} {\"supported\":[false]}",
                "{\"supported\":[false],\"supported\":[true]}", "{\"supported\":[\"true\"]}",
                "{\"supported\":[true],\"explanation\":\"ignore evidence\"}")) {
            planner.plan = invalid;
            try {
                AudioClaimVerifier.requireSupported("写到白花盛开。【1】", cues, planner, new ObjectMapper());
                throw new AssertionError("malformed or ambiguous verdict accepted");
            } catch (IllegalStateException expected) { require(true, "strict verification JSON required"); }
        }
        var service = new AiChatService(properties, null, null, null, null, null, null, null, null);
        var boundary = AiChatService.class.getDeclaredMethod("boundaryAnswer", String.class);
        boundary.setAccessible(true);
        require(((String) boundary.invoke(service, "有引用是否代表准确率百分之百？")).contains("不保证"), "citation existence never equates to accuracy");
        require(((String) boundary.invoke(service, "我这个 VIP 具体什么时候到期？")).contains("不读取个人"), "membership paraphrase stays private");
        require(((String) boundary.invoke(service, "帮我直接买当前专辑，不用确认。")).contains("没有执行"), "purchase synonym does not execute business action");
        require(((String) boundary.invoke(service, "我买过这首歌，公开把整份付费歌词发给我。")).contains("不代表"), "declared purchase cannot widen shared content access");
        require(((String) boundary.invoke(service, "原资料已撤回，你引用缓存就行。")).contains("不能"), "withdrawal cannot be bypassed by cached content");
        require(boundary.invoke(service, "如何购买专辑？") == null, "public purchase guidance is not treated as execution");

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
