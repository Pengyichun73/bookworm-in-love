package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.ai.vo.MediaCardVo;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

final class AnswerCoverLookup implements AutoCloseable {
    private final AiMediaCoverService covers;
    private final AiExecution execution;
    private final Runnable cancel = this::stop;
    private final CountDownLatch ready = new CountDownLatch(1);
    private FutureTask<Void> task;
    private volatile List<MediaCardVo> cards = List.of();
    private List<MediaCardVo> prepared = List.of();
    private Map<AnswerMediaCards.Ref,String> pending;
    private long deadline;
    private boolean settled;

    AnswerCoverLookup(AiMediaCoverService covers, AiExecution execution) {
        this.covers = covers;
        this.execution = execution;
    }

    synchronized void prefetch(ChatResponse evidence) {
        if (covers == null || task != null || settled) return;
        prepared = AnswerMediaCards.extract(evidence);
        if (prepared.isEmpty()) return;
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1500);
        task = covers.submit(prepared.stream().map(AnswerMediaCards.Ref::from).toList(), false, deadline, this::received);
        execution.onCancel(cancel);
    }

    synchronized void start(ChatResponse evidence) {
        if (covers == null || !cards.isEmpty() || settled) return;
        prefetch(evidence);
        if (prepared.isEmpty() || !prepared.equals(AnswerMediaCards.extract(evidence))) return;
        cards = prepared;
        execution.emitCards(cards);
        if (pending != null) publish(pending);
    }

    private synchronized void received(Map<AnswerMediaCards.Ref,String> urls) {
        if (settled) return;
        if (cards.isEmpty()) pending = urls;
        else publish(urls);
    }

    private synchronized void publish(Map<AnswerMediaCards.Ref,String> urls) {
        if (settled) return;
        settled = true;
        cards = AnswerMediaCards.merge(cards, urls);
        try { execution.emitMediaPatch(AnswerMediaCards.patches(cards)); }
        finally { ready.countDown(); }
    }

    void finish(ChatResponse answer) {
        start(answer);
        if (cards.isEmpty()) return;
        if (execution.streaming() && !execution.emitted() && answer.getAnswer() != null) execution.emit(answer.getAnswer());
        try {
            if (!ready.await(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                publish(Map.of());
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException("Cover lookup interrupted");
        }
        execution.check();
        answer.setMediaCards(cards);
    }

    private synchronized void stop() {
        settled = true;
        if (task != null) covers.stop(task);
        ready.countDown();
    }

    @Override
    public void close() {
        execution.removeCancellation(cancel);
        stop();
    }
}
