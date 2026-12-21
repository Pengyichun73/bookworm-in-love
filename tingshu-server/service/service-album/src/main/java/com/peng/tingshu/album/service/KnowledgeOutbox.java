package com.peng.tingshu.album.service;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.common.rabbit.constant.KnowledgeEvents;
import com.peng.tingshu.common.trace.TraceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class KnowledgeOutbox {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final RabbitTemplate publisher;
    private final boolean enabled;

    public KnowledgeOutbox(JdbcTemplate jdbc, PlatformTransactionManager manager, ConnectionFactory connections,
                           @Value("${ai.content-events.enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(manager);
        this.publisher = new RabbitTemplate(connections);
        this.publisher.setMandatory(true);
        this.publisher.setReturnsCallback(returned -> { });
        this.enabled = enabled;
    }

    public void enqueue(Long albumId) {
        if (!enabled) return;
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Knowledge outbox requires the content transaction");
        }
        jdbc.update("INSERT INTO ai_content_outbox(album_id,trace_id) VALUES (?,?)", albumId, TraceContext.ensureId());
    }

    public Map<String, Object> status() {
        return Map.of("counts", jdbc.queryForList("SELECT state,COUNT(*) AS events,MAX(TIMESTAMPDIFF(SECOND,create_time,CURRENT_TIMESTAMP)) AS oldestAgeSeconds FROM ai_content_outbox GROUP BY state"),
                "failures", jdbc.queryForList("SELECT id,album_id,attempts,last_error,trace_id FROM ai_content_outbox WHERE state='dead' ORDER BY id DESC LIMIT 50"));
    }

    public void retry(long id) {
        jdbc.update("UPDATE ai_content_outbox SET state='pending',attempts=0,retry_at=CURRENT_TIMESTAMP(6),last_error=NULL WHERE id=? AND state='dead'", id);
    }

    @Scheduled(fixedDelayString = "${ai.content-events.poll-ms:5000}")
    public void publishPending() {
        if (!enabled) return;
        for (int index = 0; index < 20; index++) {
            Map<String, Object> row = transactions.execute(status -> {
                jdbc.update("UPDATE ai_content_outbox SET state=IF(attempts>=3,'dead','pending') WHERE state='sending' AND lease_until<CURRENT_TIMESTAMP(6)");
                List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM ai_content_outbox WHERE state='pending' AND retry_at<=CURRENT_TIMESTAMP(6) AND attempts<3 ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED");
                if (rows.isEmpty()) return null;
                Map<String, Object> selected = rows.get(0);
                String token = UUID.randomUUID().toString();
                jdbc.update("UPDATE ai_content_outbox SET state='sending',attempts=attempts+1,lease_token=?,lease_until=TIMESTAMPADD(SECOND,60,CURRENT_TIMESTAMP(6)) WHERE id=?", token, selected.get("id"));
                selected.put("lease_token", token);
                return selected;
            });
            if (row == null) return;
            try {
                JSONObject event = new JSONObject();
                event.put("eventId", row.get("id"));
                event.put("albumId", row.get("album_id"));
                CorrelationData correlation = new CorrelationData("knowledge-" + row.get("id"));
                publisher.convertAndSend(KnowledgeEvents.EXCHANGE, KnowledgeEvents.ROUTING_KEY, event.toJSONString(), message -> {
                    message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                    message.getMessageProperties().setHeader(TraceContext.HEADER, row.get("trace_id"));
                    return message;
                }, correlation);
                if (!correlation.getFuture().get(10, TimeUnit.SECONDS).isAck() || correlation.getReturned() != null) {
                    throw new IllegalStateException("Knowledge event not confirmed or not routed");
                }
                jdbc.update("UPDATE ai_content_outbox SET state='sent',last_error=NULL WHERE id=? AND lease_token=?", row.get("id"), row.get("lease_token"));
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                jdbc.update("UPDATE ai_content_outbox SET state=IF(attempts>=3,'dead','pending'),retry_at=TIMESTAMPADD(SECOND,30,CURRENT_TIMESTAMP(6)),last_error=? WHERE id=? AND lease_token=?",
                        failure.getClass().getSimpleName(), row.get("id"), row.get("lease_token"));
                log.warn("知识变更事件发布等待重试，eventId={}", row.get("id"));
            }
        }
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(prefix = "ai.content-events", name = "enabled", havingValue = "true")
    public static class Topology {
        @Bean
        public Declarables knowledgeEventQueues() {
            return KnowledgeEvents.topology();
        }
    }
}
