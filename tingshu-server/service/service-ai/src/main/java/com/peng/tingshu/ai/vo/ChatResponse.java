package com.peng.tingshu.ai.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ChatResponse {
    private String sessionId;
    private String requestId;
    private String questionId;
    private Long currentRevisionId;
    private String answer;
    private List<Citation> citations = new ArrayList<>();
    private String retrievalMode;
    private boolean hydeUsed;
    private List<String> toolsUsed = new ArrayList<>();
    private long latencyMs;
    private String traceId;
    private String answerMode;
    private String queryStatus;
    private RankingSnapshot ranking;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
    private List<MediaCardVo> mediaCards = new ArrayList<>();
    private List<com.peng.tingshu.vo.album.CatalogEvidence> businessEvidence = new ArrayList<>();

    @Data
    public static class Citation {
        private Long chunkId;
        private Long documentId;
        private String title;
        private String snippet;
        private Double score;
        private Long trackId;
        private Long startMs;
        private Long endMs;
        private Long revisionId;
        private String sourceKind;
        private Long sourceId;
    }
}
