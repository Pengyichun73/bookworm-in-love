package com.peng.tingshu.common.rabbit.trace;

import com.peng.tingshu.common.trace.TraceContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Import;

import java.util.HashMap;

@AutoConfiguration
@Import(RabbitTraceAutoConfiguration.ListenerTraceAdvice.class)
public class RabbitTraceAutoConfiguration {
    @Aspect
    public static class ListenerTraceAdvice {
        @Around("@annotation(org.springframework.amqp.rabbit.annotation.RabbitListener)")
        public Object consume(ProceedingJoinPoint invocation) throws Throwable {
            Message message = null;
            for (Object argument : invocation.getArgs()) if (argument instanceof Message candidate) message = candidate;
            var context = new HashMap<String, String>();
            Object incoming = message == null ? null : message.getMessageProperties().getHeaders().get(TraceContext.HEADER);
            context.put("traceId", TraceContext.normalize(incoming instanceof String text ? text : null));
            if (message != null) {
                if (message.getMessageProperties().getMessageId() != null)
                    context.put("messageId", message.getMessageProperties().getMessageId());
                if (message.getMessageProperties().getConsumerQueue() != null)
                    context.put("queue", message.getMessageProperties().getConsumerQueue());
            }
            long start = System.nanoTime();
            try (TraceContext.Scope ignored = TraceContext.open(context)) {
                MDC.put("event", "mq_consume");
                try {
                    Object output = invocation.proceed();
                    MDC.put("durationMs", Long.toString((System.nanoTime() - start) / 1_000_000));
                    LoggerFactory.getLogger("bookworm.mq").info("消费方法返回；ACK/NACK 仍由原监听器控制");
                    return output;
                } catch (Throwable failure) {
                    LoggerFactory.getLogger("bookworm.mq").error("消费方法抛出异常", failure);
                    throw failure;
                }
            }
        }
    }
}
