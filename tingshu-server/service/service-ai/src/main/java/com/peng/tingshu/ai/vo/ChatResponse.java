package com.peng.tingshu.ai.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ChatResponse {
    private String answer;
    private List<Citation> citations = new ArrayList<>();
    private String retrievalMode;
    private boolean hydeUsed;
    private List<String> toolsUsed = new ArrayList<>();
    private long latencyMs;
    private String traceId;

    @Data
    public static class Citation {
        private Long chunkId;
        private Long documentId;
        private String title;
        private String snippet;
        private Double score;
    }
}
