package com.peng.tingshu.ai.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class KnowledgeKeywords {
    private static final List<List<String>> VOCABULARY = List.of(
            List.of("字幕", "歌词"), List.of("上传", "提交"), List.of("格式", "编码", "lrc", "srt", "vtt", "utf-8"),
            List.of("会员", "vip"), List.of("订阅"), List.of("书架", "收藏"), List.of("试听", "试播"),
            List.of("免费"), List.of("付费", "收费", "标价"), List.of("已购买", "已购", "买过", "已经购买"), List.of("购买"),
            List.of("单曲", "本曲"), List.of("整专辑", "整辑"), List.of("预览"),
            List.of("余额"), List.of("支付", "付款"), List.of("结算", "报价", "价格", "计价", "金额"),
            List.of("退款", "退钱"), List.of("订单", "购买记录"), List.of("微信", "扫码", "二维码"),
            List.of("审核", "待审", "发布"), List.of("修改", "编辑", "改一行", "覆盖"),
            List.of("音频版本", "媒体版本", "替换音频", "换掉"), List.of("时间轴", "踩点"),
            List.of("来源", "授权", "版权", "权利"), List.of("演示", "嘟嘟"), List.of("纯音乐"),
            List.of("追溯号", "追踪号", "traceid"), List.of("加载", "网络", "错误", "故障", "排障"),
            List.of("引用", "证据"), List.of("准确率", "正确率"), List.of("token", "密码", "凭据"),
            List.of("专辑", "合辑"), List.of("歌曲", "声音", "音频"), List.of("歌手", "演唱者"), List.of("创作者", "主播", "上传者"), List.of("音质", "码率")
    );
    private static final Pattern QUOTED = Pattern.compile("[《“\"]([^》”\"]{1,80})[》”\"]");

    public static List<List<String>> groups(String question) {
        if (question == null || question.isBlank()) return List.of();
        String normalized = question.toLowerCase(Locale.ROOT);
        List<List<String>> groups = new ArrayList<>();
        var quoted = QUOTED.matcher(normalized);
        if (quoted.find()) groups.add(List.of(quoted.group(1).trim()));
        for (var group : VOCABULARY) {
            if (group.stream().anyMatch(normalized::contains) && groups.size() < 12) groups.add(group);
        }
        for (String phrase : new LinkedHashSet<>(List.of(normalized.split("[\\s，。？！,?!]+")))) {
            if (!phrase.isBlank() && groups.size() < 12) {
                String term = phrase.substring(0, Math.min(80, phrase.length()));
                if (groups.stream().noneMatch(group -> group.contains(term))) groups.add(List.of(term));
            }
        }
        return groups;
    }

    private KnowledgeKeywords() {
    }
}
