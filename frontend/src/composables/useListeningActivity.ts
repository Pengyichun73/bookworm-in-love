import { onScopeDispose, ref, watch } from 'vue';
import { listeningService, type ListeningEvent } from '../api/listening';
import type { RequestSession } from '../utils/request';

interface ActivityIdentity { userId: number; token: string; revision: number }
interface ActivitySource { trackId: number; albumId: number; valid: boolean; study?: ListeningEvent['study'] }

export function useListeningActivity(audio: HTMLAudioElement, identity: () => ActivityIdentity | null, source: () => ActivitySource) {
  const enabled = ref(false);
  const status = ref<'disabled' | 'ready' | 'pending' | 'error'>('disabled');
  let owner: ActivityIdentity | null = null;
  let pending: ListeningEvent[] = [];
  let sessionId = '';
  let sequence = 0;
  let media: ActivitySource | null = null;
  let baseline: { clock: number; position: number; rate: number } | null = null;
  let generation = 0;
  let sending = false;
  let failures = 0;
  let retryAt = 0;
  let controller: AbortController | undefined;
  let capabilityController: AbortController | undefined;
  const key = () => `bookworm.listening-events.v1.${owner?.userId}`;
  const matches = () => owner && identity()?.userId === owner.userId && identity()?.token === owner.token && identity()?.revision === owner.revision;
  const session = (): RequestSession => ({ token: owner!.token, refreshToken: localStorage.getItem('refreshToken') || undefined });
  function persist() { if (owner) { try { sessionStorage.setItem(key(), JSON.stringify(pending)); } catch { status.value = 'error'; } } }
  function enqueue(type: ListeningEvent['type'], elapsed: number, start: number, end: number, rate: number) {
    if (!enabled.value || !matches() || !media) return;
    if (pending.length >= 200) { status.value = 'error'; return; }
    pending.push({ sessionId, sequence: sequence++, type, trackId: media.trackId, albumId: media.albumId, elapsedMs: Math.max(0, Math.round(elapsed)), positionStartMs: Math.max(0, Math.round(start * 1000)), positionEndMs: Math.max(0, Math.round(end * 1000)), playbackRate: rate, clientEndedAt: Date.now(), ...(media.study ? { study: media.study } : {}) });
    persist(); status.value = 'pending';
  }
  async function send(keepalive = false) {
    if (sending || !enabled.value || !matches() || !pending.length || Date.now() < retryAt) return;
    const request = generation;
    const batch = pending.slice(0, 20);
    const operation = new AbortController(); controller = operation; sending = true;
    try {
      const response = await listeningService.events(batch, session(), operation.signal, keepalive);
      if (generation !== request) return;
      if (!Array.isArray(response.data.accepted) || !Array.isArray(response.data.duplicates) || !Array.isArray(response.data.rejected) || response.data.accepted.length + response.data.duplicates.length + response.data.rejected.length !== batch.length) throw new Error('统计接收响应未确认');
      pending.splice(0, batch.length); persist(); failures = 0; retryAt = 0;
      status.value = response.data.rejected.length ? 'error' : pending.length ? 'pending' : 'ready';
    } catch { if (generation === request) { failures++; retryAt = Date.now() + Math.min(300000, 1000 * 2 ** Math.min(failures, 8)); status.value = 'error'; } }
    finally { if (generation === request) { sending = false; controller = undefined; } }
  }
  function boundary(type: ListeningEvent['type']) {
    if (baseline && matches()) enqueue(type, performance.now() - baseline.clock, baseline.position, audio.currentTime, baseline.rate);
    baseline = null;
  }
  function start() {
    const next = source();
    if (!enabled.value || !matches() || !next.valid || audio.paused || audio.seeking || audio.readyState < 3) return;
    if (!media || next.trackId !== media.trackId || next.albumId !== media.albumId) { sessionId = crypto.randomUUID(); sequence = 0; media = { ...next }; }
    if (baseline) return;
    media.study = next.study;
    enqueue('start', 0, audio.currentTime, audio.currentTime, audio.playbackRate);
    baseline = { clock: performance.now(), position: audio.currentTime, rate: audio.playbackRate };
  }
  function sample() {
    if (baseline) {
      boundary('sample');
      if (source().valid && !audio.paused && !audio.seeking && audio.readyState >= 3) baseline = { clock: performance.now(), position: audio.currentTime, rate: audio.playbackRate };
    }
    void send();
  }
  const paused = () => { boundary('pause'); void send(); };
  const waiting = () => { boundary('buffering'); void send(); };
  const seeking = () => { boundary('seek'); };
  const changedRate = () => { boundary('sample'); start(); };
  const ended = () => { boundary('end'); void send(); };
  const hidden = () => { if (document.hidden) { boundary('sample'); start(); void send(true); } };
  const leaving = () => { boundary('pause'); void send(true); };
  const handlers: [string, EventListener][] = [['playing', start], ['pause', paused], ['waiting', waiting], ['seeking', seeking], ['seeked', start], ['ratechange', changedRate], ['ended', ended], ['emptied', waiting]];
  handlers.forEach(([name, handler]) => audio.addEventListener(name, handler));
  document.addEventListener('visibilitychange', hidden); window.addEventListener('pagehide', leaving);
  const timer = setInterval(sample, 14000);
  watch(() => { const value = source(); return [value.trackId, value.albumId, value.valid] as const; }, () => {
    if (!source().valid) baseline = null;
    else start();
  }, { flush: 'post' });
  watch(identity, async next => {
    if (owner) persist();
    generation++; const request = generation;
    controller?.abort(); capabilityController?.abort();
    owner = next ? { ...next } : null; enabled.value = false; status.value = 'disabled'; pending = []; media = null; baseline = null; sending = false; failures = 0; retryAt = 0;
    if (!next) return;
    let stored: unknown = [];
    try { stored = JSON.parse(sessionStorage.getItem(key()) || '[]'); } catch { status.value = 'error'; }
    if (Array.isArray(stored)) pending = stored.slice(0, 200).filter((item): item is ListeningEvent => Boolean(item && typeof item === 'object' && typeof item.sessionId === 'string' && Number.isSafeInteger(item.sequence) && typeof item.clientEndedAt === 'number' && item.clientEndedAt >= Date.now() - 7 * 86400000));
    const operation = new AbortController(); capabilityController = operation;
    const today = new Date().toISOString().slice(0, 10);
    try {
      const response = await listeningService.statistics(today, today, { session: session(), signal: operation.signal });
      if (request !== generation) return;
      enabled.value = response.data.enabled === true; status.value = enabled.value ? 'ready' : 'disabled';
      if (enabled.value) { start(); void send(); }
    } catch { if (request === generation) status.value = 'error'; }
  }, { immediate: true, flush: 'sync' });
  onScopeDispose(() => {
    leaving(); generation++; controller?.abort(); capabilityController?.abort(); clearInterval(timer);
    handlers.forEach(([name, handler]) => audio.removeEventListener(name, handler));
    document.removeEventListener('visibilitychange', hidden); window.removeEventListener('pagehide', leaving);
  });
  return { enabled, status, boundary };
}
