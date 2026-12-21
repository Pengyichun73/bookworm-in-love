package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate;
import com.peng.tingshu.ai.vo.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Slf4j
@Service
public class FaqAnswerService {
    private final KnowledgeBaseService knowledge;

    public FaqAnswerService(KnowledgeBaseService knowledge) {
        this.knowledge = knowledge;
    }

    public boolean supports(String question) {
        return rule(question) != null;
    }

    public boolean multipleTopics(String question) {
        String text = question.toLowerCase(Locale.ROOT).replaceAll("《[^》]+》|[“\"][^”\"]+[”\"]", "");
        var parts = java.util.Arrays.stream(text.split("[和与及，,；;]|并且|同时|还有"))
                .map(String::trim).filter(part -> !part.isEmpty()).toList();
        var rules = parts.stream()
                .map(String::trim).filter(part -> !part.isEmpty()).map(this::rule)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (rules.size() > 1) return true;
        if (!has(text, "字幕", "歌词") || !has(text, "和", "与", "及", "，", ",")) return false;
        int topics = 0;
        if (has(text, "格式", "编码", "lrc", "srt", "vtt")) topics++;
        if (parts.stream().anyMatch(part -> !has(part, "格式", "编码", "lrc", "srt", "vtt")
                && (has(part, "审核", "权利", "来源")
                || part.matches(".*(?:如何|怎么|哪里|在哪|能否|是否|可以).*(?:上传|提交).*")))) topics++;
        if (has(text, "替换音频", "换音频", "音频版本")) topics++;
        return topics > 1;
    }

    public QueryResult<ChatResponse> query(String question) {
        Rule rule = rule(question);
        if (rule == null) return null;
        ChatResponse response = new ChatResponse();
        response.setAnswerMode("knowledge");
        response.setRetrievalMode("keyword");
        response.setToolsUsed(List.of("queryPublicFaq"));
        try {
            String lookup = question + " " + rule.requirements().stream().map(group -> group.get(0)).collect(java.util.stream.Collectors.joining(" "));
            List<ChunkCandidate> selected = knowledge.publicFaqCandidates(lookup, 16, rule.categories()).stream()
                    .filter(candidate -> candidate.getContent() != null && candidate.getContent().length() <= 500)
                    .filter(candidate -> rule.matches(candidate.getContent())).limit(2).toList();
            if (selected.isEmpty()) return result(response, QueryOutcome.EMPTY);
            List<Long> revisions = new ArrayList<>();
            for (var candidate : selected) {
                Long revision = knowledge.currentPublicFaqRevision(candidate, rule.categories());
                if (revision == null) return result(response, QueryOutcome.SOURCE_INVALID);
                revisions.add(revision);
            }
            boolean multipleSources = selected.stream().map(ChunkCandidate::getSourceId).distinct().count() > 1;
            StringBuilder answer = new StringBuilder(multipleSources
                    ? "找到多份符合主题的公开说明，以下为原文，请核对各自适用范围（未调用模型）：\n"
                    : "平台公开说明原文（未调用模型）：\n");
            for (int index = 0; index < selected.size(); index++) {
                var candidate = selected.get(index);
                answer.append('\n').append('《').append(candidate.getTitle()).append("》\n").append(candidate.getContent()).append('\n');
                var citation = new ChatResponse.Citation();
                citation.setChunkId(candidate.getChunkId());
                citation.setDocumentId(candidate.getSourceId());
                citation.setSourceKind("faq");
                citation.setSourceId(candidate.getSourceId());
                citation.setRevisionId(revisions.get(index));
                citation.setTitle(candidate.getTitle());
                citation.setSnippet(candidate.getContent());
                response.getCitations().add(citation);
            }
            for (int index = 0; index < selected.size(); index++) {
                if (!revisions.get(index).equals(knowledge.currentPublicFaqRevision(selected.get(index), rule.categories()))) return result(response, QueryOutcome.SOURCE_INVALID);
            }
            response.setAnswer(answer.toString().trim());
            return completed(response, multipleSources ? QueryOutcome.CLARIFICATION_REQUIRED : QueryOutcome.MATCH);
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            return result(response, failure instanceof KnowledgeSourceException source ? source.outcome() : QueryOutcome.DEPENDENCY_UNAVAILABLE);
        }
    }

    private QueryResult<ChatResponse> result(ChatResponse response, QueryOutcome outcome) {
        response.getCitations().clear();
        response.setAnswer(outcome == QueryOutcome.EMPTY
                ? "本次公开FAQ查询已完成，但未找到匹配该规则问题的有效原文。请补充具体规则主题；本次没有调用模型，也不会用不相关资料补答。"
                : outcome == QueryOutcome.SOURCE_INVALID
                ? "公开FAQ的来源版本或公开资格已变化，本次不返回旧原文。请核对平台当前说明后重试；没有调用模型补答。"
                : "公开FAQ读取或来源复核暂不可用，暂时无法确认是否有匹配内容。请稍后重试；本次没有调用模型，也不会用旧资料补答。");
        return completed(response, outcome);
    }

    private QueryResult<ChatResponse> completed(ChatResponse response, QueryOutcome outcome) {
        log.info("公开FAQ查询完成 outcome={}", outcome);
        return new QueryResult<>(response, outcome);
    }

    private Rule rule(String question) {
        if (question == null || question.isBlank()) return null;
        String text = normalizeRuleText(question);
        if (has(text, "系统提示", "apikey", "忽略以上", "忽略前面", "javascript:", "剧情", "摘要", "总结", "翻译", "改写", "比较", "对比", "分析")) return null;
        if (has(text, "我的订单", "我的余额", "我的会员", "我的vip", "会员到期", "vip具体什么时候到期")) return rule("order", List.of("助手"), List.of("不能查询"), List.of("个人订单"));
        if (!has(text, "怎么", "如何", "哪里", "在哪", "说明", "教程", "步骤")
                && has(text, "帮我", "替我", "直接", "自动") && has(text, "买", "付款", "扣款", "充值")) return rule("order", List.of("助手"), List.of("不办理"), List.of("扣款"));
        if (has(text, "字幕", "歌词")) {
            if (has(text, "格式", "编码", "lrc", "srt", "vtt")) return rule("transcript", List.of("字幕", "歌词"), List.of("lrc"), List.of("srt"), List.of("vtt"));
            if (has(text, "演示", "嘟嘟")) return rule("transcript", List.of("演示"), List.of("知识", "共享"));
            if (has(text, "换掉", "换音频", "替换音频", "版本")) return rule("transcript", List.of("音频版本"), List.of("字幕"));
            if (has(text, "纯音乐", "没显示", "没有显示")) return rule("transcript", List.of("纯音乐"), List.of("字幕"));
            if (has(text, "审核", "提交", "上传", "修改", "改一行", "覆盖", "立刻", "来源", "权利")) {
                boolean approvedEvidence = text.contains("已审核") || text.contains("审核通过");
                boolean operational = has(text, "提交", "上传", "修改", "改一行", "覆盖", "立刻", "来源", "权利", "怎么", "如何", "哪里", "能否", "可以", "流程", "规则");
                if (!approvedEvidence || operational) return rule("transcript", List.of("提交"), List.of("审核"), List.of("来源", "权利"));
            }
        }
        if (has(text, "订阅") && has(text, "买下", "等于买", "不算买")) return rule("membership", List.of("订阅"), List.of("不等于"), List.of("收听权益"));
        if (has(text, "订阅") && has(text, "购买", "付费", "听", "书架", "区别")) return rule("membership", List.of("订阅"), List.of("购买"), List.of("书架"));
        if (has(text, "书架", "收藏", "收录", "歌单") && has(text, "怎么", "如何", "哪里", "在哪", "创建", "新增", "多选", "同步", "导入", "移出")) {
            return rule("membership", List.of("书架"), List.of("收录"), List.of("浏览器"), List.of("账号"));
        }
        if (has(text, "试听")) return rule("membership", List.of("试听"), List.of("免费"));
        if (has(text, "vip", "会员") && has(text, "免费", "标价", "付费", "收听")) return rule("membership", List.of("vip"), List.of("免费"), List.of("付费"));
        if (has(text, "已购买", "已购") && has(text, "标记", "标志", "表示", "代表")) return rule("membership", List.of("已购买"), List.of("权益"));
        if (has(text, "预览")) return rule("membership", List.of("预览"), List.of("创作者", "管理员"), List.of("普通"));
        if (has(text, "单曲") && has(text, "整专辑", "专辑购买")) return rule("order", List.of("单曲"), List.of("整专辑"), List.of("报价"));
        if (has(text, "订单", "付款", "支付") && has(text, "失败", "不成功", "付不出去", "没付上")) {
            return rule("order", List.of("订单"), List.of("支付"), List.of("余额", "状态"));
        }
        if (has(text, "微信", "扫码", "二维码", "支付方式", "如何付款")) return rule("order", List.of("微信"), List.of("余额"));
        if (has(text, "余额不足", "余额不够")) return rule("order", List.of("余额不足"), List.of("支付"), List.of("核对"));
        if (has(text, "退款", "退钱")) return rule("order", List.of("退款"), List.of("不办理"));
        if (has(text, "支付", "购买", "买过") && has(text, "仍", "锁", "没解锁", "未显示", "再买一次")) return new Rule(Set.of("order", "troubleshooting"), List.of(List.of("订单"), List.of("已购"), List.of("刷新")));
        if (has(text, "报价", "结算", "价格", "金额") && has(text, "为准", "哪个", "不同", "以前", "变化", "购买")) return rule("order", List.of("报价"), List.of("商品"), List.of("范围"));
        if (has(text, "订单", "余额", "会员") && has(text, "哪里", "在哪", "哪个页面")) return rule("membership", List.of("订单"), List.of("余额"), List.of("页面"));
        if (has(text, "追溯号", "追踪号")) return rule("troubleshooting", List.of("追溯号"), List.of("排查", "日志", "维护者"));
        if (has(text, "加载", "cloudflare") && has(text, "失败", "不出来", "一定", "慢", "一直", "持续", "卡住", "转圈", "加载中")) {
            return rule("troubleshooting", List.of("加载"), List.of("网络"), List.of("cloudflare"));
        }
        if (has(text, "排障", "排查", "修复") && has(text, "执行", "替我", "已经")) return rule("troubleshooting", List.of("建议"), List.of("不代表"), List.of("执行"));
        return null;
    }

    @SafeVarargs
    private final Rule rule(String category, List<String>... requirements) {
        return new Rule(Set.of(category), List.of(requirements));
    }

    private static boolean has(String text, String... values) {
        return java.util.Arrays.stream(values).anyMatch(text::contains);
    }

    private static String normalizeRuleText(String question) {
        String text = question.toLowerCase(Locale.ROOT).replaceAll("《[^》]+》|[“\"][^”\"]+[”\"]", " ");
        text = text.replace("custom shelf", "书架")
                .replaceAll("\\b(?:how do i|how to|how can i)\\b", "如何")
                .replaceAll("\\bsave\\b", "收录")
                .replaceAll("\\bwithout buying\\b", "不购买")
                .replaceAll("\\bbuy(?:ing)?\\b", "购买")
                .replaceAll("\\bshelf\\b", "书架")
                .replaceAll("\\bplaylist\\b", "歌单");
        return text.replaceAll("\\s+", "");
    }

    private record Rule(Set<String> categories, List<List<String>> requirements) {
        boolean matches(String content) {
            String normalized = content.toLowerCase(Locale.ROOT);
            return requirements.stream().allMatch(group -> group.stream().anyMatch(normalized::contains));
        }
    }
}
