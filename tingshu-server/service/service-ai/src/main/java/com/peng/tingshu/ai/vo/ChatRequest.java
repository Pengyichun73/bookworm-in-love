package com.peng.tingshu.ai.vo;

import lombok.Data;

@Data
public class ChatRequest {
    private String sessionId;
    private String question;
    private Long albumId;
}
