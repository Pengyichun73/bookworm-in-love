import { computed, nextTick, onScopeDispose, ref, watch } from 'vue';
import { useVisualPreferencesStore } from '../stores/visualPreferences';
import { defaultCoverTheme, extractCoverTheme, isThemeColor, themeFromHex, type CoverTheme } from '../utils/coverTheme';

export interface AlbumPalette {
  base: string;
  accent: string;
  edge: string;
  themeColor: string;
  stickyColor: string;
  isFallback: boolean;
}

function paletteFromTheme(theme: CoverTheme, isFallback = false): AlbumPalette {
  return { base: theme.stickyColor, accent: theme.themeColor, edge: theme.stickyColor, ...theme, isFallback };
}
const defaultPalette = paletteFromTheme(defaultCoverTheme, true);
const paletteCache = new Map<string, AlbumPalette>();
const pendingPalettes = new Map<string, Promise<AlbumPalette>>();
const missingPalettes = new Map<string, number>();

async function storedPalette(cover: string): Promise<AlbumPalette | undefined> {
  try {
    const url = new URL(cover, location.href);
    if (url.origin !== location.origin || !/^\/media\/tingshu\/[a-f0-9]{32}\.(png|jpe?g|webp|gif)$/i.test(url.pathname)) return;
    const missingUntil = missingPalettes.get(cover);
    if (missingUntil && missingUntil > Date.now()) return;
    if (missingUntil) missingPalettes.delete(cover);
    url.pathname += '.palette.json';
    const response = await fetch(url, { signal: AbortSignal.timeout(1500) });
    if (!response.ok) {
      if (response.status === 404) missingPalettes.set(cover, Date.now() + 5 * 60 * 1000);
      return;
    }
    missingPalettes.delete(cover);
    const value: unknown = await response.json();
    if (!value || typeof value !== 'object') return;
    const metadata = value as Record<string, unknown>;
    if (metadata.version === 2 && isThemeColor(metadata.themeColor) && isThemeColor(metadata.stickyColor)) {
      return paletteFromTheme({ themeColor: metadata.themeColor, stickyColor: metadata.stickyColor });
    }
    if (isThemeColor(metadata.color)) return paletteFromTheme(themeFromHex(metadata.color));
  } catch { return; }
}

function extractPalette(url: string): Promise<AlbumPalette> {
  let expected: string;
  try { expected = new URL(url, location.href).href; }
  catch { return Promise.resolve(defaultPalette); }
  return new Promise(resolve => {
    let settled = false;
    const finish = (result: AlbumPalette) => {
      if (settled) return;
      settled = true;
      clearTimeout(timeout);
      document.removeEventListener('load', loaded, true);
      resolve(result);
    };
    const timeout = setTimeout(() => finish(defaultPalette), 6000);
    const sample = (image: HTMLImageElement) => {
      try {
        const canvas = document.createElement('canvas');
        canvas.width = 36;
        canvas.height = 36;
        const context = canvas.getContext('2d', { willReadFrequently: true });
        if (!context) { finish(defaultPalette); return; }
        context.imageSmoothingEnabled = false;
        context.drawImage(image, 0, 0, 36, 36);
        const theme = extractCoverTheme(context.getImageData(0, 0, 36, 36).data);
        finish(theme ? paletteFromTheme(theme) : defaultPalette);
      } catch { finish(defaultPalette); }
    };
    const loaded = (event: Event) => {
      const image = event.target;
      if (!settled && image instanceof HTMLImageElement && (image.currentSrc || image.src) === expected) sample(image);
    };
    document.addEventListener('load', loaded, true);
    void nextTick(() => {
      const image = [...document.images].find(item => (item.currentSrc || item.src) === expected && item.complete && item.naturalWidth > 0);
      if (image && !settled) sample(image);
    });
  });
}

function requestPalette(cover: string): Promise<AlbumPalette> {
  const cached = paletteCache.get(cover);
  if (cached) return Promise.resolve(cached);
  const pending = pendingPalettes.get(cover);
  if (pending) return pending;
  const request = storedPalette(cover).then(stored => stored ?? extractPalette(cover)).then(result => {
    if (!result.isFallback) {
      if (paletteCache.size >= 64) paletteCache.delete(paletteCache.keys().next().value!);
      paletteCache.set(cover, result);
    }
    return result;
  }).finally(() => pendingPalettes.delete(cover));
  pendingPalettes.set(cover, request);
  return request;
}

export function useAlbumPalette(getAlbumId: () => string | number | undefined, getCover: () => string | undefined,
  getTheme: () => { themeColor?: string | null; stickyColor?: string | null } | undefined = () => undefined) {
  const visual = useVisualPreferencesStore();
  const palette = ref<AlbumPalette>(defaultPalette);
  let generation = 0;
  watch([getAlbumId, getCover, () => getTheme()?.themeColor, () => getTheme()?.stickyColor], async ([, cover, themeColor, stickyColor]) => {
    const request = ++generation;
    if (isThemeColor(themeColor) && isThemeColor(stickyColor)) {
      palette.value = paletteFromTheme({ themeColor, stickyColor });
      return;
    }
    if (!cover) { palette.value = defaultPalette; return; }
    try {
      const result = await requestPalette(cover);
      if (request === generation) palette.value = result;
    } catch {
      if (request === generation) palette.value = defaultPalette;
    }
  }, { immediate: true });
  onScopeDispose(() => { generation++; });
  return computed(() => visual.values.ambientColorEnabled ? palette.value : {
    base: '#121212', accent: '#121212', edge: '#121212', themeColor: '#121212', stickyColor: '#121212', isFallback: false,
  });
}
