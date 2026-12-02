import { defineStore } from 'pinia';
import { ref } from 'vue';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { readLocal, saveLocal } from '../utils/storage';

export interface ListeningHistory {
  album: ListeningAlbum;
  chapter: ListeningChapter;
  position: number;
  updatedAt: number;
}

export const useLibraryStore = defineStore('library', () => {
  const saved = ref(readLocal<ListeningAlbum[]>('bookworm.saved', []));
  const history = ref(readLocal<ListeningHistory[]>('bookworm.history', []));
  const notice = ref('');
  const loginOpen = ref(false);
  let noticeTimer: ReturnType<typeof setTimeout> | undefined;

  function notify(message: string) {
    notice.value = message;
    clearTimeout(noticeTimer);
    noticeTimer = setTimeout(() => { notice.value = ''; }, 4200);
  }

  function toggleSaved(album: ListeningAlbum) {
    const existing = saved.value.some(item => item.id === album.id);
    saved.value = existing ? saved.value.filter(item => item.id !== album.id) : [...saved.value, album];
    saveLocal('bookworm.saved', saved.value);
    notify(existing ? '已移出本地书架' : '已加入本地书架，仅保存在此浏览器');
  }

  function remember(album: ListeningAlbum, chapter: ListeningChapter, position: number) {
    const record = { album, chapter, position, updatedAt: Date.now() };
    history.value = [record, ...history.value.filter(item => item.album.id !== album.id)].slice(0, 60);
    saveLocal('bookworm.history', history.value);
  }

  return { saved, history, notice, loginOpen, notify, toggleSaved, remember };
});
