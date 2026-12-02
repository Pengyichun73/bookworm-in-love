package com.peng.tingshu.live.chat;

import com.peng.tingshu.live.event.LiveMicNotificationEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 将连麦状态变化转成直播间内的 WebSocket 通知，避免业务服务直接依赖聊天处理器。
 */
@Component
@Slf4j
public class LiveMicNotificationListener {

    private final LiveChatWebSocketHandler webSocketHandler;

    public LiveMicNotificationListener(LiveChatWebSocketHandler webSocketHandler) {
        this.webSocketHandler = webSocketHandler;
    }

    @EventListener
    public void onMicNotification(LiveMicNotificationEvent event) {
        try (com.peng.tingshu.common.trace.TraceContext.Scope ignored =
                     com.peng.tingshu.common.trace.TraceContext.open(event.getTraceContext())) {
            if (event.getApproved() == null) {
                webSocketHandler.notifyMicApply(event.getRoomId(), event.getApplicantId());
                return;
            }
            webSocketHandler.notifyMicResult(event.getRoomId(), event.getApplicantId(), event.getApproved());
        } catch (Exception e) {
            log.warn("连麦状态通知发送失败, roomId={}, applicantId={}",
                    event.getRoomId(), event.getApplicantId(), e);
        }
    }
}
