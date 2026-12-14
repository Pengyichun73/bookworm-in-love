package com.peng.tingshu.ai.client;

public final class ChatGenerationException extends IllegalStateException {
    public enum Reason { TIMEOUT, TRANSPORT, PROVIDER_REJECTED, OUTPUT_TRUNCATED, INVALID_STREAM }

    private final Reason reason;

    public ChatGenerationException(Reason reason, Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
    }

    public Reason reason() { return reason; }
}
