package com.peng.tingshu.common.rabbit.constant;

public final class KnowledgeEvents {
    public static final String EXCHANGE = "bookworm.knowledge";
    public static final String ROUTING_KEY = "album.changed";
    public static final String QUEUE = "bookworm.knowledge.album";
    public static final String DEAD_EXCHANGE = "bookworm.knowledge.dead";
    public static final String DEAD_QUEUE = "bookworm.knowledge.album.dead";

    public static org.springframework.amqp.core.Declarables topology() {
        return new org.springframework.amqp.core.Declarables(
                new org.springframework.amqp.core.DirectExchange(EXCHANGE), new org.springframework.amqp.core.DirectExchange(DEAD_EXCHANGE),
                org.springframework.amqp.core.QueueBuilder.durable(QUEUE).deadLetterExchange(DEAD_EXCHANGE).deadLetterRoutingKey(ROUTING_KEY).build(),
                new org.springframework.amqp.core.Queue(DEAD_QUEUE),
                new org.springframework.amqp.core.Binding(QUEUE, org.springframework.amqp.core.Binding.DestinationType.QUEUE, EXCHANGE, ROUTING_KEY, null),
                new org.springframework.amqp.core.Binding(DEAD_QUEUE, org.springframework.amqp.core.Binding.DestinationType.QUEUE, DEAD_EXCHANGE, ROUTING_KEY, null));
    }

    private KnowledgeEvents() {
    }
}
