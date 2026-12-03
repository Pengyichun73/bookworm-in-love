package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSON;
import com.peng.tingshu.common.rabbit.constant.KnowledgeEvents;
import com.peng.tingshu.common.trace.TraceContext;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.Argument;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "ai.ingestion", name = {"enabled", "events-enabled"}, havingValue = "true")
public class KnowledgeEventConsumer {
    private final KnowledgeBaseService knowledge;

    public KnowledgeEventConsumer(KnowledgeBaseService knowledge) {
        this.knowledge = knowledge;
    }

    @org.springframework.context.annotation.Bean
    public org.springframework.amqp.core.Declarables knowledgeConsumerQueues() {
        return KnowledgeEvents.topology();
    }

    @RabbitListener(ackMode = "MANUAL", bindings = @QueueBinding(
            value = @Queue(value = KnowledgeEvents.QUEUE, durable = "true", arguments = {
                    @Argument(name = "x-dead-letter-exchange", value = KnowledgeEvents.DEAD_EXCHANGE),
                    @Argument(name = "x-dead-letter-routing-key", value = KnowledgeEvents.ROUTING_KEY)}),
            exchange = @Exchange(value = KnowledgeEvents.EXCHANGE, type = "direct"), key = KnowledgeEvents.ROUTING_KEY))
    public void changed(String body, Message message, Channel channel) throws IOException {
        Object incoming = message.getMessageProperties().getHeaders().get(TraceContext.HEADER);
        try (var ignored = TraceContext.open(Map.of("traceId", TraceContext.normalize(incoming == null ? null : incoming.toString())))) {
            try {
                var event = JSON.parseObject(body);
                Long albumId = event.getLong("albumId");
                if (albumId == null || albumId <= 0) throw new IllegalArgumentException("Invalid knowledge event");
                knowledge.stageAlbum(albumId);
                channel.basicAck(message.getMessageProperties().getDeliveryTag(), false);
            } catch (Exception failure) {
                log.warn("知识变更消息进入失败队列，原因={}", failure.getClass().getSimpleName());
                channel.basicReject(message.getMessageProperties().getDeliveryTag(), false);
            }
        }
    }
}
