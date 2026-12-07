import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.service.*;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.CatalogCategory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;

public class ReleaseBoundaryChecks {
    private static int passed;
    private static void check(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
        passed++;
        System.out.println("PASS " + label);
    }
    public static void main(String[] arguments) throws Exception {
        var config = new AiProperties();
        var candidate = new SiliconFlowClient.ChunkCandidate(71L, "上传字幕需使用UTF-8 LRC、SRT或VTT，先确认来源权利。", "隔离格式说明", 0.0);
        candidate.setSourceKind("faq"); candidate.setSourceId(1L);
        var store = new KnowledgeSyncStore(new JdbcTemplate(), new DataSourceTransactionManager(), new KnowledgeSyncProperties(), config);
        var knowledge = new KnowledgeBaseService(store, null, null, new DataSourceTransactionManager(), null, null) {
            @Override public List<SiliconFlowClient.ChunkCandidate> keywordCandidates(String question, int limit, Long trackId) { return List.of(candidate); }
            @Override public Set<Long> currentIds(List<SiliconFlowClient.ChunkCandidate> candidates) { return Set.of(71L); }
        };
        var silicon = new SiliconFlowClient(config, null, "", 0) {
            @Override public boolean isEmbeddingConfigured() { return false; }
            @Override public boolean isRerankConfigured() { return false; }
        };
        var qdrant = new QdrantClient(config) {
            @Override public boolean isAvailable() { return false; }
        };
        var chat = new ChatClient(config, null);
        var retrieval = new RetrievalService(config, silicon, qdrant, chat, knowledge);
        var keyword = retrieval.retrieve("上传字幕格式", null);
        check("keyword".equals(keyword.getMode()) && keyword.getChunks().size() == 1, "U05-keyword-survives-embedding-qdrant-unavailable");
        var failingRerank = new SiliconFlowClient(config, null, "", 0) {
            @Override public boolean isEmbeddingConfigured() { return false; }
            @Override public boolean isRerankConfigured() { return true; }
            @Override public List<ScoredChunk> rerank(String question, List<ChunkCandidate> candidates) { throw new IllegalStateException("isolated rerank outage"); }
        };
        var fallback = new RetrievalService(config, failingRerank, qdrant, chat, knowledge).retrieve("上传字幕格式", null);
        check(fallback.getChunks().size() == 1 && !fallback.isGenerationAllowed(), "U06-rerank-outage-preserves-text-not-generation-score");
        var service = new AiChatService(config, null, null, null, null, null, null, null, null);
        var original = AiChatService.class.getDeclaredMethod("fallbackAnswer", String.class, String.class, boolean.class);
        original.setAccessible(true);
        String answer = (String) original.invoke(service, candidate.getContent(), "", true);
        check(answer.contains(candidate.getContent()) && answer.contains("暂不可用"), "U07-generation-outage-original-evidence-fallback");
        AssistantFeignClient assistant = (AssistantFeignClient) Proxy.newProxyInstance(AssistantFeignClient.class.getClassLoader(), new Class<?>[]{AssistantFeignClient.class}, (proxy, method, values) -> {
            if (method.getName().equals("categories")) return Result.ok(List.of(new CatalogCategory(1L, "音乐")));
            throw new UnsupportedOperationException(method.getName());
        });
        var failedRanking = new RankingQueryService(assistant, (categoryId, dimension) -> { throw new IllegalStateException("isolated ranking outage"); });
        check("unavailable".equals(failedRanking.query("当前排行榜第一名是谁？", 1L, "playStatNum").status()), "B19-upstream-failure-not-empty-ranking");
        var emptyRanking = new RankingQueryService(assistant, (categoryId, dimension) -> Result.ok(List.of()));
        check("empty".equals(emptyRanking.query("当前排行榜第一名是谁？", 1L, "playStatNum").status()), "U08-successful-empty-ranking-not-upstream-failure");
        System.out.println("PASSED=" + passed);
        System.out.println("Scope: local dependency substitutes and real routing/retrieval implementations; no production outage or provider calls.");
    }
}
