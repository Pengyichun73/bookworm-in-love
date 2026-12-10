<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

const props = defineProps<{ source: string; type: 'video' | 'image'; poster: string; loopMode: string; active: boolean; videoEnabled: boolean }>();
const emit = defineEmits<{ ready: []; failed: [] }>();
const video = ref<HTMLVideoElement>();
const root = ref<HTMLElement>();
const inView = ref(true);
const imageReady = ref(false);
const videoReady = ref(false);
const videoFailed = ref(false);
const posterFailed = ref(false);
const hidden = ref(document.hidden);
const imageSource = computed(() => props.type === 'image' ? props.source : props.poster);
let disposed = false;
let announced = false;
let timeout: ReturnType<typeof setTimeout> | undefined;
let playRevision = 0;
let observer: IntersectionObserver | undefined;
function announce() { if (!disposed && !announced) { announced = true; emit('ready'); } }
async function imageLoaded(event: Event) {
  const image = event.target as HTMLImageElement;
  try {
    await image.decode();
    if (disposed) return;
    imageReady.value = true; announce();
    if (props.type === 'image' || videoFailed.value) clearTimeout(timeout);
  } catch { imageFailed(); }
}
function imageFailed() {
  posterFailed.value = true;
  if (!disposed && (props.type === 'image' || videoFailed.value)) { clearTimeout(timeout); emit('failed'); }
}
async function syncPlayback() {
  const media = video.value;
  const request = ++playRevision;
  if (!media) return;
  if (!props.active || hidden.value || !inView.value || !props.videoEnabled || videoFailed.value) { media.pause(); return; }
  try { await media.play(); }
  catch {
    if (!disposed && request === playRevision && props.active && !hidden.value && inView.value && props.videoEnabled) failVideo();
  }
}
function canPlay() { if (disposed) return; videoReady.value = true; clearTimeout(timeout); announce(); void syncPlayback(); }
function releaseVideo() { const media = video.value; if (media) { media.pause(); media.removeAttribute('src'); media.load(); } }
function failVideo() {
  if (disposed || videoFailed.value) return;
  videoFailed.value = true; videoReady.value = false; playRevision++; releaseVideo();
  if (imageReady.value) clearTimeout(timeout);
  else if (!props.poster || posterFailed.value) { clearTimeout(timeout); emit('failed'); }
  else { clearTimeout(timeout); timeout = setTimeout(() => { if (!disposed && !imageReady.value) emit('failed'); }, 15000); }
}
function visibility() { hidden.value = document.hidden; void syncPlayback(); }
watch([() => props.active, () => props.videoEnabled], () => { void syncPlayback(); });
onMounted(() => {
  document.addEventListener('visibilitychange', visibility);
  if (root.value && typeof IntersectionObserver !== 'undefined') {
    observer = new IntersectionObserver(entries => { inView.value = entries.some(entry => entry.isIntersecting); void syncPlayback(); });
    observer.observe(root.value);
  }
  timeout = setTimeout(() => {
    if (props.type === 'video') { failVideo(); if (!imageReady.value && !disposed) emit('failed'); }
    else if (!imageReady.value && !disposed) emit('failed');
  }, 15000);
});
onBeforeUnmount(() => { disposed = true; playRevision++; clearTimeout(timeout); observer?.disconnect(); document.removeEventListener('visibilitychange', visibility); releaseVideo(); });
</script>

<template>
  <div ref="root" class="hero-media-layer" :class="{ rebound: loopMode === 'rebound', moving: active && !hidden && inView && videoEnabled }">
    <img v-if="imageSource" class="hero-media-image" :class="{ ready: imageReady }" :src="imageSource" alt="" decoding="async" @load="imageLoaded" @error="imageFailed" />
    <video v-if="type === 'video' && !videoFailed" ref="video" class="hero-media-video" :class="{ ready: videoReady }" :src="source" muted loop playsinline preload="auto" tabindex="-1" disablepictureinpicture @canplay="canPlay" @error="failVideo"></video>
  </div>
</template>

<style scoped>
.hero-media-layer{position:absolute;inset:0;overflow:hidden}.hero-media-image,.hero-media-video{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity 200ms ease}.ready{opacity:1}.rebound{animation:hero-rebound 12s ease-in-out infinite alternate paused;transform-origin:50% 50%}.rebound.moving{animation-play-state:running}@keyframes hero-rebound{from{transform:scale(1.02) translate3d(0,-.3%,0)}to{transform:scale(1.055) translate3d(0,.3%,0)}}@media(prefers-reduced-motion:reduce){.hero-media-layer{animation:none}.hero-media-image,.hero-media-video{transition:none}}
</style>
