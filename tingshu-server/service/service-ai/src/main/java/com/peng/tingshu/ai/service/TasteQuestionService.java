package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.album.CatalogEvidence;
import com.peng.tingshu.vo.user.ListeningPreference;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class TasteQuestionService {
    private static final Pattern PATH = Pattern.compile("/(track|album)/([1-9][0-9]*)");
    private static final Pattern FACT = Pattern.compile("歌词|字幕|排行|榜单|榜首|播放榜|演唱者是谁|是谁唱|时长|简介|主题|氛围|订单|余额|会员");
    private static final Pattern TASTE = Pattern.compile("好不好听|好听吗|不好听|值不值得听|值得听|推荐|类似|相近|同风格|换一批|换几首|再来几首|收听习惯|最近在听|最近听|我喜欢听|个人喜好|听歌风格");
    private final AssistantFeignClient albums;
    private final UserInfoFeignClient users;
    private final PublicRankingReads rankings;
    @Value("${recommendations.exclude-labeled-demo:true}")
    private boolean excludeLabeledDemo;

    public TasteQuestionService(AssistantFeignClient albums, UserInfoFeignClient users, PublicRankingReads rankings) {
        this.albums = albums;
        this.users = users;
        this.rankings = rankings;
    }

    public boolean supports(String question) {
        if (question == null || question.isBlank()) return false;
        String intent = question.replaceAll("[《“\"][^》”\"]{0,200}[》”\"]", "");
        return !FACT.matcher(intent).find() && TASTE.matcher(intent).find();
    }

    public ChatResponse answer(ChatRequest request, ChatSessionService.SessionState session, Long userId) {
        String question = request.getQuestion();
        boolean refresh = contains(question, "换一批", "换几首", "再来几首", "不喜欢刚才");
        boolean habit = contains(question, "习惯", "最近", "我喜欢", "个人喜好", "听歌风格");
        boolean opinion = contains(question, "好不好听", "好听吗", "不好听", "值不值得听", "值得听");
        Set<Long> excludedTracks = new LinkedHashSet<>();
        Set<Long> excludedAlbums = new LinkedHashSet<>();
        int prior = remember(session, excludedTracks, excludedAlbums);
        if (!refresh) { excludedTracks.clear(); excludedAlbums.clear(); }
        ChatResponse response = new ChatResponse();
        response.setAnswerMode("business");
        response.setRetrievalMode("business");
        if (refresh && prior == 0) {
            response.setQueryStatus("clarification");
            response.setAnswer("这次还没有可替换的上一批建议。请先提出推荐问题，或打开一首公开声音后再说换一批。");
            response.setToolsUsed(List.of());
            return response;
        }
        List<String> tools = new ArrayList<>();
        List<CatalogEvidence> evidence = new ArrayList<>();
        String contextNote = loadContext(request, tools, evidence);
        String preferenceNote = loadPreference(userId, tools, evidence, excludedTracks, excludedAlbums);
        String chartNote = habit && !opinion && !contains(question, "推荐", "类似", "相近", "同风格", "值得听", "换一批", "换几首", "再来几首")
                ? "这次只按你的收听记录回答，没有把公开播放榜当成你的个人喜好。"
                : loadChart(tools, evidence, excludedAlbums);
        List<CatalogEvidence> fresh = new ArrayList<>();
        for (var item : evidence) {
            if (excludedDemo(item.title())) continue;
            if (item.path() != null && item.path().startsWith("/track/") && item.text().startsWith("同一公开专辑")
                    && excludedTracks.contains(Long.valueOf(item.path().substring(7)))) continue;
            if (item.path() != null && item.path().startsWith("/album/") && excludedAlbums.contains(Long.valueOf(item.path().substring(7)))) continue;
            fresh.add(item);
        }
        response.setBusinessEvidence(fresh);
        response.setToolsUsed(tools);
        boolean failed = contextNote.contains("暂时无法") || preferenceNote.contains("暂时无法") || chartNote.contains("暂时无法");
        boolean anyConcrete = fresh.stream().anyMatch(item -> item.path() != null && item.path().matches("/(track|album)/[1-9][0-9]*"));
        response.setQueryStatus(!anyConcrete && failed ? "unavailable" : anyConcrete ? "ok" : "empty");
        response.setAnswer(compose(opinion, habit, refresh, prior, excludedTracks.size() + excludedAlbums.size(), contextNote, preferenceNote, chartNote, fresh));
        return response;
    }

    private String loadContext(ChatRequest request, List<String> tools, List<CatalogEvidence> evidence) {
        if (request.getAlbumId() == null && request.getTrackId() == null) return "当前工作记忆：这次没有附带正在查看的公开声音或专辑。";
        tools.add("queryListeningContext");
        try {
            var result = albums.listeningContext(request.getAlbumId(), request.getTrackId(), 6);
            if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) return "当前工作记忆：公开声音上下文暂时无法读取，本次不沿用页面对象。";
            if (result.getData().isEmpty()) return "当前工作记忆：页面上的声音或专辑当前不可公开引用，因此不作为推荐依据。";
            result.getData().stream().filter(item -> !excludedDemo(item.title())).forEach(evidence::add);
            return "当前工作记忆：已核对页面上的公开声音或专辑，同专辑其他声音只表示放在一起，不表示旋律相似。";
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            return "当前工作记忆：公开声音上下文暂时无法读取，本次不沿用页面对象。";
        }
    }

    private String loadPreference(Long userId, List<String> tools, List<CatalogEvidence> evidence, Set<Long> excludedTracks, Set<Long> excludedAlbums) {
        if (userId == null) return "长期偏好：当前没有登录账号，不能读取个人收听习惯。";
        tools.add("queryListeningPreference");
        try {
            var result = users.listeningPreference(userId);
            if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) return "长期偏好：个人收听记录暂时无法读取，本次不猜测喜好。";
            ListeningPreference preference = result.getData();
            for (var album : preference.albumsWithMultipleTracks()) {
                if (excludedAlbums.contains(album.id())) continue;
                evidence.add(new CatalogEvidence(album.id(), album.title(), album.path(),
                        "近90天本人有 " + album.count() + " 条声音收听记录的公开专辑；记录数不代表重复播放次数，只统计当前仍公开的声音。", "listening"));
            }
            for (var track : preference.recentTracks()) {
                if (excludedTracks.contains(track.id())) continue;
                evidence.add(new CatalogEvidence(track.albumId(), track.title(), track.path(),
                        "近90天本人最近收听的公开声音；专辑=" + track.albumTitle() + "。", "listening"));
            }
            return "阶段性收听参考：近" + preference.windowDays() + "天检查了 " + preference.examined()
                    + " 条本人收听记录，其中当前仍公开的有 " + preference.publicCount()
                    + " 条；涉及多首不同已记录声音的专辑 " + preference.albumsWithMultipleTracks().size()
                    + " 张。收听进度记录不代表播放次数或完整听完次数；未公开声音不参与推荐。";
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            return "长期偏好：个人收听记录暂时无法读取，本次不猜测喜好。";
        }
    }

    private String loadChart(List<String> tools, List<CatalogEvidence> evidence, Set<Long> excludedAlbums) {
        try {
            tools.add("getPublicCategories");
            var categories = rankings.categories();
            var category = categories.stream().filter(item -> item.name() != null && item.name().contains("音乐")).findFirst()
                    .orElse(categories.isEmpty() ? null : categories.get(0));
            if (category == null) return "公开热度：当前没有可用的公开播放榜分类。";
            tools.add("getRankingList");
            var snapshot = rankings.ranking(category.id(), "playStatNum");
            int added = 0;
            for (var row : snapshot.rows()) {
                if (row.id() == null || excludedAlbums.contains(row.id()) || excludedDemo(row.title()) || added == 3) continue;
                evidence.add(new CatalogEvidence(row.id(), row.title(), "/album/" + row.id(),
                        category.name() + "公开播放榜参考，查询时间=" + snapshot.retrievedAt() + "；这是累计播放榜，不是个人喜好或旋律相似度。", "ranking"));
                added++;
            }
            return added == 0 ? "公开热度：播放榜没有可新增的合格公开专辑。" : "公开热度：附上" + category.name() + "播放榜中的公开专辑，只作热度参考；历史统计未经真实用户行为审计，不代表真实用户口碑。";
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            return "公开热度：播放榜暂时无法读取，本次不使用热度推测。";
        }
    }

    private int remember(ChatSessionService.SessionState session, Set<Long> tracks, Set<Long> albums) {
        if (session == null || session.getTurns() == null) return 0;
        int count = 0;
        for (var turn : session.getTurns()) {
            if (turn == null || !supports(turn.getQuestion())) continue;
            count++;
            Matcher matcher = PATH.matcher(turn.getAnswer() == null ? "" : turn.getAnswer());
            while (matcher.find()) {
                long id = Long.parseLong(matcher.group(2));
                if ("track".equals(matcher.group(1))) tracks.add(id); else albums.add(id);
            }
        }
        return count;
    }

    private String compose(boolean opinion, boolean habit, boolean refresh, int prior, int avoided, String context, String preference, String chart, List<CatalogEvidence> evidence) {
        StringBuilder answer = new StringBuilder();
        if (opinion) answer.append("不能根据旋律判断好不好听，也不会打分。歌词不作为好听依据。\n");
        else answer.append("这里只根据公开页面、本次会话和本人仍可公开的收听记录整理，不推断旋律是否好听。\n");
        answer.append(context).append('\n').append("短期会话：最近6轮中有 ").append(prior).append(" 次同类问题。");
        if (refresh) answer.append("本次已避开上一批 ").append(avoided).append(" 个声音或专辑。");
        answer.append('\n').append(preference).append('\n').append(chart);
        if (habit) answer.append("\n收听习惯会随时间变化，以上只代表近90天的阶段性倾向。");
        List<CatalogEvidence> current = evidence.stream().filter(item -> item.text() != null && item.text().startsWith("当前公开")).limit(2).toList();
        List<CatalogEvidence> next = evidence.stream().filter(item -> item.text() == null || !item.text().startsWith("当前公开")).limit(5).toList();
        if (!current.isEmpty()) answer.append("\n当前对象：").append(join(current));
        if (!next.isEmpty()) answer.append("\n可以继续看：\n").append(next.stream().map(item -> item.title() + " " + item.path()).collect(java.util.stream.Collectors.joining("\n")));
        else answer.append("\n目前没有足够的公开对象可以推荐，所以不会把猜测说成事实。");
        return answer.toString();
    }

    private String join(List<CatalogEvidence> items) {
        return items.stream().map(item -> item.title() + " " + item.path()).collect(java.util.stream.Collectors.joining("；"));
    }

    private boolean contains(String question, String... values) { return java.util.Arrays.stream(values).anyMatch(question::contains); }

    private boolean excludedDemo(String title) {
        return excludeLabeledDemo && title != null && (title.startsWith("演示·") || title.startsWith("演示片段 "));
    }
}
