package com.peng.tingshu.search.receiver;

import com.alibaba.fastjson.JSONObject;

import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.util.MD5;
import com.peng.tingshu.search.service.MqOpsService;
import com.peng.tingshu.search.service.SearchFailureStore;
import com.rabbitmq.client.Channel;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Author:huzhongkui
 * Date: 2025-03-21 星期五 10:16:24
 * Description:
 */

@Component
@Slf4j
public class SearchInfoListener {

    private static final String FAILURE_KEY = "search:mq:failures";
    private static final DefaultRedisScript<Long> RETRY_SCRIPT = new DefaultRedisScript<>(
            "local count = redis.call('INCR', KEYS[1]); redis.call('EXPIRE', KEYS[1], 86400); return count", Long.class);
    private static final DefaultRedisScript<Long> FAILURE_SCRIPT = new DefaultRedisScript<>(
            "redis.call('LPUSH', KEYS[1], ARGV[1]); redis.call('LTRIM', KEYS[1], 0, 199); "
                    + "redis.call('EXPIRE', KEYS[1], 604800); return 1", Long.class);

    @Autowired
    private MqOpsService mqOpsService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private SearchFailureStore failureStore;


    @RabbitListener(bindings = @QueueBinding(value = @Queue(value = MqConst.QUEUE_ALBUM_UPPER, durable = "true"),
            exchange = @Exchange(value = MqConst.EXCHANGE_ALBUM, durable = "true"),
            key = MqConst.ROUTING_ALBUM_UPPER))
    @SneakyThrows
    public void listenAlbumInfoUpper(String albumId, Message message, Channel channel) {
        consumeAlbum("upper", albumId, message, channel, () -> mqOpsService.albumUpper(albumId));
    }


    @RabbitListener(bindings = @QueueBinding(value = @Queue(value = MqConst.QUEUE_ALBUM_LOWER, durable = "true"),
            exchange = @Exchange(value = MqConst.EXCHANGE_ALBUM, durable = "true"),
            key = MqConst.ROUTING_ALBUM_LOWER))
    @SneakyThrows
    public void listenAlbumInfoLower(String albumId, Message message, Channel channel) {
        consumeAlbum("lower", albumId, message, channel, () -> mqOpsService.albumLower(albumId));
    }

    @RabbitListener(bindings = @QueueBinding(value = @Queue(value = MqConst.QUEUE_CREATOR_SEARCH_UPDATE, durable = "true"),
            exchange = @Exchange(value = MqConst.EXCHANGE_USER, durable = "true"),
            key = {MqConst.ROUTING_CREATOR_SEARCH_UPDATE, MqConst.ROUTING_CREATOR_SEARCH_ELIGIBILITY}))
    public void listenCreatorChanged(String userId, Message message, Channel channel) throws IOException {
        boolean refreshWorks = MqConst.ROUTING_CREATOR_SEARCH_UPDATE.equals(message.getMessageProperties().getReceivedRoutingKey());
        consumeAlbum(refreshWorks ? "creator-profile" : "creator-eligibility", userId, message, channel,
                () -> mqOpsService.creatorChanged(userId, refreshWorks));
    }

    @RabbitListener(bindings = @QueueBinding(value = @Queue(value = MqConst.QUEUE_ES_ALBUM_STAT, durable = "true"),
            exchange = @Exchange(value = MqConst.EXCHANGE_ES_ALBUM_STAT, durable = "true"),
            key = MqConst.ROUTING_ES_ALBUM_STAT))
    @SneakyThrows
    public void listenAlbumStatUpdate(String content, Message message, Channel channel) {
        JSONObject payload;
        try {
            payload = JSONObject.parseObject(content, JSONObject.class);
            if (payload == null || !StringUtils.hasText(payload.getString("orderNo"))
                    || payload.getLong("userId") == null || payload.getLong("userId") <= 0) {
                throw new IllegalArgumentException("Invalid statistics payload");
            }
        } catch (RuntimeException failure) {
            retainFailure("stat", content, message, channel, failure);
            return;
        }
        try {
            mqOpsService.updateAlbumStatNum(payload);
        } catch (Exception failure) {
            retainFailure("stat", content, message, channel, failure);
            return;
        }
        channel.basicAck(message.getMessageProperties().getDeliveryTag(), false);
    }

    private void consumeAlbum(String operation, String albumId, Message message, Channel channel, Runnable action)
            throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            if (!StringUtils.hasText(albumId) || Long.parseLong(albumId) <= 0) {
                throw new IllegalArgumentException("Invalid album id");
            }
        } catch (IllegalArgumentException failure) {
            retainFailure(operation, albumId, message, channel, failure);
            return;
        }
        String messageId = message.getMessageProperties().getMessageId();
        String retryKey = "search:mq:retry:" + operation + ":"
                + MD5.encrypt(StringUtils.hasText(messageId) ? messageId : albumId);
        try {
            action.run();
        } catch (Exception failure) {
            Long count;
            try {
                count = redisTemplate.execute(RETRY_SCRIPT, List.of(retryKey));
                if (count == null) throw new IllegalStateException("Retry counter unavailable");
            } catch (RuntimeException storageFailure) {
                log.error("ES 消息重试计数不可用，operation={}，消息重新入队", operation);
                channel.basicNack(deliveryTag, false, true);
                return;
            }
            if (count >= 3) {
                if (retainFailure(operation, albumId, message, channel, failure)) {
                    clearRetry(retryKey, operation);
                }
            } else {
                log.warn("ES 消息等待重试，operation={}，attempt={}，failureType={}",
                        operation, count, failure.getClass().getSimpleName());
                channel.basicNack(deliveryTag, false, true);
            }
            return;
        }
        clearRetry(retryKey, operation);
        channel.basicAck(deliveryTag, false);
    }

    private void clearRetry(String retryKey, String operation) {
        try {
            redisTemplate.delete(retryKey);
        } catch (RuntimeException failure) {
            log.warn("ES 消息重试计数清理失败，将按 TTL 过期，operation={}", operation);
        }
    }

    private boolean retainFailure(String operation, String content, Message message, Channel channel, Exception failure)
            throws IOException {
        try {
            failureStore.retain(operation, message, failure);
        } catch (Exception storageFailure) {
            if (storageFailure instanceof InterruptedException) Thread.currentThread().interrupt();
            log.error("ES 消息未能存入失败队列，operation={}，消息重新入队", operation);
            channel.basicNack(message.getMessageProperties().getDeliveryTag(), false, true);
            return false;
        }
        JSONObject record = new JSONObject();
        record.put("operation", operation);
        record.put("messageId", message.getMessageProperties().getMessageId());
        record.put("recordedAt", Instant.now().toString());
        record.put("failureType", failure.getClass().getSimpleName());
        record.put("payload", content == null ? null : content.substring(0, Math.min(content.length(), 4096)));
        record.put("truncated", content != null && content.length() > 4096);
        try {
            Long saved = redisTemplate.execute(FAILURE_SCRIPT, List.of(FAILURE_KEY), record.toJSONString());
            if (!Long.valueOf(1).equals(saved)) {
                throw new IllegalStateException("ES failure record unavailable");
            }
        } catch (RuntimeException storageFailure) {
            log.warn("ES 消息已存入失败队列，Redis 摘要不可用，operation={}", operation);
        }
        log.error("ES 消息处理失败，完整消息已保存，operation={}，failureType={}，failureQueue={}",
                operation, failure.getClass().getSimpleName(), MqConst.QUEUE_SEARCH_FAILURE);
        channel.basicAck(message.getMessageProperties().getDeliveryTag(), false);
        return true;
    }
}
