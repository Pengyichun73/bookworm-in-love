package com.peng.tingshu.live.chat;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.common.login.service.LoginTokenVerifier;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.TraceContext;
import com.peng.tingshu.live.config.LiveChatProperties;
import com.peng.tingshu.live.service.LiveRoomService;
import com.peng.tingshu.model.live.FromUser;
import com.peng.tingshu.model.live.SocketMsg;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.user.UserInfoVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class LiveChatWebSocketHandler extends TextWebSocketHandler {

    private static final String ONLINE_KEY_PREFIX = "live:online:";
    private static final String VIEWED_KEY_PREFIX = "live:viewed:";
    private static final String RATE_KEY_PREFIX = "live:chat:rate:";
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final LoginTokenVerifier tokenVerifier;
    private final LiveRoomService liveRoomService;
    private final LiveChatBroadcaster broadcaster;
    private final StringRedisTemplate redisTemplate;
    private final LiveChatProperties chatProperties;
    private final UserInfoFeignClient userInfoFeignClient;
    private final Map<String, LiveSession> sessions = new ConcurrentHashMap<>();

    public LiveChatWebSocketHandler(LoginTokenVerifier tokenVerifier,
                                    LiveRoomService liveRoomService,
                                    LiveChatBroadcaster broadcaster,
                                    StringRedisTemplate redisTemplate,
                                    LiveChatProperties chatProperties,
                                    UserInfoFeignClient userInfoFeignClient) {
        this.tokenVerifier = tokenVerifier;
        this.liveRoomService = liveRoomService;
        this.broadcaster = broadcaster;
        this.redisTemplate = redisTemplate;
        this.chatProperties = chatProperties;
        this.userInfoFeignClient = userInfoFeignClient;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long roomId = resolveRoomId(session);
        if (roomId == null) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        sessions.put(session.getId(), new LiveSession(session, roomId));
        try (TraceContext.Scope ignored = TraceContext.open(sessions.get(session.getId()).context())) {
            log.info("WebSocket 连接建立");
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        LiveSession liveSession = sessions.get(session.getId());
        if (liveSession == null) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }

        try (TraceContext.Scope ignored = TraceContext.open(liveSession.context())) {
            handleRoomMessage(liveSession, message);
        }
    }

    private void handleRoomMessage(LiveSession liveSession, TextMessage message) throws Exception {
        SocketMsg socketMsg;
        try {
            socketMsg = JSON.parseObject(message.getPayload(), SocketMsg.class);
        } catch (Exception e) {
            return;
        }
        if (socketMsg == null || !StringUtils.hasText(socketMsg.getMsgType())) {
            return;
        }

        switch (socketMsg.getMsgType()) {
            case "2" -> join(liveSession, socketMsg);
            case "0" -> refreshHeartbeat(liveSession);
            case "1" -> publishChat(liveSession, socketMsg);
            case "3" -> leave(liveSession);
            default -> {
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        LiveSession liveSession = sessions.remove(session.getId());
        if (liveSession != null) {
            try (TraceContext.Scope ignored = TraceContext.open(liveSession.context())) {
                leave(liveSession);
                log.info("WebSocket 连接关闭 code={}", status.getCode());
            }
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        LiveSession liveSession = sessions.get(session.getId());
        try (TraceContext.Scope ignored = TraceContext.open(liveSession == null ? Map.of() : liveSession.context())) {
            log.warn("直播 WebSocket 异常, sessionId={}", session.getId(), exception);
        }
        session.close(CloseStatus.SERVER_ERROR);
    }

    private void join(LiveSession liveSession, SocketMsg socketMsg) throws Exception {
        if (liveSession.authenticated) {
            return;
        }

        LoginTokenVerifier.LoginUser loginUser;
        try {
            loginUser = tokenVerifier.verify(socketMsg.getMsgContent() == null
                    ? null
                    : String.valueOf(socketMsg.getMsgContent()));
        } catch (Exception e) {
            send(liveSession.session, buildSystemMsg(liveSession.roomId, "-1", "token无效"));
            liveSession.session.close(new CloseStatus(4001, "token invalid"));
            return;
        }

        liveSession.userId = loginUser.getUserId();
        org.slf4j.MDC.put("userId", loginUser.getUserId().toString());
        liveSession.openId = loginUser.getOpenId();
        liveSession.authenticated = true;
        liveSession.connectionId = liveSession.session.getId() + "_" + UUID.randomUUID();
        loadProfile(liveSession);

        JSONObject joined = new JSONObject();
        joined.put("liveRoomId", liveSession.roomId);
        joined.put("msgType", "2");
        joined.put("msgContent", liveSession.userId);
        joined.put("time", LocalDateTime.now().format(TIME_FORMATTER));
        send(liveSession.session, joined);

        String onlineKey = ONLINE_KEY_PREFIX + liveSession.roomId;
        redisTemplate.opsForSet().add(onlineKey, liveSession.connectionId);
        redisTemplate.expire(onlineKey, Duration.ofSeconds(chatProperties.getHeartbeatTimeoutSeconds()));
        redisTemplate.expire(VIEWED_KEY_PREFIX + liveSession.roomId, Duration.ofHours(24));
        Long viewed = redisTemplate.opsForSet().add(
                VIEWED_KEY_PREFIX + liveSession.roomId, String.valueOf(loginUser.getUserId()));
        if (viewed != null && viewed > 0) {
            liveRoomService.increaseViewCount(liveSession.roomId);
        }

        broadcaster.subscribe(liveSession.roomId, liveSession.session.getId(),
                payload -> sendQuietly(liveSession.session, payload));

        FromUser fromUser = new FromUser();
        fromUser.setUserId(loginUser.getUserId());
        broadcastOnline(liveSession.roomId, fromUser);
    }

    private void refreshHeartbeat(LiveSession liveSession) {
        if (!liveSession.authenticated) {
            return;
        }
        String onlineKey = ONLINE_KEY_PREFIX + liveSession.roomId;
        redisTemplate.opsForSet().add(onlineKey, liveSession.connectionId);
        redisTemplate.expire(onlineKey, Duration.ofSeconds(chatProperties.getHeartbeatTimeoutSeconds()));
    }

    private void publishChat(LiveSession liveSession, SocketMsg socketMsg) throws Exception {
        if (!liveSession.authenticated || socketMsg.getMsgContent() == null) {
            return;
        }
        String content = String.valueOf(socketMsg.getMsgContent()).trim();
        int maxLength = chatProperties.getMaxMessageLength() == null ? 200 : chatProperties.getMaxMessageLength();
        if (content.isEmpty() || content.length() > maxLength) {
            return;
        }

        String rateKey = RATE_KEY_PREFIX + liveSession.userId;
        Boolean allowed = redisTemplate.opsForValue().setIfAbsent(
                rateKey, "1", Duration.ofSeconds(chatProperties.getRateLimitSeconds() == null ? 1 : chatProperties.getRateLimitSeconds()));
        if (!Boolean.TRUE.equals(allowed)) {
            send(liveSession.session, buildSystemMsg(liveSession.roomId, "5", "发送过于频繁，请稍后再试"));
            return;
        }

        JSONObject payload = new JSONObject();
        payload.put("liveRoomId", liveSession.roomId);
        payload.put("msgType", "1");
        payload.put("msgContent", content);
        payload.put("time", LocalDateTime.now().format(TIME_FORMATTER));
        JSONObject fromUser = new JSONObject();
        fromUser.put("userId", liveSession.userId);
        fromUser.put("nickname", liveSession.nickname);
        fromUser.put("avatarUrl", liveSession.avatarUrl);
        payload.put("fromUser", fromUser);

        broadcaster.publish(liveSession.roomId, payload);
        log.info("公聊发送完成，不记录消息正文");
    }

    private void leave(LiveSession liveSession) {
        if (!liveSession.authenticated || liveSession.connectionId == null) {
            return;
        }
        String onlineKey = ONLINE_KEY_PREFIX + liveSession.roomId;
        redisTemplate.opsForSet().remove(onlineKey, liveSession.connectionId);
        broadcaster.unsubscribe(liveSession.roomId, liveSession.session.getId());
        broadcastOnline(liveSession.roomId, null);
        liveSession.authenticated = false;
    }

    private void loadProfile(LiveSession liveSession) {
        liveSession.nickname = "听书人" + liveSession.userId;
        liveSession.avatarUrl = "";
        try {
            Result<UserInfoVo> result = userInfoFeignClient.getUserInfo(liveSession.userId);
            if (result != null && result.getData() != null) {
                UserInfoVo userInfo = result.getData();
                if (StringUtils.hasText(userInfo.getNickname())) {
                    liveSession.nickname = userInfo.getNickname();
                }
                if (StringUtils.hasText(userInfo.getAvatarUrl())) {
                    liveSession.avatarUrl = userInfo.getAvatarUrl();
                }
            }
        } catch (Exception e) {
            log.debug("直播间用户资料查询失败, userId={}", liveSession.userId);
        }
    }

    private void broadcastOnline(Long roomId, FromUser fromUser) {
        String onlineKey = ONLINE_KEY_PREFIX + roomId;
        Long size = redisTemplate.opsForSet().size(onlineKey);
        JSONObject payload = new JSONObject();
        payload.put("liveRoomId", roomId);
        payload.put("msgType", "4");
        payload.put("msgContent", size == null ? 0 : size.intValue());
        payload.put("time", LocalDateTime.now().format(TIME_FORMATTER));
        if (fromUser != null) {
            JSONObject user = new JSONObject();
            user.put("userId", fromUser.getUserId());
            user.put("nickname", "");
            user.put("avatarUrl", "");
            payload.put("fromUser", user);
        }
        broadcaster.publish(roomId, payload);
    }

    /**
     * 通知房间内所有连接有新连麦申请，由前端仅向房主展示待处理列表。
     */
    public void notifyMicApply(Long roomId, Long applicantId) {
        JSONObject payload = new JSONObject();
        payload.put("liveRoomId", roomId);
        payload.put("msgType", "6");
        payload.put("msgContent", applicantId);
        payload.put("time", LocalDateTime.now().format(TIME_FORMATTER));
        broadcaster.publish(roomId, payload);
    }

    /**
     * 通知房间内所有连接有连麦处理结果，由前端按申请人 id 过滤展示。
     */
    public void notifyMicResult(Long roomId, Long applicantId, boolean approved) {
        JSONObject payload = new JSONObject();
        payload.put("liveRoomId", roomId);
        payload.put("msgType", "7");
        JSONObject content = new JSONObject();
        content.put("userId", applicantId);
        content.put("approved", approved);
        payload.put("msgContent", content);
        payload.put("time", LocalDateTime.now().format(TIME_FORMATTER));
        broadcaster.publish(roomId, payload);
    }

    private JSONObject buildSystemMsg(Long roomId, String type, String content) {
        JSONObject payload = new JSONObject();
        payload.put("liveRoomId", roomId);
        payload.put("msgType", type);
        payload.put("msgContent", content);
        payload.put("time", LocalDateTime.now().format(TIME_FORMATTER));
        return payload;
    }

    private void send(WebSocketSession session, Object payload) throws Exception {
        if (session.isOpen()) {
            session.sendMessage(new TextMessage(JSON.toJSONString(payload)));
        }
    }

    private void sendQuietly(WebSocketSession session, String payload) {
        try {
            send(session, JSON.parse(payload));
        } catch (Exception e) {
            log.debug("直播消息推送失败, sessionId={}", session.getId());
        }
    }

    private Long resolveRoomId(WebSocketSession session) {
        String path = session.getUri() == null ? "" : session.getUri().getPath();
        String[] parts = path.split("/");
        if (parts.length == 0) {
            return null;
        }
        try {
            return Long.parseLong(parts[parts.length - 1]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static class LiveSession {
        private final WebSocketSession session;
        private final Long roomId;
        private boolean authenticated;
        private Long userId;
        private String openId;
        private String connectionId;
        private String nickname;
        private String avatarUrl;
        private final String traceId = TraceContext.normalize(TraceContext.currentId());

        private Map<String, String> context() {
            Map<String, String> context = new java.util.HashMap<>();
            context.put("traceId", traceId);
            context.put("roomId", roomId.toString());
            context.put("connectionId", session.getId());
            context.put("event", "websocket");
            if (userId != null) context.put("userId", userId.toString());
            return context;
        }

        private LiveSession(WebSocketSession session, Long roomId) {
            this.session = session;
            this.roomId = roomId;
        }
    }
}
