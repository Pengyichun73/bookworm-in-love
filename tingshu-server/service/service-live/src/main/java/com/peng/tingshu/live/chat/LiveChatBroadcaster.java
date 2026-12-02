package com.peng.tingshu.live.chat;

import com.alibaba.fastjson.JSONObject;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 房间内广播：统一走 Redis Pub/Sub，单实例与多实例行为一致。
 */
@Component
public class LiveChatBroadcaster {

    private static final String CHANNEL_PREFIX = "live:chat:";

    private final StringRedisTemplate redisTemplate;
    private final RedisMessageListenerContainer listenerContainer;
    private final Map<Long, LiveRoomChannel> channels = new ConcurrentHashMap<>();

    public LiveChatBroadcaster(StringRedisTemplate redisTemplate,
                               RedisMessageListenerContainer listenerContainer) {
        this.redisTemplate = redisTemplate;
        this.listenerContainer = listenerContainer;
    }

    public void publish(Long roomId, Object payload) {
        JSONObject envelope = JSONObject.parseObject(JSONObject.toJSONString(payload));
        envelope.put("_traceId", com.peng.tingshu.common.trace.TraceContext.ensureId());
        redisTemplate.convertAndSend(CHANNEL_PREFIX + roomId, envelope.toJSONString());
    }

    public void subscribe(Long roomId, String sessionId, java.util.function.Consumer<String> consumer) {
        LiveRoomChannel channel = channels.computeIfAbsent(roomId, id -> {
            LiveRoomChannel created = new LiveRoomChannel(id);
            listenerContainer.addMessageListener(created, new ChannelTopic(CHANNEL_PREFIX + id));
            return created;
        });
        channel.sessions.put(sessionId, consumer);
    }

    public void unsubscribe(Long roomId, String sessionId) {
        LiveRoomChannel channel = channels.get(roomId);
        if (channel == null) {
            return;
        }
        channel.sessions.remove(sessionId);
        if (channel.sessions.isEmpty()) {
            listenerContainer.removeMessageListener(channel, new ChannelTopic(CHANNEL_PREFIX + roomId));
            channels.remove(roomId, channel);
        }
    }

    private static class LiveRoomChannel implements MessageListener {

        private final Long roomId;
        private final Map<String, java.util.function.Consumer<String>> sessions = new ConcurrentHashMap<>();

        private LiveRoomChannel(Long roomId) {
            this.roomId = roomId;
        }

        @Override
        public void onMessage(Message message, byte[] pattern) {
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            JSONObject envelope = JSONObject.parseObject(body);
            String traceId = envelope.getString("_traceId");
            envelope.remove("_traceId");
            String wirePayload = envelope.toJSONString();
            try (com.peng.tingshu.common.trace.TraceContext.Scope ignored = com.peng.tingshu.common.trace.TraceContext.open(
                    java.util.Map.of("traceId", com.peng.tingshu.common.trace.TraceContext.normalize(traceId),
                            "roomId", roomId.toString(), "event", "live_broadcast"))) {
                org.slf4j.LoggerFactory.getLogger("bookworm.live").info("直播消息广播，不记录消息正文");
                sessions.values().forEach(consumer -> consumer.accept(wirePayload));
            }
        }
    }
}
