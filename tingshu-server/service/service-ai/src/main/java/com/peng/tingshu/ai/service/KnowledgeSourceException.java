package com.peng.tingshu.ai.service;

final class KnowledgeSourceException extends IllegalStateException {
    private final QueryOutcome outcome;

    KnowledgeSourceException(QueryOutcome outcome) {
        super(outcome.name());
        this.outcome = outcome;
    }

    QueryOutcome outcome() { return outcome; }
}
