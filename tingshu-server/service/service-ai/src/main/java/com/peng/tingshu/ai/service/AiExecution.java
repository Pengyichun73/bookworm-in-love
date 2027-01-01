package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.MediaCardVo;
import com.peng.tingshu.ai.vo.MediaPatchVo;
import java.util.List;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class AiExecution {
    private static final ThreadLocal<AiExecution> CURRENT = new ThreadLocal<>();
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final AtomicBoolean userCancelled = new AtomicBoolean();
    private final AtomicBoolean timedOut = new AtomicBoolean();
    private final AtomicBoolean emitted = new AtomicBoolean();
    private final CopyOnWriteArrayList<Runnable> cancellations = new CopyOnWriteArrayList<>();
    private final Consumer<String> delta;
    private final String token;
    private Consumer<String> status = value -> {};
    private Consumer<String> accepted = id -> {};
    private java.util.function.BiConsumer<Long, Long> transcript = (track, revision) -> {};
    private Long currentRevisionId;
    private Consumer<List<MediaCardVo>> cardsListener = items -> {};
    private Consumer<List<MediaPatchVo>> patchListener = patches -> {};
    private Consumer<com.peng.tingshu.ai.vo.ChatResponse> mediaEvidence;
    private AiRequestContext requestContext;
    private final List<String> routes = new java.util.ArrayList<>();
    private final List<RetrievalAudit> retrievals = new java.util.ArrayList<>();

    record RetrievalAudit(String mode, boolean hydeUsed, QueryOutcome outcome,
                          java.util.Map<String, QueryOutcome> stages, List<RetrievalService.CandidateTrace> selected) {}

    synchronized void recordRoute(String route) { routes.add(route); }
    synchronized List<String> routes() { return List.copyOf(routes); }
    synchronized void recordRetrieval(RetrievalService.RetrievalResult result) {
        retrievals.add(new RetrievalAudit(result.getMode(), result.isHydeUsed(), result.getOutcome(),
                result.getStages(), result.getCandidates()));
    }
    synchronized List<RetrievalAudit> retrievals() { return List.copyOf(retrievals); }
    void onMediaEvidence(Consumer<com.peng.tingshu.ai.vo.ChatResponse> listener) { mediaEvidence = listener; }
    void mediaEvidence(com.peng.tingshu.ai.vo.ChatResponse response) {
        check();
        if (mediaEvidence != null) mediaEvidence.accept(response);
    }

    public void onCards(Consumer<List<MediaCardVo>> listener) { cardsListener = listener; }
    public void onMediaPatch(Consumer<List<MediaPatchVo>> listener) { patchListener = listener; }
    public synchronized void emitCards(List<MediaCardVo> items) {
        check();
        if (streaming() && !completed && !items.isEmpty()) cardsListener.accept(List.copyOf(items));
    }
    public synchronized void emitMediaPatch(List<MediaPatchVo> patches) {
        check();
        if (streaming() && !completed && !patches.isEmpty()) patchListener.accept(List.copyOf(patches));
    }
    private int providerCalls;
    private final int maxProviderCalls;
    private boolean completed;
    private boolean questionAccepted;

    public AiExecution(Consumer<String> delta, String token) {
        this(delta, token, 6);
    }

    public AiExecution(Consumer<String> delta, String token, int maxProviderCalls) {
        this.delta = delta;
        this.token = token;
        this.maxProviderCalls = maxProviderCalls;
    }

    public static AiExecution current() { return CURRENT.get(); }
    public static void install(AiExecution execution) { CURRENT.set(execution); }
    public static void clear() { CURRENT.remove(); }
    public String token() { return token; }
    public boolean isCancelled() { return cancelled.get(); }
    public boolean isUserCancelled() { return userCancelled.get(); }
    public boolean isTimedOut() { return timedOut.get(); }
    public synchronized void setRequestContext(AiRequestContext context) { requestContext = context; }
    public synchronized AiRequestContext requestContext() { return requestContext; }
    public void expire() { timedOut.set(true); cancel(); }
    public synchronized boolean isCompleted() { return completed; }
    public void onAccepted(Consumer<String> listener) { accepted = listener; }
    void onTranscript(java.util.function.BiConsumer<Long, Long> listener) { transcript = listener; }
    void transcript(long trackId, long revision) {
        check();
        transcript.accept(trackId, revision);
        currentRevisionId = revision;
    }
    Long currentRevisionId() { return currentRevisionId; }
    public void acceptQuestion(String questionId) {
        synchronized (this) { questionAccepted = true; }
        check();
        accepted.accept(questionId);
    }
    public synchronized boolean hasQuestion() { return questionAccepted; }
    public synchronized void complete(Runnable save) { check(); save.run(); completed = true; }
    public void markUserCancelled() { cancel(true); }
    public void onStatus(Consumer<String> listener) { status = listener; }
    public void status(String value) { check(); status.accept(value); }
    public void check() { if (cancelled.get() || Thread.currentThread().isInterrupted()) throw new CancellationException("AI request cancelled"); }
    public void emit(String text) { check(); if (delta != null && !text.isEmpty()) { delta.accept(text); emitted.set(true); } }
    public boolean emitted() { return emitted.get(); }
    public boolean streaming() { return delta != null; }
    public boolean providersAllowed() { check(); return maxProviderCalls > 0; }
    public synchronized int remainingProviderCalls() { check(); return Math.max(0, maxProviderCalls - providerCalls); }
    public synchronized void providerCall() {
        check();
        if (providerCalls >= maxProviderCalls) throw new IllegalStateException("Per-request model budget exceeded");
        providerCalls++;
    }
    public void onCancel(Runnable action) { cancellations.add(action); if (cancelled.get()) action.run(); }
    public void removeCancellation(Runnable action) { cancellations.remove(action); }
    public void cancel() { cancel(false); }
    private void cancel(boolean byUser) {
        synchronized (this) {
            if (completed) return;
            if (byUser) userCancelled.set(true);
            if (!cancelled.compareAndSet(false, true)) return;
        }
        cancellations.forEach(action -> { try { action.run(); } catch (RuntimeException ignored) { } });
    }
}
