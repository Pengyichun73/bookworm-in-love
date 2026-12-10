import { computed, onScopeDispose, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import { useAlbumPalette } from './useAlbumPalette';
import { useVisualPreferencesStore } from '../stores/visualPreferences';

export function usePlaybackVisual() {
  const player = usePlayerStore();
  const preferences = useVisualPreferencesStore();
  const cover = computed(() => player.chapter?.coverUrl || player.album?.cover);
  const palette = useAlbumPalette(() => player.album?.id, () => cover.value, () => player.chapter);
  const visual = computed(() => {
    const suppressVideo = player.chapter?.canvasType === 'video'
      && (!preferences.values.canvasEnabled || preferences.effectiveReducedMotion);
    return {
      themeColor: palette.value.themeColor,
      stickyColor: palette.value.stickyColor,
      canvasUrl: suppressVideo ? null : player.chapter?.canvasUrl ?? null,
      canvasType: suppressVideo ? 'none' : player.chapter?.canvasType ?? 'none',
      canvasPosterUrl: suppressVideo ? null : player.chapter?.canvasPosterUrl ?? null,
      canvasLoopMode: suppressVideo ? null : player.chapter?.canvasLoopMode ?? null,
    };
  });
  watch(palette, value => {
    document.documentElement.style.setProperty('--playback-theme-color', value.themeColor);
    document.documentElement.style.setProperty('--playback-sticky-color', value.stickyColor);
  }, { immediate: true });
  onScopeDispose(() => {
    document.documentElement.style.removeProperty('--playback-theme-color');
    document.documentElement.style.removeProperty('--playback-sticky-color');
  });
  return visual;
}
