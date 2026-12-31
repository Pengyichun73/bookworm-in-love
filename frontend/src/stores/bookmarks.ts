import { computed, onScopeDispose, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import { useAuthStore } from './auth';
import { buildBookmarksMarkdown, downloadTextFile, type BookmarkTitleLookup } from '../utils/bookmarkExport';

export interface ListeningBookmark {
  id: string;
  albumId: string | number;
  trackId: string | number;
  positionSeconds: number;
  note: string;
  createdAt: number;
}

const prefix = 'bookworm.bookmarks.v1.';
export const bookmarkNoteLimit = 1000;
function validId(value: unknown): value is string | number {
  return typeof value === 'number' ? Number.isSafeInteger(value) && value > 0
    : typeof value === 'string' && value.trim().length > 0 && value.length <= 128;
}
function validBookmark(value: unknown): value is ListeningBookmark {
  if (!value || typeof value !== 'object') return false;
  const item = value as Record<string, unknown>;
  return typeof item.id === 'string' && item.id.length > 0 && item.id.length <= 128
    && validId(item.albumId) && validId(item.trackId)
    && typeof item.positionSeconds === 'number' && Number.isFinite(item.positionSeconds) && item.positionSeconds >= 0
    && typeof item.note === 'string' && item.note.length <= bookmarkNoteLimit
    && typeof item.createdAt === 'number' && Number.isSafeInteger(item.createdAt) && item.createdAt > 0;
}
function copy(item: ListeningBookmark): ListeningBookmark {
  return { id: item.id, albumId: item.albumId, trackId: item.trackId, positionSeconds: item.positionSeconds, note: item.note, createdAt: item.createdAt };
}

export const useBookmarksStore = defineStore('bookmarks', () => {
  const auth = useAuthStore();
  const owner = computed(() => {
    if (!auth.ready) return null;
    if (!auth.token) return 'guest';
    return auth.profile && Number.isSafeInteger(auth.profile.id) && auth.profile.id > 0 ? `user.${auth.profile.id}` : null;
  });
  const entries = ref<ListeningBookmark[]>([]);
  const error = ref('');
  const revision = ref(0);
  const records = computed(() => entries.value.map(copy));
  const writable = computed(() => owner.value !== null && !error.value);

  function read(key: string): ListeningBookmark[] {
    const raw = localStorage.getItem(key);
    if (raw === null) return [];
    const data: unknown = JSON.parse(raw);
    if (!Array.isArray(data) || !data.every(validBookmark) || new Set(data.map(item => item.id)).size !== data.length) {
      throw new Error('invalid bookmarks');
    }
    return data.map(copy);
  }

  function reload() {
    entries.value = [];
    error.value = '';
    revision.value++;
    if (owner.value === null) return;
    try { entries.value = read(prefix + owner.value); }
    catch { error.value = '无法读取本地书签，已暂停修改以保护原数据。请检查浏览器存储后重试。'; }
  }

  watch([owner, () => auth.sessionRevision], reload, { immediate: true, flush: 'sync' });
  function storageChanged(event: StorageEvent) {
    if (event.storageArea === localStorage && (event.key === null || event.key === prefix + owner.value)) reload();
  }
  window.addEventListener('storage', storageChanged);
  onScopeDispose(() => window.removeEventListener('storage', storageChanged));

  function commit(expectedRevision: number, change: (latest: ListeningBookmark[]) => ListeningBookmark[] | null) {
    if (!writable.value || revision.value !== expectedRevision || owner.value === null) return false;
    const key = prefix + owner.value;
    let latest: ListeningBookmark[];
    try { latest = read(key); }
    catch { reload(); return false; }
    const next = change(latest);
    if (next === null) { reload(); return false; }
    try { localStorage.setItem(key, JSON.stringify(next.map(copy))); }
    catch { error.value = '本地书签未保存：浏览器存储不可用或空间不足。原数据未被替换，请检查后重试。'; return false; }
    entries.value = next;
    return true;
  }

  function add(albumId: string | number, trackId: string | number, positionSeconds: number, note: string, expectedRevision: number) {
    if (!validId(albumId) || !validId(trackId) || !Number.isFinite(positionSeconds) || positionSeconds < 0 || note.length > bookmarkNoteLimit) return false;
    const item: ListeningBookmark = { id: crypto.randomUUID(), albumId, trackId, positionSeconds, note: note.trim(), createdAt: Date.now() };
    return commit(expectedRevision, latest => [...latest, item]);
  }

  function update(id: string, note: string, expectedRevision: number) {
    if (note.length > bookmarkNoteLimit) return false;
    return commit(expectedRevision, latest => latest.some(item => item.id === id)
      ? latest.map(item => item.id === id ? { ...item, note: note.trim() } : item) : null);
  }

  function remove(id: string, expectedRevision: number) {
    return commit(expectedRevision, latest => latest.some(item => item.id === id) ? latest.filter(item => item.id !== id) : null);
  }

  function exportJson() {
    if (owner.value === null || error.value) return false;
    let url = '';
    try {
      const data = read(prefix + owner.value);
      url = URL.createObjectURL(new Blob([JSON.stringify({ schemaVersion: 1, exportedAt: new Date().toISOString(), bookmarks: data }, null, 2)], { type: 'application/json' }));
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = `listening-bookmarks-${new Date().toISOString().slice(0, 10)}.json`;
      document.body.appendChild(anchor);
      try { anchor.click(); } finally { anchor.remove(); }
      return true;
    } catch { return false; }
    finally { if (url) window.setTimeout(() => URL.revokeObjectURL(url), 1000); }
  }

  function formatMarkdown(lookup: BookmarkTitleLookup = {}, subset?: readonly ListeningBookmark[]) {
    if (owner.value === null || error.value) return '';
    const source = subset ?? read(prefix + owner.value);
    return source.length ? buildBookmarksMarkdown(source, lookup) : '';
  }

  function exportMarkdown(lookup: BookmarkTitleLookup = {}, subset?: readonly ListeningBookmark[]) {
    if (owner.value === null || error.value) return false;
    try {
      const content = formatMarkdown(lookup, subset);
      if (!content) return false;
      return downloadTextFile(content, `listening-notes-${new Date().toISOString().slice(0, 10)}.md`);
    } catch {
      return false;
    }
  }

  return { owner, records, revision, error, writable, reload, add, update, remove, exportJson, formatMarkdown, exportMarkdown };
});
