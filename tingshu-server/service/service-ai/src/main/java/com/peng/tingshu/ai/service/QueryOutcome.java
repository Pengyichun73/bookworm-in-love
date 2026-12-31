package com.peng.tingshu.ai.service;

enum QueryOutcome {
    ANSWERED("ok"),
    MATCH("ok"),
    EMPTY("empty"),
    SOURCE_INVALID("unavailable"),
    SOURCE_UNAVAILABLE("unavailable"),
    DEPENDENCY_UNAVAILABLE("unavailable"),
    CONFIGURATION_MISSING("unavailable"),
    CLARIFICATION_REQUIRED("clarification"),
    REFUSED("refused"),
    GENERATION_FAILED("generation_failed"),
    NOT_APPLICABLE("empty");

    private final String queryStatus;

    QueryOutcome(String queryStatus) { this.queryStatus = queryStatus; }

    String queryStatus() { return queryStatus; }

    boolean unavailable() { return "unavailable".equals(queryStatus); }

    static void checkCancellation() {
        AiExecution execution = AiExecution.current();
        if (execution != null) execution.check();
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("AI request cancelled");
    }
}
