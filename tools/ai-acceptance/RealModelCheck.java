import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.service.AiExecution;
import com.peng.tingshu.ai.service.AiKnowledgeMetrics;
import com.peng.tingshu.ai.service.AnswerSegments;
import org.springframework.jdbc.core.JdbcTemplate;

public class RealModelCheck {
    public static void main(String[] args) {
        var properties = new AiProperties();
        properties.getChat().setBaseUrl(System.getenv().getOrDefault("AI_CHAT_BASE_URL", "http://127.0.0.1:3425/v1"));
        properties.getChat().setModel(System.getenv().getOrDefault("AI_CHAT_MODEL", "auto"));
        properties.getChat().setApiKey(System.getenv("AI_CHAT_API_KEY"));
        properties.getChat().setMaxTokens(160); properties.getChat().setTimeoutSeconds(45);
        var metrics = new AiKnowledgeMetrics(new JdbcTemplate() { @Override public int update(String sql, Object... values) { return 1; } }, new KnowledgeSyncProperties());
        var execution = new AiExecution(text -> {}, null, 1);
        AiExecution.install(execution); metrics.beginRequest();
        long start = System.nanoTime(); long[] first = {0}; int[] chunks = {0};
        try {
            var client = new ChatClient(properties, metrics) {
                @Override public String stream(String system, String user, java.util.function.Consumer<String> delta) {
                    return super.stream(system, user, text -> {
                        if (args.length > 0) System.out.println("PROVIDER_DELTA=" + text.replace("\n", "\\n"));
                        try { delta.accept(text); }
                        catch (RuntimeException failure) { System.out.println("VALIDATION_FAILURE=" + failure.getMessage()); throw failure; }
                    });
                }
            };
            if (args.length > 0 && "audio".equals(args[0])) {
                var cues = java.util.List.of(new com.peng.tingshu.vo.album.TranscriptCue(0, 4000, "雨停以后，我们沿着河岸慢慢走。"), new com.peng.tingshu.vo.album.TranscriptCue(4000, 8000, "桥边有一盏暖黄的灯。"));
                String content = "审核字幕；专辑ID=1；声音ID=1；版本=1\n[0ms–4000ms] 雨停以后，我们沿着河岸慢慢走。\n[4000ms–8000ms] 桥边有一盏暖黄的灯。\n";
                var source = new com.peng.tingshu.vo.album.KnowledgeSourceSnapshot(1L, "原创语义验收素材", content, "2026-12-07 00:00:00.000000", true);
                var assistant = (com.peng.tingshu.album.client.AssistantFeignClient) java.lang.reflect.Proxy.newProxyInstance(RealModelCheck.class.getClassLoader(), new Class[]{com.peng.tingshu.album.client.AssistantFeignClient.class}, (proxy, method, values) -> com.peng.tingshu.common.result.Result.ok(java.util.List.of(source)));
                com.peng.tingshu.album.client.PublishedTranscriptFeignClient published = id -> com.peng.tingshu.common.result.Result.ok(java.util.Map.of("trackId", 1L, "available", true, "revisionId", 1L, "cues", cues));
                var audio = new com.peng.tingshu.ai.service.AudioContentService(assistant, published, new AcceptanceChecks.MemoryRedis(), new com.fasterxml.jackson.databind.ObjectMapper(), metrics, client, properties, true, 100000, 3600);
                var answer = audio.query("概括当前提供的这一句文字所描绘的场景", 1L, "summary", 4000L);
                System.out.println("REAL_AUDIO_SEMANTIC_OK=" + ("audio-semantic".equals(answer.getRetrievalMode()) && "ok".equals(answer.getQueryStatus()) && !answer.getCitations().isEmpty() && !answer.getAnswer().contains("暖黄")));
                System.out.println("scope=real generation with synthetic owned-text source;no VOD,publication or production rights claims");
                System.out.println("answer=" + answer.getAnswer());
                System.out.println("usage=" + metrics.endRequest());
                return;
            }
            String answer = client.stream("只依据用户给出的原创文本回答。不使用外部资料，不输出思维链。", "原创验收文本：雨停以后，我们沿着河岸慢慢走。桥边有一盏暖黄的灯。请用一句中文概括，不加数字。", text -> { chunks[0]++; if (first[0] == 0) first[0] = System.nanoTime(); });
            AnswerSegments.requireNumbers(answer, "");
            var usage = metrics.endRequest();
            System.out.println("REAL_MODEL_STREAM_OK=true");
            System.out.println("deltaChunks=" + chunks[0] + ";firstDeltaMs=" + (first[0] - start) / 1000000 + ";totalMs=" + (System.nanoTime() - start) / 1000000);
            System.out.println("usage=" + usage);
            System.out.println("answer=" + answer);
        } catch (Exception failure) {
            metrics.endRequest();
            System.out.println("REAL_MODEL_STREAM_OK=false;failure=" + failure.getClass().getSimpleName());
            if (failure.getCause() != null) System.out.println("cause=" + failure.getCause().getClass().getSimpleName());
            throw new IllegalStateException("Real model stream acceptance failed");
        } finally { execution.cancel(); AiExecution.clear(); metrics.close(); }
    }
}
