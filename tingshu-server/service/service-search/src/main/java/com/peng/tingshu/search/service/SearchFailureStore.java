package com.peng.tingshu.search.service;

import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.rabbitmq.client.GetResponse;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.io.IOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.support.DefaultMessagePropertiesConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Service;

@Service
public class SearchFailureStore {
    private final RabbitTemplate publisher;

    public SearchFailureStore(ConnectionFactory connections) {
        publisher = new RabbitTemplate(connections);
        publisher.setMandatory(true);
        publisher.setReturnsCallback(returned -> {});
    }

    public void retain(String operation, Message original, Exception failure) throws Exception {
        Message retained = failureMessage(operation, original, failure);
        publishFailure(retained);
    }

    public boolean replayOne() throws Exception {
        return publisher.execute(channel -> {
            GetResponse delivery = channel.basicGet(MqConst.QUEUE_SEARCH_FAILURE, false);
            if (delivery == null) return false;
            long deliveryTag = delivery.getEnvelope().getDeliveryTag();
            Message retained = new Message(delivery.getBody(),
                    new DefaultMessagePropertiesConverter().toMessageProperties(
                            delivery.getProps(), delivery.getEnvelope(), publisher.getEncoding()));
            try {
                String exchange = header(retained, "search-original-exchange");
                String routingKey = header(retained, "search-original-routing-key");
                if (exchange == null || routingKey == null) {
                    throw new IllegalStateException("Search failure message has no original route");
                }
                publishOriginal(exchange, routingKey, retained);
                channel.basicAck(deliveryTag, false);
                return true;
            } catch (Exception replayFailure) {
                try {
                    channel.basicNack(deliveryTag, false, true);
                } catch (IOException nackFailure) {
                    replayFailure.addSuppressed(nackFailure);
                }
                throw replayFailure;
            }
        });
    }

    private Message failureMessage(String operation, Message original, Exception failure) {
        return MessageBuilder.fromClonedMessage(original)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setHeader("search-failure-operation", operation)
                .setHeader("search-failure-type", failure.getClass().getSimpleName())
                .setHeader("search-failure-at", Instant.now().toString())
                .setHeader("search-original-exchange", original.getMessageProperties().getReceivedExchange())
                .setHeader("search-original-routing-key", original.getMessageProperties().getReceivedRoutingKey())
                .build();
    }

    private void publishFailure(Message retained) throws Exception {
        CorrelationData confirmation = new CorrelationData("search-failure-" + UUID.randomUUID());
        publisher.send("", MqConst.QUEUE_SEARCH_FAILURE, retained, confirmation);
        if (!confirmation.getFuture().get(10, TimeUnit.SECONDS).isAck() || confirmation.getReturned() != null) {
            throw new IllegalStateException("Search failure message not retained");
        }
    }

    private void publishOriginal(String exchange, String routingKey, Message retained) throws Exception {
        CorrelationData confirmation = new CorrelationData("search-replay-" + UUID.randomUUID());
        publisher.send(exchange, routingKey, MessageBuilder.fromClonedMessage(retained).build(), confirmation);
        if (!confirmation.getFuture().get(10, TimeUnit.SECONDS).isAck() || confirmation.getReturned() != null) {
            throw new IllegalStateException("Search failure message replay not confirmed");
        }
    }

    private String header(Message message, String key) {
        Object value = message.getMessageProperties().getHeaders().get(key);
        return value == null ? null : String.valueOf(value);
    }

    @Configuration(proxyBeanMethods = false)
    public static class QueueConfiguration {
        @Bean
        public Queue searchFailureQueue() {
            return new Queue(MqConst.QUEUE_SEARCH_FAILURE, true, false, false);
        }
    }
}
