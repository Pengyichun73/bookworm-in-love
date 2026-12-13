package com.peng.tingshu.ai.service;

import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.album.CatalogEvidence;
import com.peng.tingshu.vo.user.PublicCreatorVo;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Pattern;

@Service
public class CreatorQuestionService {
    private static final Pattern QUOTED = Pattern.compile("[《“\"]([^》”\"]{1,80})[》”\"]");
    private final UserInfoFeignClient users;

    public CreatorQuestionService(UserInfoFeignClient users) { this.users = users; }

    public boolean supports(String question, Long creatorId) {
        if (question.matches(".*(我的订单|我的余额|我的会员|手机号|密码|登录|注册|私信|身份证|住址).*")) return false;
        if (Pattern.compile("[》”\"]\\s*的?\\s*(作者|创作者|演唱者|歌手)").matcher(question).find()) return false;
        String intent = QUOTED.matcher(question).replaceAll("");
        return intent.matches(".*(创作者|主播|歌手|作者|用户主页|热门用户|用户排名|用户搜索).*")
                || intent.matches(".*(查找|搜索|介绍).*用户.*")
                || creatorId != null && intent.matches(".*(这位|这个用户|他的|她的|作品|介绍|简介).*");
    }

    public CreatorAnswer query(String question, Long creatorId) {
        if (QUOTED.matcher(question).replaceAll("").matches("(?s).*(粉丝|月听众).*")) {
            return new CreatorAnswer("当前公开创作者接口不提供粉丝数或月听众，无法确认这些指标；公开专辑累计播放不能替代粉丝数或月听众。可以查询公开简介、作品及累计播放。",
                    "clarification", List.of());
        }
        try {
            String keyword = keyword(question);
            if (creatorId != null && QuestionScope.followUp(question) && !QUOTED.matcher(question).find()
                    && question.replaceAll("(请问|请|介绍一下|介绍|一下|这位|这个用户|当前|他的|她的|创作者|主播|歌手|作者|用户|公开|资料|作品|专辑|简介|有多少|多少|几个|几张|的|呢|吗|[，。？！,?!\\s])", "").isBlank()) keyword = "";
            List<PublicCreatorVo> records;
            if (creatorId != null && keyword.isBlank() && !question.matches(".*(热门|排行|排名|推荐|播放最多|最火).*")) {
                if (creatorId <= 0) return new CreatorAnswer("创作者编号无效，请重新打开主页。", "clarification", List.of());
                var result = users.creator(creatorId);
                if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) {
                    if (result != null && Integer.valueOf(404).equals(result.getCode())) return empty();
                    return unavailable();
                }
                records = List.of(result.getData());
            } else {
                var result = users.creators(keyword);
                if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) return unavailable();
                records = result.getData().records();
            }
            if (records.isEmpty()) return empty();
            var evidence = new java.util.ArrayList<>(records.stream().map(creator -> new CatalogEvidence(null, plain(creator.nickname(), 100), "/creator/" + creator.id(),
                    "创作者ID=" + creator.id() + "；公开专辑=" + creator.albumCount() + "；公开声音=" + creator.trackCount()
                            + "；公开专辑累计播放=" + creator.playCount() + "；公开简介=" + plain(creator.intro(), 300), "creator")).toList());
            if (!keyword.isBlank() && !question.matches(".*(有哪些|有什么|列出|列表).*")) {
                if (records.size() > 1 || !keyword.equalsIgnoreCase(records.get(0).nickname())) {
                    return new CreatorAnswer("尚不能唯一确认创作者，请从下方主页选择对应用户后继续提问，或补充完整昵称；不能将候选的作品和统计合并为同一个人。",
                            "clarification", evidence);
                }
            }
            String answer = records.stream().map(creator -> plain(creator.nickname(), 100) + "（ID " + creator.id() + "）："
                    + creator.albumCount() + " 张公开专辑、" + creator.trackCount() + " 个公开声音、" + creator.playCount() + " 次累计播放")
                    .collect(java.util.stream.Collectors.joining("\n"));
            String works = "";
            if (records.size() == 1 && question.matches(".*(作品|专辑).*")) {
                var result = users.creatorWorks(records.get(0).id());
                if (result != null && Integer.valueOf(200).equals(result.getCode()) && result.getData() != null) {
                    evidence.addAll(result.getData());
                    works = "\n最新公开专辑（最多5张）：" + result.getData().stream().map(item -> plain(item.title(), 100)).collect(java.util.stream.Collectors.joining("、"));
                } else works = "\n作品列表暂不可用，可稍后打开主页查看。";
            }
            return new CreatorAnswer((keyword.isBlank() && creatorId == null ? "按公开专辑累计播放量排序，最多显示前5位；不是月听众或粉丝榜：\n" : "公开创作者查询结果：\n")
                    + answer + (records.size() == 1 ? "\n简介：" + plain(records.get(0).intro(), 180) : "\n同名创作者请依据ID和主页区分。")
                    + works + "\n可打开下方主页查看公开作品，播放仍受会员或购买权限约束。", "ok", evidence);
        } catch (RuntimeException failure) {
            return unavailable();
        }
    }

    private String keyword(String question) {
        var quoted = QUOTED.matcher(question);
        if (quoted.find()) return quoted.group(1).trim();
        if (question.matches(".*(热门|排行|排名|推荐|播放最多|最火).*")) return "";
        String text = question.replaceAll("(请问|帮我|搜索|查询|查找|介绍一下|介绍|当前|这个用户|这位|他的|她的|用户主页|创作者|主播|歌手|作者|用户|有哪些|有什么|的作品|的专辑|的主页|主页|公开作品|公开资料|作品|专辑|简介|怎么样|一下|是谁)", " ")
                .replaceAll("[，。？！,?!：:的]", " ").trim().replaceAll("\\s+", " ");
        return text.length() <= 80 ? text : text.substring(0, 80);
    }

    private String plain(String text, int maximum) {
        if (text == null || text.isBlank()) return "暂未填写";
        String value = text.replaceAll("<[^>]*>|[\\p{Cc}]", " ");
        return value.substring(0, Math.min(value.length(), maximum));
    }

    private CreatorAnswer empty() { return new CreatorAnswer("未找到有公开作品的匹配创作者，请提供完整昵称或从主页发起查询。", "empty", List.of()); }
    private CreatorAnswer unavailable() { return new CreatorAnswer("创作者查询暂不可用，请稍后重试；暂时不能确认当前排名和作品数量。", "unavailable", List.of()); }
    public record CreatorAnswer(String answer, String status, List<CatalogEvidence> evidence) {}
}
