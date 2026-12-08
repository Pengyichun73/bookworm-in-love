package com.peng.tingshu.ai.vo;

import lombok.Data;

@Data
public class CancelChatRequest {
    private String traceId;
    private String sessionId;
}
