import { computed, reactive, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import { readLocal, saveLocal } from '../utils/storage';
import { photoSoundscapes } from '../data/soundscapes';

export const listeningScenes = [
  { id: 'gallery-mat', name: '展陈侧光', caption: '暗墙与定向侧光，为封面留出空间', color: '#46535e' },
  { id: 'fluted-glass', name: '长虹折光', caption: '纵向棱镜折光，缓慢穿过夜色', color: '#3f5d5a' },
  { id: 'velvet-drift', name: '丝绒暗褶', caption: '低饱和斜向柔光，如织物般舒展', color: '#5c4b51' },
  { id: 'nocturne-grain', name: '暗房胶片', caption: '细腻胶片颗粒，留一处安静阅读', color: '#3b4252' },
  { id: 'vinyl-turntable', name: '黑胶唱片', caption: '唱片刻纹与中心封面，转动只随当前收听', color: '#4c554b' },
  { id: 'gallery-frame', name: '装框画廊', caption: '窄框、留白与展墙侧光，静静陈列真实封面', color: '#665b4e' },
  ...photoSoundscapes,
] as const;

export type ListeningScene = typeof listeningScenes[number]['id'];
type AppearancePreference = { mode: 'fixed' | 'random'; scene: ListeningScene; motion: boolean };

const legacySceneMap = new Map<string, ListeningScene>([
  ['artwork', 'gallery-mat'], ['aurora', 'fluted-glass'], ['dusk', 'velvet-drift'], ['ocean', 'nocturne-grain'],
]);

function normalizeScene(value: unknown): ListeningScene {
  if (typeof value === 'string') {
    const current = listeningScenes.find(scene => scene.id === value);
    if (current) return current.id;
    const legacy = legacySceneMap.get(value);
    if (legacy) return legacy;
  }
  return 'gallery-mat';
}

export const useAppearanceStore = defineStore('appearance', () => {
  const saved = readLocal<unknown>('bookworm.appearance', null);
  const stored = saved && typeof saved === 'object' ? saved as Partial<AppearancePreference> : {};
  const mode = ref<'fixed' | 'random'>(stored.mode === 'fixed' ? 'fixed' : 'random');
  const scene = ref<ListeningScene>(normalizeScene(stored.scene));
  const motion = ref(stored.motion !== false);
  const assigned = reactive(new Map<string, ListeningScene>());
  const typographyRaw = readLocal<unknown>('bookworm.typography.v1', {});
  const typographySaved = typographyRaw && typeof typographyRaw === 'object' ? typographyRaw as Record<string, unknown> : {};
  const scales = [.92, 1, 1.08, 1.16];
  const fontScale = ref(scales.includes(Number(typographySaved.scale)) ? Number(typographySaved.scale) : 1);
  const fontPreset = ref(['sans', 'editorial', 'soft'].includes(String(typographySaved.preset)) ? String(typographySaved.preset) : 'sans');
  const textTone = ref(['pure', 'soft-eye', 'crisp-glow'].includes(String(typographySaved.tone)) ? String(typographySaved.tone) : 'pure');
  const headingTracking = ref(Number.isFinite(typographySaved.tracking) ? Math.max(-.05, Math.min(.04, Number(typographySaved.tracking))) : -.03);
  const bodyLeading = ref(Number.isFinite(typographySaved.leading) ? Math.max(1.45, Math.min(1.9, Number(typographySaved.leading))) : 1.65);
  const typographyError = ref('');
  watch([fontScale, fontPreset, textTone, headingTracking, bodyLeading], () => {
    const root = document.documentElement;
    root.dataset.fontPreset = fontPreset.value; root.dataset.textTone = textTone.value;
    root.style.setProperty('--font-scale', String(fontScale.value));
    root.style.setProperty('--heading-tracking', `${headingTracking.value}em`);
    root.style.setProperty('--body-leading', String(bodyLeading.value));
    typographyError.value = saveLocal('bookworm.typography.v1', { scale: fontScale.value, preset: fontPreset.value, tone: textTone.value, tracking: headingTracking.value, leading: bodyLeading.value }) ? '' : '排版已应用，但当前浏览器无法保存偏好。';
  }, { immediate: true, flush: 'sync' });
  function resetTypography() { fontScale.value = 1; fontPreset.value = 'sans'; textTone.value = 'pure'; headingTracking.value = -.03; bodyLeading.value = 1.65; }
  let previous: ListeningScene | undefined;

  watch([mode, scene, motion], () => saveLocal('bookworm.appearance', { mode: mode.value, scene: scene.value, motion: motion.value }), { flush: 'sync' });

  function resolve(trackId: string | number): ListeningScene {
    if (mode.value === 'fixed') return scene.value;
    const key = String(trackId);
    const existing = assigned.get(key);
    if (existing) return existing;
    const candidates = listeningScenes.filter(item => item.id !== previous);
    const selected = candidates[Math.floor(Math.random() * candidates.length)]!.id;
    if (assigned.size >= 64) assigned.delete(assigned.keys().next().value!);
    assigned.set(key, selected);
    previous = selected;
    return selected;
  }

  function select(value: ListeningScene) { scene.value = value; mode.value = 'fixed'; }

  return { mode, scene, motion, resolve, select, fontScale, fontPreset, textTone, headingTracking, bodyLeading, typographyError, resetTypography };
});

export function useListeningScene(trackId: () => string | number) {
  const appearance = useAppearanceStore();
  const resolved = ref<ListeningScene>('gallery-mat');
  watch([trackId, () => appearance.mode, () => appearance.scene], () => {
    resolved.value = appearance.resolve(trackId());
  }, { immediate: true });
  return computed(() => resolved.value);
}
