package com.peng.tingshu.common.rabbit.config;

import com.alibaba.fastjson.JSON;
import com.peng.tingshu.common.rabbit.entity.GuiguCorrelationData;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;


@Slf4j
@Component
public class RabbitInitConfigApplicationListener implements ApplicationListener<ApplicationReadyEvent> {

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RedisTemplate redisTemplate;

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        this.setupCallbacks();
    }

    private void setupCallbacks() {

        /**
         * 只确认消息是否正确到达 Exchange 中,成功与否都会回调
         *
         * @param correlation 相关数据  非消息本身业务数据
         * @param ack             应答结果
         * @param reason           如果发送消息到交换器失败，错误原因
         */
        this.rabbitTemplate.setConfirmCallback((correlationData, ack, reason) -> {
            try (com.peng.tingshu.common.trace.TraceContext.Scope ignored =
                         com.peng.tingshu.common.trace.TraceContext.open(correlationContext(correlationData))) {
                if (ack) {
                    log.info("消息发送到Exchange成功 messageId={}", correlationData == null ? "" : correlationData.getId());
                } else {
                    log.error("消息发送到Exchange失败：{}", reason);
                    this.retrySendMsg(correlationData);
                }
            }
        });

        /**
         * 消息没有正确到达队列时触发回调，如果正确到达队列不执行
         */
        this.rabbitTemplate.setReturnsCallback(returned -> {
            Object incoming = returned.getMessage().getMessageProperties().getHeaders()
                    .get(com.peng.tingshu.common.trace.TraceContext.HEADER);
            try (com.peng.tingshu.common.trace.TraceContext.Scope ignored = com.peng.tingshu.common.trace.TraceContext.open(
                    java.util.Map.of("traceId", com.peng.tingshu.common.trace.TraceContext.normalize(incoming instanceof String text ? text : null)))) {
                log.error("Returned replyCode={}, exchange={}, routingKey={}", returned.getReplyCode(),
                        returned.getExchange(), returned.getRoutingKey());
                String redisKey = returned.getMessage().getMessageProperties().getHeader("spring_returned_message_correlation");
                if (redisKey == null) return;
                String correlationDataStr = (String) redisTemplate.opsForValue().get(redisKey);
                GuiguCorrelationData guiguCorrelationData = JSON.parseObject(correlationDataStr, GuiguCorrelationData.class);
                if (guiguCorrelationData == null || guiguCorrelationData.isDelay()) return;
                this.retrySendMsg(guiguCorrelationData);
            }
        });
    }

    private java.util.Map<String, String> correlationContext(CorrelationData data) {
        var context = new java.util.HashMap<String, String>();
        if (data instanceof GuiguCorrelationData tracked) {
            context.put("traceId", com.peng.tingshu.common.trace.TraceContext.normalize(tracked.getTraceId()));
            if (tracked.getId() != null) context.put("messageId", tracked.getId());
        }
        context.put("event", "mq_publish_confirm");
        return context;
    }

//    /**
//     * 消息重新发送
//     *
//     * @param correlationData
//     */
//    private void retrySendMsg(CorrelationData correlationData) {
//        //获取相关数据
//        GuiguCorrelationData gmallCorrelationData = (GuiguCorrelationData) correlationData;
//
//        //获取redis中存放重试次数
//        //先重发，在写会到redis中次数
//        int retryCount = gmallCorrelationData.getRetryCount();
//        if (retryCount >= 3) {
//            //超过最大重试次数
//            log.error("生产者超过最大重试次数，将失败的消息存入数据库用人工处理；给管理员发送邮件；给管理员发送短信；");
//            return;
//        }
//        //重发消息
//        rabbitTemplate.convertAndSend(gmallCorrelationData.getExchange(), gmallCorrelationData.getRoutingKey(), gmallCorrelationData.getMessage(), gmallCorrelationData);
//        //重发次数+1
//        retryCount += 1;
//        gmallCorrelationData.setRetryCount(retryCount);
//        redisTemplate.opsForValue().set(gmallCorrelationData.getId(), JSON.toJSONString(gmallCorrelationData), 10, TimeUnit.MINUTES);
//        log.info("进行消息重发！");
//    }

    /**
     * 消息重新发送
     *
     * @param correlationData
     */
    private void retrySendMsg(CorrelationData correlationData) {
        if (!(correlationData instanceof GuiguCorrelationData tracked)) return;
        tracked.setTraceId(com.peng.tingshu.common.trace.TraceContext.normalize(tracked.getTraceId()));
        try (com.peng.tingshu.common.trace.TraceContext.Scope ignored = com.peng.tingshu.common.trace.TraceContext.open(
                java.util.Map.of("traceId", com.peng.tingshu.common.trace.TraceContext.normalize(tracked.getTraceId()),
                        "messageId", tracked.getId()))) {
            retryTrackedMessage(tracked);
        }
    }

    private void retryTrackedMessage(CorrelationData correlationData) {
        //获取相关数据
        GuiguCorrelationData gmallCorrelationData = (GuiguCorrelationData) correlationData;

        //获取redis中存放重试次数
        //先重发，在写会到redis中次数
        int retryCount = gmallCorrelationData.getRetryCount();
        if (retryCount >= 3) {
            //超过最大重试次数
            log.error("生产者超过最大重试次数，将失败的消息存入数据库用人工处理；给管理员发送邮件；给管理员发送短信；");
            return;
        }
        //重发次数+1
        retryCount += 1;
        gmallCorrelationData.setRetryCount(retryCount);
        redisTemplate.opsForValue().set(gmallCorrelationData.getId(), JSON.toJSONString(gmallCorrelationData), 10, TimeUnit.MINUTES);
        log.info("进行消息重发！");
        //重发消息
        //todo 方式二：如果是延迟消息，依然需要设置消息延迟时间
        if (gmallCorrelationData.isDelay()) {
            //延迟消息
            rabbitTemplate.convertAndSend(gmallCorrelationData.getExchange(), gmallCorrelationData.getRoutingKey(), gmallCorrelationData.getMessage(), message -> {
                message.getMessageProperties().setDelay(gmallCorrelationData.getDelayTime() * 1000);
                return new com.peng.tingshu.common.rabbit.trace.RabbitTraceMessagePostProcessor(
                        gmallCorrelationData.getTraceId(), gmallCorrelationData.getId()).postProcessMessage(message);
            }, gmallCorrelationData);
        } else {
            //普通消息
            rabbitTemplate.convertAndSend(gmallCorrelationData.getExchange(), gmallCorrelationData.getRoutingKey(),
                    gmallCorrelationData.getMessage(), new com.peng.tingshu.common.rabbit.trace.RabbitTraceMessagePostProcessor(
                            gmallCorrelationData.getTraceId(), gmallCorrelationData.getId()), gmallCorrelationData);
        }
    }

}

