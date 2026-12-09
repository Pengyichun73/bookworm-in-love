import { computed, onScopeDispose, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { saveLocal } from '../utils/storage';
import { useAuthStore } from './auth';
import { useLibraryStore } from './library';
import { readLocalLibrary } from '../utils/localLibrary';
import Service from '../utils/request';
import { safeMediaCoverUrl } from '../api/ai/mediaCards';
import { resolveMediaUrl } from '../utils/media';

export interface PlaylistItem {
  kind: 'album' | 'track'; id: string; albumId: string; title: string; creator: string; cover: string;
}
export interface LocalPlaylist { id: string; name: string; updatedAt: number; items: PlaylistItem[]; excludedLegacyAlbumIds?: string[] }
export const DEFAULT_SHELF_ID = '__default__';
interface CloudSnapshot { revision: number; playlists: LocalPlaylist[]; imports: string[] }
const api = new Service();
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
  const cloud = computed(() => scope.value?.startsWith('user:') === true);
  const busy = ref(false);
  const ready = ref(false);
  const imports = ref<string[]>([]);
  let serverVersion = -1;
  let operation: AbortController | undefined;
  const scopeLabel = computed(() => cloud.value ? '当前账号 · 云端书架' : scope.value ? '游客 · 仅此浏览器' : '正在恢复账号');
  const shelves = computed<LocalPlaylist[]>(() => {
    const stored = playlists.value.find(list => list.id === DEFAULT_SHELF_ID);
    const hidden = new Set(stored?.excludedLegacyAlbumIds || []);
    const items = new Map((cloud.value ? [] : library.saved).filter(album => !hidden.has(String(album.id))).map(album => {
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
  function accept(snapshot: CloudSnapshot) {
    if (snapshot.revision !== serverVersion) revision.value++;
    serverVersion = snapshot.revision; playlists.value = snapshot.playlists; imports.value = snapshot.imports;
    ready.value = true; error.value = '';
  }
  async function reload() {
    if (!scope.value || busy.value) return false;
    const controller = new AbortController(); operation = controller; busy.value = true;
    try {
      if (cloud.value) {
        const result = await api.get<CloudSnapshot>({ url: '/api/user/bookshelves', session: { token: auth.token }, signal: controller.signal });
        if (controller.signal.aborted) return false;
        accept(result.data);
      } else { playlists.value = read(); revision.value++; ready.value = true; error.value = ''; }
      return true;
    } catch (failure) {
      if (!controller.signal.aborted) { ready.value = false; error.value = failure instanceof Error ? failure.message : '书架读取失败'; }
      return false;
    } finally { if (operation === controller) { busy.value = false; operation = undefined; } }
  }
  async function update(change: (current: LocalPlaylist[]) => LocalPlaylist[], importKey?: string) {
    if (!ready.value || busy.value || !storageKey.value) {
      library.notify(busy.value ? '书架正在同步，请稍后操作。' : '请先重新读取书架。'); return false;
    }
    const controller = new AbortController(); operation = controller; busy.value = true;
    let submitted = false;
    try {
      const next = change(cloud.value ? JSON.parse(JSON.stringify(playlists.value)) : read());
      if (cloud.value) {
        submitted = true;
        const result = await api.put<CloudSnapshot>({ url: '/api/user/bookshelves', session: { token: auth.token }, signal: controller.signal,
          data: { revision: serverVersion, playlists: next.map(({ id, name, updatedAt, items }) => ({ id, name, updatedAt,
            items: items.map(({ kind, id, albumId, title, creator, cover }) => ({ kind, id, albumId, title, creator, cover: safeMediaCoverUrl(resolveMediaUrl(cover)) || '' })) })), importKey } });
        if (controller.signal.aborted) return false;
        accept(result.data);
      } else {
        if (!saveLocal(storageKey.value, { version: 1, playlists: next })) throw new Error('浏览器书架保存失败');
        playlists.value = next; revision.value++; error.value = '';
      }
      return true;
    } catch (failure) {
      if (!controller.signal.aborted) {
        if (submitted) ready.value = false;
        error.value = (failure instanceof Error ? failure.message : '书架保存失败') + (submitted ? '。请重新读取云端结果再操作。' : '');
        library.notify(error.value, { kind: 'error' });
      }
      return false;
    } finally { if (operation === controller) { busy.value = false; operation = undefined; } }
  }
  function validName(name: string) {
    const clean = name.trim();
    if (!clean || clean.length > 60) throw new Error('书架名称请输入1～60个字符。');
    return clean;
  }
  async function create(name: string, expectedRevision?: number) {
    const id = crypto.randomUUID();
    const snapshot = JSON.stringify(playlists.value);
    return await update(current => {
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
      if (!cloud.value && id === DEFAULT_SHELF_ID && key.startsWith('album:')) list.excludedLegacyAlbumIds = [...new Set([...(list.excludedLegacyAlbumIds || []), key.slice(6)])];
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
    target.value = itemFor(album, chapter); sourceAlbum.value = album; dialogOpen.value = true;
  }
  function chooseCreate() { target.value = null; sourceAlbum.value = null; dialogOpen.value = true; }
  function close() { dialogOpen.value = false; target.value = null; sourceAlbum.value = null; }
  async function saveMembership(selected: string[], expectedRevision: number) {
    const item = target.value;
    if (!item || expectedRevision !== revision.value) { library.notify('书架已发生变化，请重新核对选择。'); return false; }
    const snapshot = JSON.stringify(playlists.value);
    const legacySnapshot = JSON.stringify(library.saved);
    const success = await update(current => {
      if (JSON.stringify(current) !== snapshot || (!cloud.value && JSON.stringify(readLocalLibrary('saved')) !== legacySnapshot) || selected.some(id => id !== DEFAULT_SHELF_ID && !current.some(list => list.id === id))) throw new Error('书架已发生变化，请重新读取后选择。');
      if (!current.some(list => list.id === DEFAULT_SHELF_ID)) current.unshift({ id: DEFAULT_SHELF_ID, name: '我喜欢的声音', updatedAt: Date.now(), items: [] });
      const key = playlistItemKey(item);
      return current.map(list => {
        const before = list.items.some(entry => playlistItemKey(entry) === key) || !cloud.value && list.id === DEFAULT_SHELF_ID && item.kind === 'album' && library.saved.some(album => String(album.id) === item.id) && !(list.excludedLegacyAlbumIds || []).includes(item.id);
        const after = selected.includes(list.id);
        if (before === after) return list;
        const hidden = new Set(list.excludedLegacyAlbumIds || []);
        if (list.id === DEFAULT_SHELF_ID && item.kind === 'album') { if (after) hidden.delete(item.id); else hidden.add(item.id); }
        return { ...list, ...(list.id === DEFAULT_SHELF_ID ? { excludedLegacyAlbumIds: [...hidden] } : {}), updatedAt: Date.now(), items: after ? [...list.items.filter(entry => playlistItemKey(entry) !== key), { ...item }] : list.items.filter(entry => playlistItemKey(entry) !== key) };
      });
    });
    if (success && target.value === item) { library.notify(selected.length ? `已收录到 ${selected.length} 个书架` : '已移出书架'); close(); }
    return success;
  }
  const importPlan = ref<{ key: string; lists: LocalPlaylist[] } | null>(null);
  function prepareImport() {
    if (!cloud.value || !ready.value || busy.value) return;
    importPlan.value = null;
    try {
      const marker = `${storageKey.value}:import-id`;
      let key = localStorage.getItem(marker);
      if (!key) { key = crypto.randomUUID(); localStorage.setItem(marker, key); }
      if (imports.value.includes(key)) { library.notify('此设备的旧收藏已经导入。'); return; }
      const lists = read();
      let favorite = lists.find(list => list.id === DEFAULT_SHELF_ID);
      if (!favorite) { favorite = { id: DEFAULT_SHELF_ID, name: '我喜欢的声音', updatedAt: Date.now(), items: [] }; lists.unshift(favorite); }
      const known = new Set(favorite.items.map(playlistItemKey));
      for (const album of readLocalLibrary('saved')) {
        const item = itemFor(album);
        if (!known.has(playlistItemKey(item)) && !favorite.excludedLegacyAlbumIds?.includes(item.id)) { favorite.items.push(item); known.add(playlistItemKey(item)); }
      }
      if (lists.length === 1 && !favorite.items.length) { library.notify('未找到可导入的旧收藏。'); return; }
      importPlan.value = { key, lists };
    } catch { error.value = '旧收藏无法读取，请检查浏览器存储。'; }
  }
  async function confirmImport() {
    const plan = importPlan.value;
    if (!cloud.value || !plan || imports.value.includes(plan.key)) return;
    if (await update(current => {
      for (const old of plan.lists) {
        const existing = current.find(list => list.id === old.id);
        if (!existing) { current.push(old); continue; }
        const known = new Set(existing.items.map(playlistItemKey));
        existing.items.push(...old.items.filter(item => !known.has(playlistItemKey(item))));
      }
      return current;
    }, plan.key)) { importPlan.value = null; library.notify('旧收藏已导入当前账号。'); }
  }
  watch([storageKey, () => auth.token], () => {
    operation?.abort(); operation = undefined; busy.value = ready.value = false; serverVersion = -1;
    close(); playlists.value = []; imports.value = []; importPlan.value = null; error.value = ''; revision.value++;
    if (storageKey.value) void reload();
  }, { immediate: true, flush: 'sync' });
  function storageChanged(event: StorageEvent) { if (!cloud.value && event.storageArea === localStorage && (event.key === null || event.key === storageKey.value)) void reload(); }
  function refreshCloud() { if (cloud.value && document.visibilityState === 'visible') void reload(); }
  window.addEventListener('online', refreshCloud);
  document.addEventListener('visibilitychange', refreshCloud);
  window.addEventListener('storage', storageChanged);
  onScopeDispose(() => { operation?.abort(); window.removeEventListener('online', refreshCloud); document.removeEventListener('visibilitychange', refreshCloud); window.removeEventListener('storage', storageChanged); });
  return { playlists, shelves, error, dialogOpen, target, sourceAlbum, revision, scope, scopeLabel, reload, create, rename, remove, removeItem, contains, choose, chooseCreate, close, saveMembership, ready, busy, cloud, importPlan, prepareImport, confirmImport };
});
