package com.peng.tingshu.live.event;

import lombok.Getter;

/**
 * 连麦申请状态变化事件。
 * approved 为 null 表示新的连麦申请，否则表示主播处理结果。
 */
@Getter
public class LiveMicNotificationEvent {

    private final Long roomId;
    private final Long applicantId;
    private final Boolean approved;
    private final java.util.Map<String, String> traceContext;

    private LiveMicNotificationEvent(Long roomId, Long applicantId, Boolean approved) {
        this.roomId = roomId;
        this.applicantId = applicantId;
        this.approved = approved;
        this.traceContext = com.peng.tingshu.common.trace.TraceContext.snapshot();
    }

    public static LiveMicNotificationEvent applied(Long roomId, Long applicantId) {
        return new LiveMicNotificationEvent(roomId, applicantId, null);
    }

    public static LiveMicNotificationEvent handled(Long roomId, Long applicantId, boolean approved) {
        return new LiveMicNotificationEvent(roomId, applicantId, approved);
    }
}
