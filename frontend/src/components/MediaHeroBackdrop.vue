<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import AlbumHeroBackdrop from './AlbumHeroBackdrop.vue';
import HeroMediaLayer from './HeroMediaLayer.vue';
import { resolveMediaUrl } from '../utils/media';
import { useVisualPreferencesStore } from '../stores/visualPreferences';

const props = withDefaults(defineProps<{
  url?: string | null; type?: string | null; poster?: string | null; loopMode?: string | null;
  albumId?: string | number; cover?: string; themeColor?: string | null; stickyColor?: string | null;
  active?: boolean; identity?: string | number; pending?: boolean;
}>(), { active: true });
const preferences = useVisualPreferencesStore();
interface Layer { id: number; source: string; type: 'video' | 'image'; poster: string; loop: string; shown: boolean }
const layers = ref<Layer[]>([]);
const reduced = computed(() => preferences.effectiveReducedMotion);
const videoEnabled = computed(() => preferences.values.canvasEnabled && !reduced.value);
let generation = 0;
let retirement: ReturnType<typeof setTimeout> | undefined;
let frame = 0;
function retire() {
  clearTimeout(retirement);
  retirement = setTimeout(() => { layers.value = layers.value.filter(layer => layer.shown); }, reduced.value ? 0 : 550);
}
function prepare() {
  const id = ++generation;
  clearTimeout(retirement); cancelAnimationFrame(frame);
  const old = layers.value.find(layer => layer.shown);
  if (props.pending && videoEnabled.value) { layers.value = old ? [old] : []; return; }
  const source = props.url ? resolveMediaUrl(props.url) : '';
  const type = props.type;
  if (!source || (type !== 'image' && type !== 'video') || type === 'video' && !videoEnabled.value) {
    layers.value = old ? [{ ...old, shown: false }] : [];
    retire();
    return;
  }
  layers.value = [...(old ? [old] : []), {
    id, source, type, poster: props.poster ? resolveMediaUrl(props.poster) : '',
    loop: props.loopMode === 'rebound' ? 'rebound' : props.loopMode === 'hardcut' ? 'hardcut' : 'continuous', shown: false,
  }];
}
function ready(id: number) {
  if (id !== generation) return;
  cancelAnimationFrame(frame);
  frame = requestAnimationFrame(() => {
    if (id !== generation) return;
    layers.value = layers.value.map(layer => ({ ...layer, shown: layer.id === id }));
    retire();
  });
}
function failed(id: number) {
  if (id !== generation) return;
  cancelAnimationFrame(frame);
  layers.value = layers.value.filter(layer => layer.id !== id).map(layer => ({ ...layer, shown: false }));
  retire();
}
watch([() => props.url, () => props.type, () => props.poster, () => props.loopMode, () => props.identity, () => props.pending, videoEnabled], prepare, { immediate: true });
onBeforeUnmount(() => { generation++; clearTimeout(retirement); cancelAnimationFrame(frame); });
</script>

<template>
  <div class="media-hero-backdrop" aria-hidden="true">
    <AlbumHeroBackdrop :album-id="albumId || 'default'" :cover="cover" :theme-color="themeColor" :sticky-color="stickyColor" />
    <div v-for="layer in layers" :key="layer.id" class="hero-slot" :class="{ shown: layer.shown }">
      <HeroMediaLayer :source="layer.source" :type="layer.type" :poster="layer.poster" :loop-mode="layer.loop" :active="active && layer.id === generation" :video-enabled="videoEnabled" @ready="ready(layer.id)" @failed="failed(layer.id)" />
    </div>
    <div class="hero-reading-scrim"></div>
  </div>
</template>

<style scoped>
.media-hero-backdrop{position:absolute;inset:0;z-index:0;overflow:hidden;border-radius:inherit;pointer-events:none;background:#121212}.hero-slot{position:absolute;inset:0;opacity:0;transition:opacity 550ms cubic-bezier(.3,0,.2,1)}.hero-slot.shown{opacity:1}.hero-reading-scrim{position:absolute;inset:0;background:linear-gradient(180deg,rgba(18,18,18,.22) 0%,rgba(18,18,18,.58) 62%,#121212 100%)}@media(prefers-reduced-motion:reduce){.hero-slot{transition:none}}
</style>
