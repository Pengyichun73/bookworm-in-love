import { computed, onScopeDispose, ref } from 'vue';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';

export interface PlaybackProgressSnapshot {
  token: string;
  refreshToken: string;
  userId: number | null;
  revision: number;
  album: ListeningAlbum;
  chapter: ListeningChapter;
  position: number;
  recordedAt: number;
  cloud: boolean;
}

export function usePlaybackProgress(options: {
  read: () => PlaybackProgressSnapshot | null;
  valid: (snapshot: PlaybackProgressSnapshot) => boolean;
  local: (snapshot: PlaybackProgressSnapshot) => boolean;
  remote: (snapshot: PlaybackProgressSnapshot, keepalive: boolean, signal: AbortSignal) => Promise<unknown>;
}) {
  const localStatus = ref<'idle' | 'saved' | 'memory-only'>('idle');
  const cloudStatus = ref<'local-only' | 'pending' | 'syncing' | 'synced' | 'error'>('local-only');
  const pendingCount = ref(0);
  const pending = new Map<string, PlaybackProgressSnapshot>();
  const confirmed = new Map<string, string>();
  const failed = new Map<string, string>();
  let localTimer: ReturnType<typeof setTimeout> | undefined;
  let remoteTimer: ReturnType<typeof setTimeout> | undefined;
  let localPending: PlaybackProgressSnapshot | null = null;
  let localStamp = '';
  let localWrittenAt = -Infinity;
  let remoteStartedAt = -Infinity;
  let generation = 0;
  let urgent = false;
  let exitRequested = false;
  let active: { controller: AbortController; snapshot: PlaybackProgressSnapshot; generation: number } | undefined;
  const keyOf = (snapshot: PlaybackProgressSnapshot) => `${snapshot.album.id}:${snapshot.chapter.id}`;
  const remoteStamp = (snapshot: PlaybackProgressSnapshot) => `${keyOf(snapshot)}:${Math.floor(snapshot.position)}`;
  const localStampOf = (snapshot: PlaybackProgressSnapshot) => `${remoteStamp(snapshot)}:${snapshot.chapter.duration}`;
  const busy = computed(() => cloudStatus.value === 'syncing');

  function writeLocal(force = false) {
    clearTimeout(localTimer);
    const snapshot = localPending;
    if (!snapshot || !options.valid(snapshot)) { localPending = null; return; }
    const stamp = localStampOf(snapshot);
    if (stamp === localStamp && localStatus.value === 'saved') { localPending = null; return; }
    const wait = 10000 - (performance.now() - localWrittenAt);
    if (!force && wait > 0) { localTimer = setTimeout(() => writeLocal(), wait); return; }
    localWrittenAt = performance.now();
    localPending = null;
    localStamp = stamp;
    try { localStatus.value = options.local(snapshot) ? 'saved' : 'memory-only'; }
    catch { localStatus.value = 'memory-only'; }
    if (localStatus.value === 'memory-only') localPending = snapshot;
  }

  function updatePendingCount() {
    while (pending.size > 60) {
      const oldest = pending.keys().next().value!;
      pending.delete(oldest);
      failed.delete(oldest);
    }
    pendingCount.value = pending.size;
  }

  function enqueue(snapshot: PlaybackProgressSnapshot) {
    if (!snapshot.cloud) { if (!active && !pending.size) cloudStatus.value = 'local-only'; return; }
    const key = keyOf(snapshot);
    const stamp = remoteStamp(snapshot);
    if (confirmed.get(key) === stamp && !(active && keyOf(active.snapshot) === key && remoteStamp(active.snapshot) !== stamp)) {
      pending.delete(key);
      updatePendingCount();
      if (!active && !pending.size) cloudStatus.value = 'synced';
      return;
    }
    if (active && remoteStamp(active.snapshot) === stamp) { pending.delete(key); updatePendingCount(); return; }
    pending.set(key, snapshot);
    if (failed.get(key) !== stamp) failed.delete(key);
    updatePendingCount();
    if (!active && failed.get(key) !== stamp) cloudStatus.value = 'pending';
  }

  function schedule(force = false, keepalive = false) {
    if (!pending.size) { urgent = false; exitRequested = false; return; }
    urgent ||= force;
    exitRequested ||= keepalive;
    if (active) return;
    clearTimeout(remoteTimer);
    const snapshot = [...pending.values()].find(item => options.valid(item) && failed.get(keyOf(item)) !== remoteStamp(item));
    if (!snapshot) { urgent = false; exitRequested = false; cloudStatus.value = 'error'; return; }
    const wait = urgent ? 0 : Math.max(0, 15000 - (performance.now() - remoteStartedAt));
    if (wait > 0) { remoteTimer = setTimeout(() => schedule(), wait); return; }
    void send(snapshot);
  }

  async function send(snapshot: PlaybackProgressSnapshot) {
    const operation = { controller: new AbortController(), snapshot, generation };
    active = operation;
    const keepalive = exitRequested;
    urgent = false; exitRequested = false;
    pending.delete(keyOf(snapshot));
    updatePendingCount();
    remoteStartedAt = performance.now();
    cloudStatus.value = 'syncing';
    try {
      await options.remote(snapshot, keepalive, operation.controller.signal);
      if (operation.generation !== generation || !options.valid(snapshot)) return;
      confirmed.set(keyOf(snapshot), remoteStamp(snapshot));
      if (confirmed.size > 60) confirmed.delete(confirmed.keys().next().value!);
      failed.delete(keyOf(snapshot));
      cloudStatus.value = pending.size ? 'pending' : 'synced';
    } catch {
      if (operation.generation !== generation || !options.valid(snapshot)) return;
      const key = keyOf(snapshot);
      if (!pending.has(key)) pending.set(key, snapshot);
      failed.set(key, remoteStamp(snapshot));
      cloudStatus.value = 'error';
      updatePendingCount();
    } finally {
      if (active === operation) {
        active = undefined;
        if (operation.generation === generation) schedule();
      }
    }
  }

  function record(force = false, keepalive = false) {
    const snapshot = options.read();
    if (!snapshot || !options.valid(snapshot) || !Number.isFinite(snapshot.position) || snapshot.position < 0) return false;
    localPending = snapshot;
    writeLocal(force);
    enqueue(snapshot);
    schedule(force, keepalive);
    return true;
  }

  function retry() {
    failed.clear();
    if (!record(true)) writeLocal(true);
    schedule(true);
  }

  function reset() {
    generation++;
    clearTimeout(localTimer); clearTimeout(remoteTimer);
    active?.controller.abort(); active = undefined;
    pending.clear(); confirmed.clear(); failed.clear(); localPending = null;
    localStamp = ''; localWrittenAt = -Infinity; remoteStartedAt = -Infinity;
    urgent = false; exitRequested = false;
    localStatus.value = 'idle'; cloudStatus.value = 'local-only'; pendingCount.value = 0;
  }
  onScopeDispose(reset);
  return { localStatus, cloudStatus, pendingCount, busy, record, retry, reset };
}
