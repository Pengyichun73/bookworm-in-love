package com.peng.tingshu.ai.vo;

import lombok.Data;

@Data
public class ChatRequest {
    private String sessionId;
    private String requestId;
    private String retryTraceId;
    private Long confirmedRevisionId;
    private boolean guestContextConsent;
    private java.util.List<GuestTurn> guestTurns;

    public record GuestTurn(String questionId, String question, String answer, String status,
                            Long trackId, Long albumId, Long creatorId) {}

    private String question;
    private Long albumId;
    private Long trackId;
    private Long creatorId;
    private Long rankingCategoryId;
    private String rankingDimension;
    private String analysisMode;
    private Long spoilerUntilMs;
    private String pagePath;
    private String pageTitle;
    private Long playbackPositionMs;
    private String sourceVersion;
}
