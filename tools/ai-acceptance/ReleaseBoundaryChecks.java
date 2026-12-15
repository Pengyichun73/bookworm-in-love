import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.AiRuntimeProperties;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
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
import java.util.Map;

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
        var knowledgeConfig = new KnowledgeRetrievalProperties();
        var store = new KnowledgeSyncStore(new JdbcTemplate(), new DataSourceTransactionManager(), new KnowledgeSyncProperties(), config,
                new KnowledgeChunker(knowledgeConfig, null));
        var knowledge = new KnowledgeBaseService(store, null, null, new DataSourceTransactionManager(), null, null, null, knowledgeConfig) {
            @Override public List<SiliconFlowClient.ChunkCandidate> keywordCandidates(String question, int limit, Long trackId) { return List.of(candidate); }
            @Override public Set<Long> currentIds(List<SiliconFlowClient.ChunkCandidate> candidates) { return Set.of(71L); }
            @Override public Map<Long, String> currentContentGroups(List<SiliconFlowClient.ChunkCandidate> candidates) { return Map.of(71L, "faq:1:71"); }
        };
        var silicon = new SiliconFlowClient(config, null, "", 0) {
            @Override public boolean isEmbeddingConfigured() { return false; }
            @Override public boolean isRerankConfigured() { return false; }
        };
        var qdrant = new QdrantClient(config) {
            @Override public boolean isAvailable() { return false; }
        };
        var chat = new ChatClient(config, null);
        var dag = new RetrievalDagExecutor(new AiRuntimeProperties(), null);
        var retrieval = new RetrievalService(config, silicon, qdrant, chat, knowledge, dag, knowledgeConfig, new KnowledgeChunker(knowledgeConfig, null));
        var diversity = RetrievalService.class.getDeclaredField("diversity");
        diversity.setAccessible(true);
        diversity.set(retrieval, new KnowledgeDiversity(knowledgeConfig));
        var keyword = retrieval.retrieve("上传字幕格式", null);
        check("keyword".equals(keyword.getMode()) && keyword.getChunks().size() == 1, "U05-keyword-survives-embedding-qdrant-unavailable");
        var failingRerank = new SiliconFlowClient(config, null, "", 0) {
            @Override public boolean isEmbeddingConfigured() { return false; }
            @Override public boolean isRerankConfigured() { return true; }
            @Override public List<ScoredChunk> rerank(String question, List<ChunkCandidate> candidates) { throw new IllegalStateException("isolated rerank outage"); }
        };
        var fallbackService = new RetrievalService(config, failingRerank, qdrant, chat, knowledge, dag, knowledgeConfig,
                new KnowledgeChunker(knowledgeConfig, null));
        diversity.set(fallbackService, new KnowledgeDiversity(knowledgeConfig));
        var fallback = fallbackService.retrieve("上传字幕格式", null);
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
        var failedRanking = new RankingQueryService(new PublicRankingReads(assistant,
                (categoryId, dimension) -> { throw new IllegalStateException("isolated ranking outage"); },
                new PublicReadSingleflight(new AiRuntimeProperties(), null)));
        check("unavailable".equals(failedRanking.query("当前排行榜第一名是谁？", 1L, "playStatNum").status()), "B19-upstream-failure-not-empty-ranking");
        var emptyRanking = new RankingQueryService(new PublicRankingReads(assistant,
                (categoryId, dimension) -> Result.ok(List.of()), new PublicReadSingleflight(new AiRuntimeProperties(), null)));
        check("empty".equals(emptyRanking.query("当前排行榜第一名是谁？", 1L, "playStatNum").status()), "U08-successful-empty-ranking-not-upstream-failure");
        System.out.println("PASSED=" + passed);
        System.out.println("Scope: local dependency substitutes and real routing/retrieval implementations; no production outage or provider calls.");
    }
}
