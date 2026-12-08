<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import AlbumHeroBackdrop from './AlbumHeroBackdrop.vue';
import { resolveMediaUrl } from '../utils/media';

const props = defineProps<{ url?: string | null; type?: string | null; albumId?: string | number; cover?: string }>();
const source = computed(() => props.url ? resolveMediaUrl(props.url) : '');
const failed = ref(false);
const ready = ref(false);
const reduced = ref(matchMedia('(prefers-reduced-motion: reduce)').matches);
const video = ref<HTMLVideoElement>();
const visible = ref(!document.hidden);
const motion = matchMedia('(prefers-reduced-motion: reduce)');
let disposed = false;
let mediaRevision = 0;
async function syncPlayback() {
  const media = video.value;
  const revision = mediaRevision;
  if (!media) return;
  if (reduced.value || !visible.value || failed.value) { media.pause(); return; }
  try { await media.play(); }
  catch { if (!disposed && revision === mediaRevision && media === video.value && visible.value && !reduced.value) { failed.value = true; ready.value = false; } }
}
function loaded() { ready.value = true; if (props.type === 'video') void syncPlayback(); }
function fail() { failed.value = true; ready.value = false; video.value?.pause(); }
function visibility() { visible.value = !document.hidden; void syncPlayback(); }
function motionChanged() { reduced.value = motion.matches; if (reduced.value) video.value?.pause(); }
watch([source, () => props.type], () => { mediaRevision++; video.value?.pause(); failed.value = false; ready.value = false; });
onMounted(() => { document.addEventListener('visibilitychange', visibility); motion.addEventListener('change', motionChanged); });
onBeforeUnmount(() => { disposed = true; document.removeEventListener('visibilitychange', visibility); motion.removeEventListener('change', motionChanged); if (video.value) { video.value.pause(); video.value.removeAttribute('src'); video.value.load(); } });
</script>

<template>
  <div class="media-hero-backdrop" aria-hidden="true">
    <AlbumHeroBackdrop :album-id="albumId || 'default'" :cover="cover" />
    <template v-if="source && !failed">
      <video v-if="type === 'video' && !reduced" :key="source" ref="video" class="hero-media" :class="{ ready }" :src="source" :autoplay="visible && !reduced" muted loop playsinline preload="metadata" tabindex="-1" disablepictureinpicture @loadeddata="loaded" @error="fail"></video>
      <img v-else-if="type === 'image'" :key="source" class="hero-media" :class="{ ready }" :src="source" alt="" decoding="async" @load="loaded" @error="fail" />
    </template>
    <div v-if="ready && !failed && !(type === 'video' && reduced)" class="hero-reading-scrim"></div>
  </div>
</template>

<style scoped>
.media-hero-backdrop{position:absolute;inset:0;z-index:0;overflow:hidden;border-radius:inherit;pointer-events:none;background:linear-gradient(145deg,#1f1f1f,#121212)}.hero-media{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity 240ms var(--ease-spotify)}.hero-media.ready{opacity:1}.hero-reading-scrim{position:absolute;inset:0;background:linear-gradient(180deg,rgba(18,18,18,.22) 0%,rgba(18,18,18,.58) 62%,#121212 100%)}@media(prefers-reduced-motion:reduce){.hero-media{transition:none}}
</style>
