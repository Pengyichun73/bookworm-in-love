import { ref, watch } from 'vue';
import { defineStore } from 'pinia';
import { readLocal, saveLocal } from '../utils/storage';

export const useLyricsDisplayStore = defineStore('lyrics-display', () => {
  const saved = readLocal<unknown>('bookworm.lyrics-display.v1', null);
  const value = saved && typeof saved === 'object' ? saved as Record<string, unknown> : {};
  const size = ref<'small' | 'normal' | 'large'>(value.size === 'small' || value.size === 'large' ? value.size : 'normal');
  const alignment = ref<'left' | 'center'>(value.alignment === 'left' ? 'left' : 'center');
  const showTimes = ref(value.showTimes === true);
  const storageError = ref(false);
  watch([size, alignment, showTimes], () => {
    storageError.value = !saveLocal('bookworm.lyrics-display.v1', { size: size.value, alignment: alignment.value, showTimes: showTimes.value });
  });
  return { size, alignment, showTimes, storageError };
});
