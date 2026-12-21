<script setup lang="ts">
import { computed, onMounted, onScopeDispose, ref } from 'vue';
import type { PhotoSoundscape } from '../data/soundscapes';
import { useImageReveal } from '../composables/useImageReveal';
import { useListeningMotion } from '../composables/useListeningMotion';
import { useDeferredImage } from '../composables/useDeferredImage';

const props = withDefaults(defineProps<{ scene: PhotoSoundscape; active?: boolean; motion?: boolean; priority?: boolean; reading?: boolean }>(), { active: false, motion: true, priority: false, reading: false });
const root = ref<HTMLElement>();
const { requested } = useDeferredImage(root, () => props.priority);
const visible = ref(false);
const connection = (navigator as Navigator & { connection?: { saveData?: boolean } }).connection;
const saveData = Boolean(connection?.saveData);
const { image, ready, failed, reveal, fail } = useImageReveal(() => props.scene.image);
const { running } = useListeningMotion(() => props.active && visible.value && ready.value && !saveData, () => props.motion);
const style = computed(() => ({ '--scene-color': props.scene.color, '--scene-position': props.scene.position }));
let observer: IntersectionObserver | undefined;
onMounted(() => {
  if (!root.value) return;
  if (!('IntersectionObserver' in window)) { visible.value = true; return; }
  observer = new IntersectionObserver(entries => { visible.value = entries[0]?.isIntersecting ?? false; });
  observer.observe(root.value);
});
onScopeDispose(() => observer?.disconnect());
</script>

<template>
  <div ref="root" class="atmosphere-image" :class="{ 'is-running': running, 'is-reading': reading, 'is-ready': ready }" :style="style" aria-hidden="true">
    <img v-if="requested && !failed && !saveData" :key="scene.image" ref="image" :src="scene.image" alt="" :loading="priority ? 'eager' : 'lazy'" :fetchpriority="priority ? 'high' : 'low'" decoding="async" width="1672" height="941" draggable="false" @load="reveal" @error="fail" />
    <div class="atmosphere-image-scrim"></div>
  </div>
</template>

<style scoped>
.atmosphere-image{position:absolute;inset:0;overflow:hidden;pointer-events:none;border-radius:inherit;contain:paint;background:linear-gradient(120deg,#111b20,color-mix(in srgb,var(--scene-color) 65%,#111))}
.atmosphere-image img{position:absolute;inset:-3%;width:106%;height:106%;max-width:none;object-fit:cover;object-position:var(--scene-position);opacity:0;transition:opacity 480ms ease;animation:scene-film-drift 36s ease-in-out infinite alternate paused}
.atmosphere-image.is-ready img{opacity:.88}.atmosphere-image.is-running img{animation-play-state:running}
.atmosphere-image-scrim{position:absolute;inset:0;background:linear-gradient(90deg,#080e13b8,#080e1338 65%,#080e130d),linear-gradient(0deg,#101315a6,transparent 65%)}
.is-reading .atmosphere-image-scrim{background:linear-gradient(90deg,#080e13c9,#080e1380),linear-gradient(0deg,#080e13aa,transparent)}
@keyframes scene-film-drift{from{transform:translate3d(-.6%,.2%,0) scale(1)}to{transform:translate3d(.6%,-.2%,0) scale(1.025)}}
@media(prefers-reduced-motion:reduce){.atmosphere-image img{animation:none;transition:none}}
</style>
