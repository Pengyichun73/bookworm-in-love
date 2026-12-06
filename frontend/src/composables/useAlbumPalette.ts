import { nextTick, onScopeDispose, ref, watch } from 'vue';

export interface AlbumPalette {
  base: string;
  accent: string;
  edge: string;
  isFallback: boolean;
}

const defaultPalette: AlbumPalette = { base: 'hsl(216, 14%, 11%)', accent: 'hsl(214, 18%, 24%)', edge: 'hsl(218, 16%, 16%)', isFallback: true };
const paletteCache = new Map<string, AlbumPalette>();
const pendingPalettes = new Map<string, Promise<AlbumPalette>>();

function rgbToHsl(red: number, green: number, blue: number): [number, number] {
  const channels = [red / 255, green / 255, blue / 255];
  const maximum = Math.max(...channels);
  const minimum = Math.min(...channels);
  const difference = maximum - minimum;
  if (!difference) return [0, 0];
  const lightness = (maximum + minimum) / 2;
  const saturation = difference / (lightness > .5 ? 2 - maximum - minimum : maximum + minimum);
  let hue = maximum === channels[0] ? (channels[1]! - channels[2]!) / difference + (channels[1]! < channels[2]! ? 6 : 0)
    : maximum === channels[1] ? (channels[2]! - channels[0]!) / difference + 2
      : (channels[0]! - channels[1]!) / difference + 4;
  hue *= 60;
  return [Math.round(hue), Math.round(saturation * 100)];
}

async function storedPalette(cover: string): Promise<AlbumPalette | undefined> {
  try {
    const url = new URL(cover, location.href);
    if (url.origin !== location.origin || !/^\/media\/tingshu\/[a-f0-9]{32}\.(png|jpe?g|webp|gif)$/i.test(url.pathname)) return;
    url.pathname += '.palette.json';
    const response = await fetch(url, { signal: AbortSignal.timeout(1500) });
    if (!response.ok) return;
    const value: unknown = await response.json();
    const hex = (value as { color?: unknown })?.color;
    if (typeof hex !== 'string' || !/^#[a-f0-9]{6}$/i.test(hex)) return;
    const [hue, saturation] = rgbToHsl(parseInt(hex.slice(1, 3), 16), parseInt(hex.slice(3, 5), 16), parseInt(hex.slice(5, 7), 16));
    const muted = Math.min(saturation * .65, 40);
    return { base: `hsl(${hue}, ${Math.round(muted * .78)}%, 11%)`, accent: `hsl(${hue}, ${Math.round(muted * 1.15)}%, 25%)`, edge: `hsl(${(hue + 12) % 360}, ${Math.round(muted * .85)}%, 16%)`, isFallback: false };
  } catch { return; }
}

function extractPalette(url: string): Promise<AlbumPalette> {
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
        canvas.width = 16;
        canvas.height = 16;
        const context = canvas.getContext('2d', { willReadFrequently: true });
        if (!context) { finish(defaultPalette); return; }
        context.drawImage(image, 0, 0, 16, 16);
        const pixels = context.getImageData(0, 0, 16, 16).data;
        let redSum = 0;
        let greenSum = 0;
        let blueSum = 0;
        let weightSum = 0;
        for (let offset = 0; offset < pixels.length; offset += 4) {
          if (pixels[offset + 3]! < 128) continue;
          const red = pixels[offset]!;
          const green = pixels[offset + 1]!;
          const blue = pixels[offset + 2]!;
          const weight = 1 + (Math.max(red, green, blue) - Math.min(red, green, blue)) / 102;
          redSum += red * weight;
          greenSum += green * weight;
          blueSum += blue * weight;
          weightSum += weight;
        }
        if (!weightSum) { finish(defaultPalette); return; }
        const [hue, saturation] = rgbToHsl(redSum / weightSum, greenSum / weightSum, blueSum / weightSum);
        const muted = Math.min(saturation * .65, 40);
        finish({ base: `hsl(${hue}, ${Math.round(muted * .78)}%, 11%)`, accent: `hsl(${hue}, ${Math.round(muted * 1.15)}%, 25%)`, edge: `hsl(${(hue + 12) % 360}, ${Math.round(muted * .85)}%, 16%)`, isFallback: false });
      } catch { finish(defaultPalette); }
    };
    const expected = new URL(url, location.href).href;
    const loaded = (event: Event) => {
      const image = event.target;
      if (image instanceof HTMLImageElement && (image.currentSrc || image.src) === expected) sample(image);
    };
    document.addEventListener('load', loaded, true);
    void nextTick(() => {
      const image = [...document.images].find(item => (item.currentSrc || item.src) === expected && item.complete && item.naturalWidth > 0);
      if (image && !settled) sample(image);
    });
  });
}

function requestPalette(key: string, cover: string): Promise<AlbumPalette> {
  const cached = paletteCache.get(key);
  if (cached) return Promise.resolve(cached);
  const pending = pendingPalettes.get(key);
  if (pending) return pending;
  const extraction = extractPalette(cover);
  const request = Promise.any([
    storedPalette(cover).then(stored => { if (!stored) throw new Error('No stored palette'); return stored; }),
    extraction.then(sampled => { if (sampled.isFallback) throw new Error('No sampled palette'); return sampled; }),
  ]).catch(() => defaultPalette).then(result => {
    if (!result.isFallback) {
      if (paletteCache.size >= 64) paletteCache.delete(paletteCache.keys().next().value!);
      paletteCache.set(key, result);
    }
    return result;
  }).finally(() => pendingPalettes.delete(key));
  pendingPalettes.set(key, request);
  return request;
}

export function useAlbumPalette(getAlbumId: () => string | number | undefined, getCover: () => string | undefined) {
  const palette = ref<AlbumPalette>(defaultPalette);
  let generation = 0;
  watch([getAlbumId, getCover], async ([albumId, cover]) => {
    const request = ++generation;
    palette.value = defaultPalette;
    if (!cover) return;
    const result = await requestPalette(JSON.stringify([albumId ?? '', cover]), cover);
    if (request === generation) palette.value = result;
  }, { immediate: true });
  onScopeDispose(() => { generation++; });
  return palette;
}
