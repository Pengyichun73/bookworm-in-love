package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate;
import com.peng.tingshu.ai.client.SiliconFlowClient.ScoredChunk;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KnowledgeDiversitySyntheticGoldTest {
    @Test
    void removesExactDuplicateAndKeepsRequiredEvidenceFromAnotherSource() {
        var properties = new KnowledgeRetrievalProperties();
        properties.getDiversity().setEnabled(true);
        properties.getDiversity().setMaxPerSource(1);
        var selector = new KnowledgeDiversity(properties);

        var ranked = List.of(
                candidate(101, 41, "登记凭证需由两名值班员共同签署，方可生效。", 0.99),
                candidate(102, 41, "登记凭证需由两名值班员共同签署，方可生效。", 0.98),
                candidate(103, 41, "纸质副本应存入蓝色档案柜。", 0.96),
                candidate(201, 42, "交接时须核对六位短码 CEDAR-406。", 0.90));

        var selected = selector.select(ranked, 2);

        assertEquals(List.of(101L, 201L), selected.stream()
                .map(item -> item.getCandidate().getChunkId()).toList());
    }

    private static ScoredChunk candidate(long chunkId, long sourceId, String content, double score) {
        var candidate = new ChunkCandidate(chunkId, sourceId, content, "合成事务规则", score);
        candidate.setSourceKind("faq");
        candidate.setSourceId(sourceId);
        return new ScoredChunk(candidate, score);
    }
}
