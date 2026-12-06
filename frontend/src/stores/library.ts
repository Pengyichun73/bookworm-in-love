import { defineStore } from 'pinia';
import { computed, onScopeDispose, ref } from 'vue';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { saveLocal } from '../utils/storage';
import { localLibraryChoice, readLocalLibrary, type LocalLibraryKind, type LocalLibrarySelection } from '../utils/localLibrary';

export interface ListeningHistory {
  album: ListeningAlbum;
  chapter: ListeningChapter;
  position: number;
  updatedAt: number;
}

export const useLibraryStore = defineStore('library', () => {
  const saved = ref<ListeningAlbum[]>([]);
  const history = ref<ListeningHistory[]>([]);
  const savedStorageError = ref('');
  const historyStorageError = ref('');
  function reloadLocal(kind: LocalLibraryKind) {
    try {
      if (kind === 'saved') { saved.value = readLocalLibrary('saved'); savedStorageError.value = ''; }
      else { history.value = readLocalLibrary('history'); historyStorageError.value = ''; }
      return true;
    } catch {
      if (kind === 'saved') savedStorageError.value = '本地收藏无法读取，已保留原存储，暂停修改。';
      else historyStorageError.value = '本机历史无法读取，已保留原存储，暂不覆盖。';
      return false;
    }
  }
  reloadLocal('saved');
  reloadLocal('history');
  const historyAlbumIds = computed(() => new Set(history.value.map(item => String(item.album.id))));
  const savedAlbumIds = computed(() => new Set(saved.value.map(item => String(item.id))));
  const savedWithHistory = computed(() => historyStorageError.value ? [] : saved.value.filter(item => historyAlbumIds.value.has(String(item.id))));
  const savedWithoutHistory = computed(() => historyStorageError.value ? [] : saved.value.filter(item => !historyAlbumIds.value.has(String(item.id))));
  const historyInSaved = computed(() => savedStorageError.value ? [] : history.value.filter(item => savedAlbumIds.value.has(String(item.album.id))));
  const historyOutsideSaved = computed(() => savedStorageError.value ? [] : history.value.filter(item => !savedAlbumIds.value.has(String(item.album.id))));
  const notice = ref('');
  const noticeKind = ref<'info' | 'error'>('info');
  const noticeTraceId = ref('');
  const loginOpen = ref(false);
  let noticeTimer: ReturnType<typeof setTimeout> | undefined;

  function notify(message: string, options: { kind?: 'info' | 'error'; traceId?: string } = {}) {
    notice.value = message;
    noticeKind.value = options.kind || 'info';
    noticeTraceId.value = options.traceId && /^[a-f0-9]{32}$/i.test(options.traceId) ? options.traceId.toLowerCase() : '';
    clearTimeout(noticeTimer);
    noticeTimer = setTimeout(() => { notice.value = ''; noticeTraceId.value = ''; }, noticeKind.value === 'error' ? 12000 : 4200);
  }

  function toggleSaved(album: ListeningAlbum) {
    let current: ListeningAlbum[];
    try { current = readLocalLibrary('saved'); }
    catch { savedStorageError.value = '本地收藏无法读取，已保留原存储，暂停修改。'; notify(savedStorageError.value, { kind: 'error' }); return; }
    const existing = current.some(item => item.id === album.id);
    const next = existing ? current.filter(item => item.id !== album.id) : [...current, album];
    if (!saveLocal('bookworm.saved', next)) { savedStorageError.value = '本地收藏保存失败，原记录未被替换。'; notify(savedStorageError.value, { kind: 'error' }); return; }
    saved.value = next;
    savedStorageError.value = '';
    notify(existing ? '已移出本地书架' : '已加入本地书架，仅保存在此浏览器');
  }

  function remember(album: ListeningAlbum, chapter: ListeningChapter, position: number) {
    const record = { album, chapter, position, updatedAt: Date.now() };
    history.value = [record, ...history.value.filter(item => item.album.id !== album.id)].slice(0, 60);
    try { readLocalLibrary('history'); }
    catch { historyStorageError.value = '本机历史无法读取，当前进度仅留在内存，原存储未覆盖。'; return false; }
    const persisted = saveLocal('bookworm.history', history.value);
    historyStorageError.value = persisted ? '' : '本机历史保存失败，当前进度仅留在内存。';
    return persisted;
  }

  function removeLocalSelection(kind: LocalLibraryKind, selection: readonly LocalLibrarySelection[]) {
    if (!selection.length || new Set(selection.map(item => item.key)).size !== selection.length) return false;
    let current: (ListeningAlbum | ListeningHistory)[];
    try { current = readLocalLibrary(kind); }
    catch { reloadLocal(kind); notify('本地记录无法读取，未执行移除。', { kind: 'error' }); return false; }
    const choices = new Map(current.map(item => { const choice = localLibraryChoice(kind, item); return [choice.key, choice.fingerprint]; }));
    if (selection.some(item => choices.get(item.key) !== item.fingerprint)) {
      reloadLocal(kind);
      notify('所选记录已发生变化，请重新选择后确认；本次未移除。');
      return false;
    }
    const keys = new Set(selection.map(item => item.key));
    const next = current.filter(item => !keys.has(localLibraryChoice(kind, item).key));
    if (!saveLocal(`bookworm.${kind}`, next)) {
      const message = '本地存储写入失败，未更新列表或执行移除。';
      if (kind === 'saved') savedStorageError.value = message; else historyStorageError.value = message;
      notify(message, { kind: 'error' }); return false;
    }
    if (kind === 'saved') { saved.value = next as ListeningAlbum[]; savedStorageError.value = ''; }
    else { history.value = next as ListeningHistory[]; historyStorageError.value = ''; }
    notify(`已移除 ${selection.length} 项${kind === 'saved' ? '本地收藏' : '本机历史'}，云端记录未改动。`);
    return true;
  }
  function storageChanged(event: StorageEvent) {
    if (event.storageArea !== localStorage) return;
    if (event.key === null || event.key === 'bookworm.saved') reloadLocal('saved');
    if (event.key === null || event.key === 'bookworm.history') reloadLocal('history');
  }
  window.addEventListener('storage', storageChanged);
  onScopeDispose(() => { window.removeEventListener('storage', storageChanged); clearTimeout(noticeTimer); });

  return { saved, history, savedWithHistory, savedWithoutHistory, historyInSaved, historyOutsideSaved,
    savedStorageError, historyStorageError, reloadLocal, removeLocalSelection,
    notice, noticeKind, noticeTraceId, loginOpen, notify, toggleSaved, remember };
});
