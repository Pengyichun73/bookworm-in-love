import { computed, onScopeDispose, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import { albumsService } from '../api';
import { isDemoMode } from '../config';
import type { RequestSession } from '../utils/request';
import { useAuthStore } from './auth';

export interface ListeningPosition {
  albumId: number | string;
  trackId: number | string;
  positionSeconds: number;
  updatedAt: number | null;
}
export interface CloudPosition {
  record: ListeningPosition | null;
  status: 'available' | 'empty' | 'unavailable' | 'local-only';
}

const prefix = 'bookworm.listening-progress.v1.';
function validId(value: unknown): value is string | number {
  return typeof value === 'number' ? Number.isSafeInteger(value) && value > 0
    : typeof value === 'string' && value.trim().length > 0 && value.length <= 128;
}
function validPosition(value: unknown): value is ListeningPosition {
  if (!value || typeof value !== 'object') return false;
  const record = value as Record<string, unknown>;
  return validId(record.albumId) && validId(record.trackId)
    && typeof record.positionSeconds === 'number' && Number.isFinite(record.positionSeconds) && record.positionSeconds >= 0
    && (record.updatedAt === null || typeof record.updatedAt === 'number' && Number.isSafeInteger(record.updatedAt) && record.updatedAt > 0);
}
function copy(record: ListeningPosition): ListeningPosition {
  return { albumId: record.albumId, trackId: record.trackId, positionSeconds: record.positionSeconds, updatedAt: record.updatedAt };
}
export function chooseListeningPosition(local: ListeningPosition | null, cloud: ListeningPosition | null) {
  if (!local && !cloud) return { position: 0, source: 'start' as const };
  if (!local) return { position: cloud!.positionSeconds, source: 'cloud' as const };
  if (!cloud || local.updatedAt === null || cloud.updatedAt === null || local.updatedAt >= cloud.updatedAt) {
    return { position: local.positionSeconds, source: 'local' as const };
  }
  return { position: cloud.positionSeconds, source: 'cloud' as const };
}

export const useListeningProgressStore = defineStore('listening-progress', () => {
  const auth = useAuthStore();
  const records = ref<ListeningPosition[]>([]);
  const storageError = ref('');
  let readBlocked = false;
  const owner = computed(() => !auth.ready ? null : !auth.token ? 'guest'
    : auth.profile && Number.isSafeInteger(auth.profile.id) && auth.profile.id > 0 ? `user.${auth.profile.id}` : null);
  const latest = computed(() => [...records.value].filter(item => [item.albumId, item.trackId].every(id => /^\d+$/.test(String(id)) && Number.isSafeInteger(Number(id)) && Number(id) > 0))
    .sort((left, right) => (right.updatedAt || 0) - (left.updatedAt || 0))[0] || null);

  function read(key: string) {
    const raw = localStorage.getItem(key);
    if (raw === null) return [];
    const value: unknown = JSON.parse(raw);
    if (!Array.isArray(value) || !value.every(validPosition)) throw new Error('invalid progress');
    if (new Set(value.map(item => `${item.albumId}:${item.trackId}`)).size !== value.length) throw new Error('duplicate progress');
    return value.map(copy);
  }
  function reload() {
    records.value = [];
    storageError.value = '';
    readBlocked = false;
    if (owner.value === null) return;
    try { records.value = read(prefix + owner.value); }
    catch { readBlocked = true; storageError.value = '账号进度存储无法读取，本次进度仅留在内存；原存储不会被覆盖。'; }
  }
  watch([owner, () => auth.sessionRevision], reload, { immediate: true, flush: 'sync' });
  function changed(event: StorageEvent) {
    if (event.key === null || event.key === prefix + owner.value) reload();
  }
  window.addEventListener('storage', changed);
  onScopeDispose(() => window.removeEventListener('storage', changed));

  function find(albumId: number | string, trackId: number | string) {
    const record = records.value.find(item => String(item.albumId) === String(albumId) && String(item.trackId) === String(trackId));
    return record ? copy(record) : null;
  }
  function remember(albumId: number | string, trackId: number | string, positionSeconds: number, updatedAt: number) {
    const record: ListeningPosition = { albumId, trackId, positionSeconds, updatedAt };
    if (owner.value === null || !validPosition(record)) return false;
    const key = prefix + owner.value;
    let latestRecords = records.value;
    try {
      const stored = read(key);
      readBlocked = false;
      if (storageError.value) {
        const merged = new Map(stored.map(item => [`${item.albumId}:${item.trackId}`, item]));
        for (const item of records.value) {
          const previous = merged.get(`${item.albumId}:${item.trackId}`);
          if (!previous || (item.updatedAt || 0) >= (previous.updatedAt || 0)) merged.set(`${item.albumId}:${item.trackId}`, item);
        }
        latestRecords = [...merged.values()];
      } else latestRecords = stored;
    }
    catch { readBlocked = true; storageError.value = '账号进度存储无法读取，本次进度仅留在内存；原存储不会被覆盖。'; }
    const previous = latestRecords.find(item => String(item.albumId) === String(albumId) && String(item.trackId) === String(trackId));
    const newest = previous && (previous.updatedAt || 0) > updatedAt ? previous : record;
    records.value = [newest, ...latestRecords.filter(item => String(item.albumId) !== String(albumId) || String(item.trackId) !== String(trackId))]
      .sort((left, right) => (right.updatedAt || 0) - (left.updatedAt || 0)).slice(0, 60);
    if (readBlocked) return false;
    try { localStorage.setItem(key, JSON.stringify(records.value.map(copy))); storageError.value = ''; return true; }
    catch { storageError.value = '账号进度无法保存到浏览器，本次进度仅留在内存。'; return false; }
  }

  async function fetchCloud(trackId: number | null, options: { signal?: AbortSignal; session?: RequestSession } = {}): Promise<CloudPosition> {
    if (isDemoMode || !auth.isAuthenticated || owner.value === null) return { record: null, status: 'local-only' };
    const userId = auth.profile!.id;
    const revision = auth.sessionRevision;
    const session = options.session || { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || '' };
    if (session.token !== auth.token) return { record: null, status: 'unavailable' };
    const controller = new AbortController();
    const abort = () => controller.abort();
    if (options.signal?.aborted) abort();
    else options.signal?.addEventListener('abort', abort, { once: true });
    const timeout = setTimeout(abort, 2500);
    try {
      const response = trackId === null ? await albumsService.getLatelyTrack({ session, signal: controller.signal })
        : await albumsService.getTrackProgress(trackId, { session, signal: controller.signal });
      if (controller.signal.aborted || auth.token !== session.token || auth.profile?.id !== userId || auth.sessionRevision !== revision) return { record: null, status: 'unavailable' };
      if (response.data === null) return { record: null, status: 'empty' };
      const value = response.data;
      const record = { albumId: value.albumId, trackId: value.trackId, positionSeconds: value.breakSecond, updatedAt: value.updatedAt ?? null };
      if (!validPosition(record) || !Number.isSafeInteger(record.albumId) || !Number.isSafeInteger(record.trackId)
        || trackId !== null && record.trackId !== trackId) return { record: null, status: 'unavailable' };
      return { record, status: 'available' };
    } catch { return { record: null, status: 'unavailable' }; }
    finally { clearTimeout(timeout); options.signal?.removeEventListener('abort', abort); }
  }
  async function readCloud(albumId: number | string, trackId: number | string, options: { signal?: AbortSignal; session?: RequestSession } = {}): Promise<CloudPosition> {
    const numericId = Number(trackId);
    if (!Number.isSafeInteger(numericId) || numericId < 1) return { record: null, status: 'local-only' };
    const result = await fetchCloud(numericId, options);
    if (result.record && String(result.record.albumId) !== String(albumId)) return { record: null, status: 'unavailable' };
    return result;
  }
  return { records, latest, owner, storageError, find, remember, readCloud, readLatest: (options?: { signal?: AbortSignal; session?: RequestSession }) => fetchCloud(null, options) };
});
