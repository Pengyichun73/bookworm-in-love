package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate;
import com.peng.tingshu.ai.prompt.PromptTemplate;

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
            case "faq" -> PromptTemplate.KNOWLEDGE_FAQ_SCOPE.text();
            case "album" -> PromptTemplate.KNOWLEDGE_ALBUM_SCOPE.text();
            case "transcript" -> PromptTemplate.KNOWLEDGE_TRANSCRIPT_SCOPE.text();
            default -> PromptTemplate.KNOWLEDGE_UNKNOWN_SCOPE.text();
        };
        return PromptTemplate.KNOWLEDGE_EVIDENCE.render(Map.of(
                "kind", String.valueOf(candidate.getSourceKind()),
                "sourceId", String.valueOf(candidate.getSourceId()),
                "chunkId", String.valueOf(candidate.getChunkId()),
                "scope", scope,
                "title", String.valueOf(candidate.getTitle()),
                "content", String.valueOf(candidate.getContent())));
    }

    private KnowledgeGovernance() {
    }
}
