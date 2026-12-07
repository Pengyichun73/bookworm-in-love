package com.peng.tingshu.ai.service;

import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.vo.album.CatalogEvidence;
import com.peng.tingshu.vo.album.CatalogQuery;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Pattern;

@Service
public class CatalogQuestionService {
    private static final Pattern QUOTED = Pattern.compile("[《“\"]([^》”\"]{1,80})[》”\"]");
    private final AssistantFeignClient client;

    public CatalogQuestionService(AssistantFeignClient client) { this.client = client; }

    public List<CatalogEvidence> query(String question, Long albumId, Long trackId) {
        if (question.matches("(你好|您好|谢谢|再见|hello|hi)[！!。. ]*")) return List.of();
        String intent = QUOTED.matcher(question).replaceAll("");
        boolean ranking = contains(intent, "排行", "热门", "热度", "播放最多");
        boolean latest = contains(intent, "最新", "新增", "新专辑", "最近上架");
        boolean comments = contains(intent, "评论", "评价", "口碑", "听众");
        String keyword = keyword(question);
        boolean explicit = QUOTED.matcher(question).find();
        if (albumId == null && trackId == null && keyword.isBlank() && !ranking && !latest
                && !contains(question, "推荐", "专辑", "歌曲", "音频", "有声书")) return List.of();
        var request = new CatalogQuery(keyword,
                ranking || latest || explicit ? null : albumId, ranking || latest || explicit ? null : trackId,
                ranking ? "ranking" : "latest", comments);
        try {
            var result = client.catalog(request);
            if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) throw new IllegalStateException();
            return result.getData().isEmpty() ? List.of(new CatalogEvidence(null, "未查到匹配专辑", "", "实时查询无匹配结果，请提供作品完整名称或明确版本。", "catalog")) : result.getData();
        } catch (RuntimeException failure) {
            return List.of(new CatalogEvidence(null, "实时查询暂不可用", "", "业务查询失败，不能把旧知识当成当前专辑状态。", "catalog"));
        }
    }

    public String keyword(String question) {
        var quoted = QUOTED.matcher(question);
        if (quoted.find()) return quoted.group(1).trim();
        String text = question.replaceAll("(最近上架|最近新增|最近|最新|新增|新专辑|新上架|排行榜|排行|播放最多|热门|热度|请问|请|帮我|给我|推荐|搜索|查找|查询|有没有|有哪些|有什么|什么|我想听|我想找|我想|关于|这张|这个|这首|当前|正在播放|的内容|的标签|的评论|的评价|怎么样|好不好|是什么|介绍一下|介绍|一下|一些|几本|几首|几张|几部|专辑|歌曲|音频|有声书)", " ")
                .replaceAll("[，。？！,?!：:]", " ").trim().replaceAll("\\s+", " ");
        if (contains(question, "订单", "支付", "会员", "余额", "登录", "密码") && !quoted.find(0)) return "";
        if (text.matches("[的了呢啊吗 ]*") || contains(question, "最新", "新增", "最近上架")
                && text.replaceAll("公开|[的了呢啊吗\\s]", "").isEmpty()) return "";
        return text.substring(0, Math.min(80, text.length()));
    }

    public boolean needsClarification(String question, Long albumId, Long trackId, List<CatalogEvidence> evidence) {
        String keyword = keyword(question);
        if (keyword.isBlank() || !QUOTED.matcher(question).find() && (albumId != null || trackId != null)) return false;
        if (QUOTED.matcher(question).replaceAll("").matches(".*(推荐|有哪些|有什么|列出|列表|最新|新增|热门|排行).*")) return false;
        var matches = evidence.stream().filter(item -> item.albumId() != null && "catalog".equals(item.source())).toList();
        return !matches.isEmpty() && (matches.size() > 1 || !keyword.equalsIgnoreCase(matches.get(0).title()));
    }

    public boolean isDirectQuestion(String question, Long albumId, Long trackId) {
        String intent = QUOTED.matcher(question).replaceAll("");
        if (contains(intent, "为什么", "比较", "对比", "推荐理由", "剧情", "歌词", "字幕", "总结", "摘要", "好听", "怎么样", "评论", "评价", "口碑")) return false;
        if (contains(intent, "最近新增", "最近上架", "最新专辑", "新增的公开专辑")) return true;
        boolean identified = QUOTED.matcher(question).find() || albumId != null || trackId != null;
        return identified && contains(intent, "介绍", "简介", "几个声音", "多少集", "分类", "标签", "完结", "属于", "上架", "作者");
    }

    private boolean contains(String text, String... terms) {
        return java.util.Arrays.stream(terms).anyMatch(text::contains);
    }
}
