package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate;

import java.util.Map;

public final class KnowledgeGovernance {
    private static final Map<String, String> RETIRED_SEEDS = Map.of(
            "会员与订阅说明", "## 会员权益\n会员可以免费收听标注为 VIP 免费的专辑。\n\n## 订阅与购买\n订阅是把专辑加入书架，购买是获得付费专辑的收听权限，两者不同。\n\n## 退款\n虚拟内容一经购买不支持无理由退款，若支付异常请联系人工客服。",
            "订单与支付常见问题", "## 支付方式\n支持微信支付与账户余额支付。\n\n## 订单状态\n未支付订单会在一段时间后自动关闭，已支付订单可在“我的订单”查看。\n\n## 支付未到账\n若扣款成功但订单未更新，请稍后刷新；仍未更新请提供订单号联系人工客服。"
    );

    public static boolean isRetiredSeed(String title, String content) {
        String retired = title == null ? null : RETIRED_SEEDS.get(title);
        return retired != null && content != null && retired.equals(content.replace("\r\n", "\n"));
    }

    public static String describe(ChunkCandidate candidate) {
        String scope = switch (candidate.getSourceKind() == null ? "" : candidate.getSourceKind()) {
            case "faq" -> "平台说明：仅解释片段明示的规则与排障步骤，不代表当前账号、订单或余额状态；场景示例不代表真实业务记录。";
            case "album" -> "专辑资料：仅为公开标题与简介，不是音频正文，不能据此编写歌词、剧情或当前收听权限。";
            case "transcript" -> "审核字幕：仅覆盖本片段标出的声音、字幕版本和时间范围，不能概括全篇或续写未提供的正文。";
            default -> "未识别来源：不能作为已确认的业务事实。";
        };
        return "【来源类型=" + candidate.getSourceKind() + "；来源ID=" + candidate.getSourceId()
                + "；片段ID=" + candidate.getChunkId() + "】\n适用范围：" + scope
                + "\n资料标题：" + candidate.getTitle() + "\n资料正文：\n" + candidate.getContent();
    }

    private KnowledgeGovernance() {
    }
}
