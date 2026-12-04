package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.RankingSnapshot;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.search.client.RankingFeignClient;
import com.peng.tingshu.vo.album.CatalogCategory;
import com.peng.tingshu.vo.album.CatalogEvidence;
import com.peng.tingshu.vo.search.AlbumInfoIndexVo;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class RankingQueryService {
    private static final Map<String, String> LABELS = Map.of("playStatNum", "播放榜", "hotScore", "热度榜",
            "subscribeStatNum", "订阅榜", "buyStatNum", "购买榜", "commentStatNum", "评论榜");
    private static final Pattern ORDINAL = Pattern.compile("第([0-9零〇一二三四五六七八九十百两]+)(?:名|个|位)?");
    private static final Pattern TOP = Pattern.compile("(?:前|top\\s*)([0-9零〇一二三四五六七八九十百两]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern QUOTED = Pattern.compile("[《“\"]([^》”\"]{1,200})[》”\"]");
    private final AssistantFeignClient categories;
    private final RankingFeignClient rankings;

    public RankingQueryService(AssistantFeignClient categories, RankingFeignClient rankings) {
        this.categories = categories;
        this.rankings = rankings;
    }

    public boolean supports(String question) {
        return contains(question, "排行", "榜单", "榜首", "热榜", "播放榜", "热度榜", "订阅榜", "购买榜", "评论榜",
                "播放最多", "评论最多", "订阅最多", "购买最多", "销量最高", "排名", "热门", "热度")
                || Pattern.compile("(?i)\\btop\\s*\\d+").matcher(question).find();
    }

    public Outcome query(String question, Long categoryId, String contextDimension) {
        List<String> tools = new ArrayList<>();
        try {
            tools.add("getPublicCategories");
            var categoryResult = categories.categories();
            if (categoryResult == null || !Integer.valueOf(200).equals(categoryResult.getCode()) || categoryResult.getData() == null) throw new IllegalStateException();
            List<CatalogCategory> choices = categoryResult.getData();
            String categoryQuestion = QUOTED.matcher(question).replaceAll("");
            var explicit = choices.stream().filter(category -> categoryQuestion.contains(category.name())).toList();
            if (explicit.size() > 1 || (contains(question, "全站", "所有分类") && explicit.isEmpty() && categoryId == null)) {
                return outcome("clarification", "当前排行榜按一级分类提供，请指定音乐、有声书等分类后再查询。", null, tools);
            }
            CatalogCategory category;
            boolean defaultCategory = explicit.isEmpty() && categoryId == null;
            if (!explicit.isEmpty()) category = explicit.get(0);
            else if (categoryId != null) category = choices.stream().filter(item -> item.id().equals(categoryId)).findFirst().orElse(null);
            else category = choices.isEmpty() ? null : choices.get(0);
            if (category == null) return outcome("clarification", "没有可用的排行榜分类，请重新选择分类。", null, tools);

            String dimension = contextDimension == null || contextDimension.isBlank() ? "playStatNum" : contextDimension;
            if (contains(question, "评论")) dimension = "commentStatNum";
            else if (contains(question, "订阅")) dimension = "subscribeStatNum";
            else if (contains(question, "购买", "销量")) dimension = "buyStatNum";
            else if (contains(question, "热度", "热门", "热榜", "综合")) dimension = "hotScore";
            else if (contains(question, "播放")) dimension = "playStatNum";
            if (!LABELS.containsKey(dimension)) return outcome("clarification", "请选择播放、热度、订阅、购买或评论榜。", null, tools);
            var ordinal = ORDINAL.matcher(question);
            boolean hasOrdinal = ordinal.find();
            int requestedRank = hasOrdinal ? number(ordinal.group(1)) : contains(question, "榜首", "冠军", "第一") ? 1 : 0;
            var top = TOP.matcher(question);
            int requestedCount = top.find() ? number(top.group(1)) : 5;
            if ((hasOrdinal && requestedRank < 1) || requestedRank > 10 || requestedCount > 10 || requestedCount < 1) {
                return outcome("clarification", "当前排行榜接口提供前10名，请查询第1至10名或前1至10名。", null, tools);
            }

            tools.add("getRankingList");
            var rankingResult = rankings.ranking(category.id(), dimension);
            if (rankingResult == null || !Integer.valueOf(200).equals(rankingResult.getCode()) || rankingResult.getData() == null) throw new IllegalStateException();
            List<AlbumInfoIndexVo> albums = rankingResult.getData();
            String scope = category.name() + (defaultCategory ? "（默认分类）" : "") + "的" + LABELS.get(dimension);
            List<RankingSnapshot.Entry> entries = new ArrayList<>();
            for (int index = 0; index < albums.size(); index++) {
                var album = albums.get(index);
                entries.add(new RankingSnapshot.Entry(index + 1, album.getId(), album.getAlbumTitle(), album.getAnnouncerName(),
                        album.getIncludeTrackCount(), value(album, dimension), "/album/" + album.getId()));
            }
            String status = "ok";
            String answer;
            List<RankingSnapshot.Entry> shown;
            var named = QUOTED.matcher(question);
            if (entries.isEmpty()) {
                status = "empty";
                shown = List.of();
                answer = "已查询" + scope + "，当前没有可展示的公开专辑。";
            } else if (named.find() && contains(question, "第几", "排名")) {
                String title = named.group(1).trim();
                shown = entries.stream().filter(entry -> entry.title().equals(title)).toList();
                if (shown.isEmpty()) { status = "empty"; answer = scope + "当前返回的前10名中未找到《" + title + "》，不能据此判断更后面的名次。"; }
                else answer = "《" + shown.get(0).title() + "》在" + scope + "中排名第" + shown.get(0).rank() + "。";
            } else if (requestedRank > 0) {
                shown = entries.stream().filter(entry -> entry.rank() == requestedRank).toList();
                if (shown.isEmpty()) { status = "empty"; answer = scope + "当前仅返回" + entries.size() + "张公开专辑，暂无第" + requestedRank + "名。"; }
                else {
                    var first = shown.get(0);
                    answer = scope + "第" + requestedRank + "名是《" + first.title() + "》。";
                    if (contains(question, "作者", "主播", "创作者") && first.creator() != null) answer += "创作者：" + first.creator() + "。";
                    if (contains(question, "集", "声音") && first.trackCount() != null) answer += "共" + first.trackCount() + "个声音。";
                }
            } else {
                shown = entries.stream().limit(requestedCount).toList();
                answer = scope + "当前前" + shown.size() + "名：\n" + shown.stream().map(entry -> entry.rank() + ". 《" + entry.title() + "》").collect(java.util.stream.Collectors.joining("\n"));
            }
            if (contains(question, "今天", "昨日", "昨天", "日榜", "周榜", "本周")) answer += "\n当前接口是累计指标榜，不提供按日或按周统计的榜单。";
            var snapshot = new RankingSnapshot(category.id(), category.name(), dimension, LABELS.get(dimension), Instant.now().toString(), defaultCategory, entries.size(), shown);
            return outcome(status, answer, snapshot, tools);
        } catch (RuntimeException failure) {
            return outcome("unavailable", "排行榜接口暂时无法读取，请稍后重试；这次没有取得有效榜单，无法确认名次。", null, tools);
        }
    }

    private Outcome outcome(String status, String answer, RankingSnapshot snapshot, List<String> tools) {
        List<CatalogEvidence> evidence = snapshot == null ? List.of() : snapshot.entries().stream().map(entry -> new CatalogEvidence(entry.albumId(), entry.title(), entry.path(),
                snapshot.categoryName() + " · " + snapshot.dimensionLabel() + " 第" + entry.rank() + "名；来源：排行榜接口；查询时间=" + snapshot.retrievedAt(), "ranking")).toList();
        return new Outcome(status, answer, snapshot, List.copyOf(tools), evidence);
    }

    private Integer value(AlbumInfoIndexVo album, String dimension) {
        return switch (dimension) {
            case "playStatNum" -> album.getPlayStatNum();
            case "subscribeStatNum" -> album.getSubscribeStatNum();
            case "buyStatNum" -> album.getBuyStatNum();
            case "commentStatNum" -> album.getCommentStatNum();
            default -> null;
        };
    }

    private int number(String value) {
        if (value.matches("\\d+")) return value.length() > 2 ? 101 : Integer.parseInt(value);
        if (value.contains("百")) return 101;
        if (value.contains("十")) {
            int position = value.indexOf('十');
            return (position == 0 ? 1 : digit(value.charAt(position - 1))) * 10 + (position + 1 < value.length() ? digit(value.charAt(position + 1)) : 0);
        }
        return value.length() == 1 ? digit(value.charAt(0)) : 101;
    }

    private int digit(char value) { return value == '两' ? 2 : Math.max(0, "零一二三四五六七八九".indexOf(value)); }
    private boolean contains(String question, String... values) { return java.util.Arrays.stream(values).anyMatch(question::contains); }
    public record Outcome(String status, String answer, RankingSnapshot snapshot, List<String> tools, List<CatalogEvidence> evidence) { }
}
