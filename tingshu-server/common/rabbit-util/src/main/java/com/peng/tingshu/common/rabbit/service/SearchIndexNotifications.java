package com.peng.tingshu.common.rabbit.service;

import com.alibaba.fastjson.JSON;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.trace.TraceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@ConditionalOnProperty(prefix = "search.index-notifications", name = "enabled", havingValue = "true")
public class SearchIndexNotifications {
    private static final String FAILURE_KEY = "search:publish:failures";
    private static final DefaultRedisScript<Long> SAVE_FAILURE = new DefaultRedisScript<>(
            "redis.call('LPUSH',KEYS[1],ARGV[1]); redis.call('LTRIM',KEYS[1],0,199); "
                    + "redis.call('EXPIRE',KEYS[1],604800); return 1", Long.class);

    private final RabbitService rabbit;
    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final RabbitTemplate publisher;
    private final boolean outboxEnabled;

    public SearchIndexNotifications(RabbitService rabbit, StringRedisTemplate redis, JdbcTemplate jdbc,
                                    PlatformTransactionManager transactionManager, ConnectionFactory connections,
                                    @Value("${search.index-outbox.enabled:false}") boolean outboxEnabled) {
        this.rabbit = rabbit;
        this.redis = redis;
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.publisher = new RabbitTemplate(connections);
        this.publisher.setMandatory(true);
        this.publisher.setReturnsCallback(returned -> { });
        this.outboxEnabled = outboxEnabled;
    }

    public void albumChanged(Long albumId) {
        if (albumId == null || albumId <= 0) throw new IllegalArgumentException("Invalid album id");
        afterCommit(MqConst.EXCHANGE_ALBUM, MqConst.ROUTING_ALBUM_UPPER, albumId);
    }

    public void creatorChanged(Long userId) {
        if (userId == null || userId <= 0) throw new IllegalArgumentException("Invalid creator id");
        afterCommit(MqConst.EXCHANGE_USER, MqConst.ROUTING_CREATOR_SEARCH_UPDATE, userId);
    }

    public void creatorEligibilityChanged(Long userId) {
        if (userId == null || userId <= 0) throw new IllegalArgumentException("Invalid creator id");
        afterCommit(MqConst.EXCHANGE_USER, MqConst.ROUTING_CREATOR_SEARCH_ELIGIBILITY, userId);
    }

    private void afterCommit(String exchange, String routingKey, Long entityId) {
        if (outboxEnabled) {
            if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new IllegalStateException("Search index outbox requires the content transaction");
            }
            jdbc.update("INSERT INTO search_index_outbox(exchange_name,routing_key,entity_id,trace_id) VALUES (?,?,?,?)",
                    exchange, routingKey, entityId, TraceContext.ensureId());
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish(exchange, routingKey, entityId);
                }
            });
        } else {
            publish(exchange, routingKey, entityId);
        }
    }

    private void publish(String exchange, String routingKey, Long entityId) {
        try {
            if (!rabbit.sendMessage(exchange, routingKey, entityId.toString())) {
                throw new IllegalStateException("Search notification not accepted");
            }
        } catch (RuntimeException failure) {
            log.error("搜索通知发送失败，业务已提交，routingKey={}，entityId={}，failureType={}",
                    routingKey, entityId, failure.getClass().getSimpleName());
            String record = JSON.toJSONString(Map.of("entityId", entityId,
                    "exchange", exchange, "routingKey", routingKey,
                    "recordedAt", Instant.now().toString(), "failureType", failure.getClass().getSimpleName()));
            try {
                if (!Long.valueOf(1).equals(redis.execute(SAVE_FAILURE, List.of(FAILURE_KEY), record))) {
                    throw new IllegalStateException("Search recovery record not saved");
                }
            } catch (RuntimeException storageFailure) {
                log.error("搜索通知恢复记录保存失败，需按日志定向重发，routingKey={}，entityId={}", routingKey, entityId);
            }
        }
    }

    public int replayDead(long id) {
        if (id <= 0) throw new IllegalArgumentException("Invalid outbox id");
        if (!outboxEnabled) throw new IllegalStateException("Search index outbox is disabled");
        return jdbc.update("UPDATE search_index_outbox SET state='pending',attempts=0,"
                + "retry_at=CURRENT_TIMESTAMP(6),last_error=NULL,lease_token=NULL,lease_until=NULL "
                + "WHERE id=? AND state='dead'", id);
    }

    @Scheduled(fixedDelayString = "${search.index-outbox.poll-ms:3000}")
    public void publishPending() {
        if (!outboxEnabled) return;
        for (int index = 0; index < 20; index++) {
            Map<String, Object> row = transactions.execute(status -> {
                jdbc.update("UPDATE search_index_outbox SET state=IF(attempts>=5,'dead','pending') "
                        + "WHERE state='sending' AND lease_until<CURRENT_TIMESTAMP(6)");
                List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM search_index_outbox "
                        + "WHERE state='pending' AND retry_at<=CURRENT_TIMESTAMP(6) AND attempts<5 "
                        + "ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED");
                if (rows.isEmpty()) return null;
                Map<String, Object> selected = rows.getFirst();
                String token = UUID.randomUUID().toString();
                jdbc.update("UPDATE search_index_outbox SET state='sending',attempts=attempts+1,lease_token=?,"
                        + "lease_until=TIMESTAMPADD(SECOND,60,CURRENT_TIMESTAMP(6)) WHERE id=?",
                        token, selected.get("id"));
                selected.put("lease_token", token);
                return selected;
            });
            if (row == null) return;
            try {
                String exchange = String.valueOf(row.get("exchange_name"));
                String routingKey = String.valueOf(row.get("routing_key"));
                String entityId = String.valueOf(row.get("entity_id"));
                CorrelationData correlation = new CorrelationData("search-index-" + row.get("id"));
                publisher.convertAndSend(exchange, routingKey, entityId, message -> {
                    message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                    message.getMessageProperties().setHeader(TraceContext.HEADER, row.get("trace_id"));
                    return message;
                }, correlation);
                if (!correlation.getFuture().get(10, TimeUnit.SECONDS).isAck() || correlation.getReturned() != null) {
                    throw new IllegalStateException("Search index event not confirmed or not routed");
                }
                jdbc.update("UPDATE search_index_outbox SET state='sent',last_error=NULL WHERE id=? AND lease_token=?",
                        row.get("id"), row.get("lease_token"));
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                jdbc.update("UPDATE search_index_outbox SET state=IF(attempts>=5,'dead','pending'),"
                                + "retry_at=TIMESTAMPADD(SECOND,30,CURRENT_TIMESTAMP(6)),last_error=? "
                                + "WHERE id=? AND lease_token=?",
                        failure.getClass().getSimpleName(), row.get("id"), row.get("lease_token"));
                log.warn("搜索索引 Outbox 等待重试，eventId={}", row.get("id"));
            }
        }
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(prefix = "search.index-outbox", name = "enabled", havingValue = "true")
    public static class SchedulingConfiguration {
        @Bean
        public SearchIndexOutboxSchedulingMarker searchIndexOutboxSchedulingMarker() {
            return new SearchIndexOutboxSchedulingMarker();
        }
    }

    private static final class SearchIndexOutboxSchedulingMarker { }
}
