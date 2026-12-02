package com.peng.tingshu.common.rabbit.trace;

import com.peng.tingshu.common.trace.TraceContext;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;

public class RabbitTraceMessagePostProcessor implements MessagePostProcessor {
    private final String traceId;
    private final String messageId;

    public RabbitTraceMessagePostProcessor(String traceId, String messageId) {
        this.traceId = TraceContext.normalize(traceId);
        this.messageId = messageId;
    }

    @Override
    public Message postProcessMessage(Message message) {
        message.getMessageProperties().setHeader(TraceContext.HEADER, traceId);
        message.getMessageProperties().setMessageId(messageId);
        return message;
    }
}
