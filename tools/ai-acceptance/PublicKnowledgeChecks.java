import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.AiRuntimeProperties;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.service.*;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.search.client.RankingFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.CatalogCategory;
import com.peng.tingshu.vo.search.AlbumInfoIndexVo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

public class PublicKnowledgeChecks {
    private static int passed;

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        passed++;
        System.out.println("PASS " + name);
    }

    public static void main(String[] args) {
        var categories = (AssistantFeignClient) Proxy.newProxyInstance(AssistantFeignClient.class.getClassLoader(),
                new Class<?>[]{AssistantFeignClient.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("categories")) return Result.ok(List.of(new CatalogCategory(1L, "音乐"), new CatalogCategory(2L, "有声书")));
                    throw new UnsupportedOperationException(method.getName());
                });
        var album = new AlbumInfoIndexVo();
        album.setId(1L);
        album.setAlbumTitle("第一道晚风");
        album.setIncludeTrackCount(6);
        RankingFeignClient rankings = (categoryId, dimension) -> Result.ok(List.of(album));
        var service = new RankingQueryService(new PublicRankingReads(categories, rankings,
                new PublicReadSingleflight(new AiRuntimeProperties(), null)));
        check(service.supports("不分分类，告诉我全站第一名。"), "global-first-is-ranking");
        check(service.query("不分分类，告诉我全站第一名。", null, null).status().equals("clarification"), "global-needs-scope");
        check(service.query("全站第一名", 1L, "playStatNum").status().equals("clarification"), "explicit-global-overrides-old-category");
        check(service.supports("给我音乐和有声书两个分类的唯一第一名。"), "two-category-first-routed");
        check(service.query("给我音乐和有声书两个分类的唯一第一名。", null, null).status().equals("clarification"), "two-categories-not-merged");
        check(!service.supports("介绍一下《第一道晚风》。"), "number-in-title-not-ranking");
        check(!service.supports("《热度》这张专辑的简介是什么？"), "ranking-word-in-title-not-ranking");
        check(!service.supports("《不存在》是不是没有人听？"), "unscoped-listener-question-not-ranking");
        check(service.supports("《不存在》是不是没有人听？", 1L), "scoped-listener-question-routed");
        var missing = service.query("《不存在》是不是没有人听？", 1L, "playStatNum");
        check(missing.status().equals("empty") && missing.answer().contains("前10名") && missing.answer().contains("不能据此"), "outside-top-ten-not-zero-plays");
        check(service.query("今天音乐的榜首是谁？", null, null).answer().contains("累计指标榜"), "daily-request-not-fake-daily-rank");
        check(service.query("音乐评论榜第十一名是谁？", null, null).status().equals("clarification"), "rank-eleven-stays-out-of-range");
        var emptyRanking = new RankingQueryService(new PublicRankingReads(categories, (categoryId, dimension) -> Result.ok(List.of()),
                new PublicReadSingleflight(new AiRuntimeProperties(), null)))
                .query("当前分类的榜首是谁？", 1L, "playStatNum");
        check(emptyRanking.status().equals("empty") && emptyRanking.snapshot().entries().isEmpty(), "U08-successful-empty-chart-not-outage");
        var failedRanking = new RankingQueryService(new PublicRankingReads(categories,
                (categoryId, dimension) -> { throw new IllegalStateException("isolated upstream outage"); },
                new PublicReadSingleflight(new AiRuntimeProperties(), null)))
                .query("当前排行榜第一名是谁？", 1L, "playStatNum");
        check(failedRanking.status().equals("unavailable") && failedRanking.snapshot() == null
                && failedRanking.evidence().isEmpty(), "B19-upstream-outage-not-empty-or-stale-ranking");
        check(KnowledgeKeywords.groups("要传哪种格式的歌词文件？").stream().anyMatch(group -> group.contains("字幕")), "lyrics-recalls-transcript-synonym");
        check(KnowledgeKeywords.groups("要传哪种格式的歌词文件？").stream().anyMatch(group -> group.contains("srt")), "format-recalls-format-evidence");
        check(KnowledgeKeywords.groups("退钱可以吗").stream().anyMatch(group -> group.contains("退款")), "refund-synonym");
        check(KnowledgeKeywords.groups("VIP免费内容").stream().anyMatch(group -> group.contains("会员")), "vip-case-normalization");
        check(KnowledgeKeywords.groups("已购买的标记代表什么？").stream().anyMatch(group -> group.contains("已购买")), "purchased-state-distinct-from-purchase-action");
        check(KnowledgeKeywords.groups(" ").isEmpty(), "empty-keyword-query");

        JdbcTemplate capture = new JdbcTemplate() {
            @Override public List<Map<String, Object>> queryForList(String sql, Object... values) {
                check(sql.chars().filter(character -> character == '?').count() == values.length, "keyword-sql-parameters-match");
                check(sql.contains("THEN 1 ELSE 0 END) DESC,r.id DESC"), "lexical-coverage-before-revision-order");
                check(sql.contains("d.owner_user_id IS NULL") && sql.contains("r.withdrawn=0"), "visibility-constraints-preserved");
                check(sql.contains("r.source_id=?"), "track-scope-preserved");
                check((int) values[values.length - 2] == 16, "candidate-limit-not-expanded");
                return List.of();
            }
            @Override public int update(String sql, Object... values) { return 1; }
        };
        var manager = new DataSourceTransactionManager();
        var properties = new AiProperties();
        var sync = new KnowledgeSyncProperties();
        var metrics = new AiKnowledgeMetrics(capture, sync);
        try {
            var store = new KnowledgeSyncStore(capture, manager, sync, properties,
                    new KnowledgeChunker(new KnowledgeRetrievalProperties(), null, properties));
            var knowledge = new KnowledgeBaseService(store, null, null, manager, metrics, null, null,
                    new KnowledgeRetrievalProperties());
            knowledge.keywordCandidates("要传哪种格式的歌词文件？", 16, 99L);
        } finally {
            metrics.close();
        }
        System.out.println("PASSED=" + passed);
    }
}
