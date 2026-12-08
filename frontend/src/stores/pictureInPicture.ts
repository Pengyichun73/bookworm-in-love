import { defineStore } from 'pinia';
import { ref, watch } from 'vue';
import { readLocal, saveLocal } from '../utils/storage';

interface Preference { autoEnter: boolean; offerDismissed: boolean; artwork: boolean }

export const usePictureInPictureStore = defineStore('picture-in-picture', () => {
  const saved = readLocal<unknown>('bookworm.picture-in-picture', null);
  const preference = saved && typeof saved === 'object' ? saved as Partial<Preference> : {};
  const autoEnter = ref(preference.autoEnter === true);
  const offerDismissed = ref(preference.offerDismissed === true);
  const artwork = ref(preference.artwork !== false);
  const storageError = ref('');
  const autoHandlerAvailable = ref<boolean | null>(null);
  const supported = window.isSecureContext && 'documentPictureInPicture' in window;
  watch([autoEnter, offerDismissed, artwork], () => {
    storageError.value = saveLocal('bookworm.picture-in-picture', {
      autoEnter: autoEnter.value, offerDismissed: offerDismissed.value, artwork: artwork.value,
    }) ? '' : '画中画偏好未能保存，本次选择仅在当前页面生效。';
  }, { flush: 'sync' });
  return { autoEnter, offerDismissed, artwork, supported, autoHandlerAvailable, storageError };
});
