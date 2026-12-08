import { defineStore } from 'pinia';
import { ref } from 'vue';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';

export interface PreviewEntry { album: ListeningAlbum; chapter: ListeningChapter; intro?: string; avatar?: string }
export const usePreviewReelStore = defineStore('preview-reel', () => {
  const open = ref(false);
  const title = ref('');
  const entries = ref<PreviewEntry[]>([]);
  const album = ref<ListeningAlbum | null>(null);
  const version = ref(0);
  function showAlbum(value: ListeningAlbum) { album.value = value; entries.value = []; title.value = value.title; version.value++; open.value = true; }
  function showCollection(name: string, values: PreviewEntry[]) { album.value = null; entries.value = values; title.value = name; version.value++; open.value = true; }
  function close() { open.value = false; version.value++; }
  return { open, title, entries, album, version, showAlbum, showCollection, close };
});
