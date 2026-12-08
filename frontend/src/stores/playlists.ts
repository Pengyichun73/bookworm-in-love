import { computed, onScopeDispose, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { saveLocal } from '../utils/storage';
import { useAuthStore } from './auth';
import { useLibraryStore } from './library';
import { readLocalLibrary } from '../utils/localLibrary';

export interface PlaylistItem {
  kind: 'album' | 'track'; id: string; albumId: string; title: string; creator: string; cover: string;
}
export interface LocalPlaylist { id: string; name: string; updatedAt: number; items: PlaylistItem[]; excludedLegacyAlbumIds?: string[] }
export const DEFAULT_SHELF_ID = '__default__';
export function playlistItemKey(item: PlaylistItem) { return `${item.kind}:${item.id}`; }

export const usePlaylistsStore = defineStore('playlists', () => {
  const auth = useAuthStore();
  const library = useLibraryStore();
  const scope = computed(() => auth.token ? auth.profile?.id ? `user:${auth.profile.id}` : null : 'guest');
  const storageKey = computed(() => scope.value ? `bookworm.playlists.v1:${scope.value}` : null);
  const playlists = ref<LocalPlaylist[]>([]);
  const error = ref('');
  const dialogOpen = ref(false);
  const target = ref<PlaylistItem | null>(null);
  const sourceAlbum = ref<ListeningAlbum | null>(null);
  const revision = ref(0);
  const scopeLabel = computed(() => scope.value === 'guest' ? '游客 · 仅此浏览器' : scope.value ? '当前账号 · 仅此浏览器' : '正在恢复账号');
  const shelves = computed<LocalPlaylist[]>(() => {
    const stored = playlists.value.find(list => list.id === DEFAULT_SHELF_ID);
    const hidden = new Set(stored?.excludedLegacyAlbumIds || []);
    const items = new Map(library.saved.filter(album => !hidden.has(String(album.id))).map(album => {
      const entry = itemFor(album); return [playlistItemKey(entry), entry];
    }));
    for (const entry of stored?.items || []) items.set(playlistItemKey(entry), entry);
    return [{ id: DEFAULT_SHELF_ID, name: '我喜欢的声音', updatedAt: stored?.updatedAt || 0, items: [...items.values()] }, ...playlists.value.filter(list => list.id !== DEFAULT_SHELF_ID)];
  });
  function read(): LocalPlaylist[] {
    if (!storageKey.value) throw new Error('账号尚未恢复，请稍后再试。');
    const raw = localStorage.getItem(storageKey.value);
    if (raw === null) return [];
    const data: unknown = JSON.parse(raw);
    if (!data || typeof data !== 'object' || !('version' in data) || data.version !== 1 || !('playlists' in data) || !Array.isArray(data.playlists)) throw new Error('书架存储格式无法读取，未覆盖原记录。');
    const ids = new Set<string>();
    for (const list of data.playlists) {
      if (!list || typeof list.id !== 'string' || ids.has(list.id) || typeof list.name !== 'string' || !list.name.trim() || !Number.isFinite(list.updatedAt) || !Array.isArray(list.items)) throw new Error('书架数据异常，未覆盖原记录。');
      ids.add(list.id);
      if (list.excludedLegacyAlbumIds !== undefined && (!Array.isArray(list.excludedLegacyAlbumIds) || !list.excludedLegacyAlbumIds.every((id: unknown) => typeof id === 'string'))) throw new Error('旧收藏映射异常，未覆盖原记录。');
      const items = new Set<string>();
      for (const item of list.items) {
        if (!item || !['album', 'track'].includes(item.kind) || !['id', 'albumId', 'title', 'creator', 'cover'].every(key => typeof item[key] === 'string') || !item.id || !item.albumId || items.has(playlistItemKey(item))) throw new Error('书架内容异常，未覆盖原记录。');
        items.add(playlistItemKey(item));
      }
    }
    return data.playlists;
  }
  function reload() {
    try { playlists.value = read(); error.value = ''; revision.value++; return true; }
    catch (failure) { error.value = failure instanceof Error ? failure.message : '书架无法读取，请检查浏览器存储权限。'; return false; }
  }
  function update(change: (current: LocalPlaylist[]) => LocalPlaylist[]) {
    try {
      const next = change(read());
      if (!storageKey.value || !saveLocal(storageKey.value, { version: 1, playlists: next })) throw new Error('书架保存失败，原记录未被替换。');
      playlists.value = next; error.value = ''; revision.value++; return true;
    } catch (failure) { error.value = failure instanceof Error ? failure.message : '书架保存失败。'; library.notify(error.value, { kind: 'error' }); return false; }
  }
  function validName(name: string) {
    const clean = name.trim();
    if (!clean || clean.length > 60) throw new Error('书架名称请输入1～60个字符。');
    return clean;
  }
  function create(name: string, expectedRevision?: number) {
    const id = crypto.randomUUID();
    const snapshot = JSON.stringify(playlists.value);
    return update(current => {
      if (expectedRevision !== undefined && (expectedRevision !== revision.value || JSON.stringify(current) !== snapshot)) throw new Error('书架已发生变化，请重新读取并核对选择。');
      return [...current, { id, name: validName(name), updatedAt: Date.now(), items: [] }];
    }) ? id : null;
  }
  function rename(id: string, name: string) {
    if (id === DEFAULT_SHELF_ID) return false;
    return update(current => {
      const list = current.find(item => item.id === id);
      if (!list) throw new Error('书架已不存在，请重新读取。');
      list.name = validName(name); list.updatedAt = Date.now(); return current;
    });
  }
  function remove(id: string) { return id !== DEFAULT_SHELF_ID && update(current => current.filter(item => item.id !== id)); }
  function removeItem(id: string, key: string) {
    return update(current => {
      let list = current.find(item => item.id === id);
      if (!list && id === DEFAULT_SHELF_ID) { list = { id, name: '我喜欢的声音', updatedAt: Date.now(), items: [] }; current.unshift(list); }
      if (!list) throw new Error('书架已不存在，请重新读取。');
      if (id === DEFAULT_SHELF_ID && key.startsWith('album:')) list.excludedLegacyAlbumIds = [...new Set([...(list.excludedLegacyAlbumIds || []), key.slice(6)])];
      list.items = list.items.filter(item => playlistItemKey(item) !== key); list.updatedAt = Date.now(); return current;
    });
  }
  function itemFor(album: ListeningAlbum, chapter?: ListeningChapter | null): PlaylistItem {
    return { kind: chapter ? 'track' : 'album', id: String(chapter?.id ?? album.id), albumId: String(album.id), title: chapter?.title || album.title, creator: album.creator, cover: album.cover || '' };
  }
  function contains(album: ListeningAlbum, chapter?: ListeningChapter | null) {
    const key = playlistItemKey(itemFor(album, chapter));
    return shelves.value.some(list => list.items.some(item => playlistItemKey(item) === key));
  }
  function choose(album?: ListeningAlbum | null, chapter?: ListeningChapter | null) {
    if (!album) return;
    if (!reload()) { library.notify(error.value, { kind: 'error' }); return; }
    target.value = itemFor(album, chapter); sourceAlbum.value = album; dialogOpen.value = true;
  }
  function chooseCreate() { target.value = null; sourceAlbum.value = null; dialogOpen.value = true; }
  function close() { dialogOpen.value = false; target.value = null; sourceAlbum.value = null; }
  function saveMembership(selected: string[], expectedRevision: number) {
    const item = target.value;
    if (!item || expectedRevision !== revision.value) { library.notify('书架已发生变化，请重新核对选择。'); return false; }
    const snapshot = JSON.stringify(playlists.value);
    const legacySnapshot = JSON.stringify(library.saved);
    const success = update(current => {
      if (JSON.stringify(current) !== snapshot || JSON.stringify(readLocalLibrary('saved')) !== legacySnapshot || selected.some(id => id !== DEFAULT_SHELF_ID && !current.some(list => list.id === id))) throw new Error('书架已发生变化，请重新读取后选择。');
      if (!current.some(list => list.id === DEFAULT_SHELF_ID)) current.unshift({ id: DEFAULT_SHELF_ID, name: '我喜欢的声音', updatedAt: Date.now(), items: [] });
      const key = playlistItemKey(item);
      return current.map(list => {
        const before = list.items.some(entry => playlistItemKey(entry) === key) || list.id === DEFAULT_SHELF_ID && item.kind === 'album' && library.saved.some(album => String(album.id) === item.id) && !(list.excludedLegacyAlbumIds || []).includes(item.id);
        const after = selected.includes(list.id);
        if (before === after) return list;
        const hidden = new Set(list.excludedLegacyAlbumIds || []);
        if (list.id === DEFAULT_SHELF_ID && item.kind === 'album') { if (after) hidden.delete(item.id); else hidden.add(item.id); }
        return { ...list, ...(list.id === DEFAULT_SHELF_ID ? { excludedLegacyAlbumIds: [...hidden] } : {}), updatedAt: Date.now(), items: after ? [...list.items.filter(entry => playlistItemKey(entry) !== key), { ...item }] : list.items.filter(entry => playlistItemKey(entry) !== key) };
      });
    });
    if (success) { library.notify(selected.length ? `已收录到 ${selected.length} 个书架，仅此浏览器可见` : '已从所选书架移出，原始旧收藏数据和购买权益未删除'); close(); }
    return success;
  }
  watch(storageKey, () => { close(); playlists.value = []; error.value = ''; if (storageKey.value) reload(); }, { immediate: true, flush: 'sync' });
  function storageChanged(event: StorageEvent) { if (event.storageArea === localStorage && (event.key === null || event.key === storageKey.value)) reload(); }
  window.addEventListener('storage', storageChanged);
  onScopeDispose(() => window.removeEventListener('storage', storageChanged));
  return { playlists, shelves, error, dialogOpen, target, sourceAlbum, revision, scope, scopeLabel, reload, create, rename, remove, removeItem, contains, choose, chooseCreate, close, saveMembership };
});
