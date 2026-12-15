package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.LocalEmbeddingClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeChunkerTranscriptSyntheticGoldTest {
    @Test
    void tokenChunkingKeepsSubtitleCuesWholeAcrossRequestBoundaries() {
        var config = new KnowledgeRetrievalProperties();
        config.getChunking().setEnabled(true);
        config.getChunking().setMaxTokens(128);
        config.getChunking().setOverlapTokens(8);
        var local = mock(LocalEmbeddingClient.class);
        when(local.splitTokens(anyString(), anyString(), anyInt(), anyInt(), anyBoolean()))
                .thenAnswer(invocation -> List.of(invocation.getArgument(1, String.class)));
        var chunker = new KnowledgeChunker(config, local, new AiProperties());
        String title = "合成字幕金标";
        String header = "审核字幕；专辑ID=1；声音ID=2；版本=3";
        String firstCue = "[1000ms–2000ms] " + "甲".repeat(7000);
        String secondCue = "[3000ms–4000ms] " + "乙".repeat(7000);
        String thirdCue = "[5000ms–6000ms] " + "丙".repeat(100);
        String body = header + "\n" + firstCue + "\n" + secondCue + "\n" + thirdCue;

        var chunks = chunker.split("transcript", title, body);

        assertEquals(List.of(firstCue + "\n", secondCue + "\n" + thirdCue), chunks);
        verify(local).splitTokens(title + "\n" + header + "\n", firstCue + "\n", 128, 8, true);
        verify(local).splitTokens(title + "\n" + header + "\n", secondCue + "\n" + thirdCue, 128, 8, true);
    }
}
