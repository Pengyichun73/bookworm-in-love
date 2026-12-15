package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

@Slf4j
final class QueryFlow implements AutoCloseable {
    enum State { RESOLVING, SELECTED, DEPENDENCIES, EXECUTING, CHECKING_RESULT,
        ANSWERED, EMPTY, CLARIFIED, UNAVAILABLE, UNCLASSIFIED, CANCELLED, FAILED }
    private static final Set<State> TERMINAL = EnumSet.of(State.ANSWERED, State.EMPTY, State.CLARIFIED,
            State.UNAVAILABLE, State.UNCLASSIFIED, State.CANCELLED, State.FAILED);
    private static final Map<State, Set<State>> NEXT = Map.of(
            State.RESOLVING, EnumSet.of(State.SELECTED, State.DEPENDENCIES, State.CHECKING_RESULT),
            State.SELECTED, EnumSet.of(State.DEPENDENCIES, State.CHECKING_RESULT),
            State.DEPENDENCIES, EnumSet.of(State.EXECUTING),
            State.EXECUTING, EnumSet.of(State.CHECKING_RESULT),
            State.CHECKING_RESULT, TERMINAL);
    private State state = State.RESOLVING;
    private boolean cancelled;

    QueryFlow() { log.info("AI 查询状态 state={}", state); }

    void select(IntentRouter.Decision decision) {
        move(State.SELECTED);
        log.info("AI 查询规则 intent={} rule={} clarification={}", decision.intent(), decision.reason(), decision.clarification());
    }

    void execute() {
        move(State.DEPENDENCIES);
        move(State.EXECUTING);
    }

    ChatResponse finish(ChatResponse response) {
        if (response == null) throw new IllegalStateException("Missing query response");
        move(State.CHECKING_RESULT);
        State terminal = response.getQueryStatus() == null ? State.UNCLASSIFIED : switch (response.getQueryStatus()) {
            case "ok" -> State.ANSWERED;
            case "empty" -> State.EMPTY;
            case "clarification" -> State.CLARIFIED;
            case "unavailable" -> State.UNAVAILABLE;
            default -> State.UNCLASSIFIED;
        };
        move(terminal);
        return response;
    }

    void cancel() { cancelled = true; }

    private void move(State next) {
        if (!NEXT.getOrDefault(state, Set.of()).contains(next)) throw new IllegalStateException("Invalid public query state transition");
        log.info("AI 查询状态 from={} to={}", state, next);
        state = next;
    }

    @Override
    public void close() {
        if (TERMINAL.contains(state)) return;
        State terminal = cancelled || Thread.currentThread().isInterrupted() || AiExecution.current() != null && AiExecution.current().isCancelled()
                ? State.CANCELLED : State.FAILED;
        log.info("AI 查询状态 from={} to={}", state, terminal);
        state = terminal;
    }
}
