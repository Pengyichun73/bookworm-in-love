package com.peng.tingshu.ai.service;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class AiExecution {
    private static final ThreadLocal<AiExecution> CURRENT = new ThreadLocal<>();
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final AtomicBoolean userCancelled = new AtomicBoolean();
    private final AtomicBoolean emitted = new AtomicBoolean();
    private final CopyOnWriteArrayList<Runnable> cancellations = new CopyOnWriteArrayList<>();
    private final Consumer<String> delta;
    private final String token;
    private Consumer<String> status = value -> {};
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
    public synchronized boolean isCompleted() { return completed; }
    public synchronized void acceptQuestion() { check(); questionAccepted = true; }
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
    public void providerCall() { check(); if (++providerCalls > maxProviderCalls) throw new IllegalStateException("Per-request model budget exceeded"); }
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
