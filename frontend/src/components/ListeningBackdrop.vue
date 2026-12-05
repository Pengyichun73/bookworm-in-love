<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { listeningScenes, type ListeningScene } from '../stores/appearance';
import { useAlbumPalette } from '../composables/useAlbumPalette';

const props = withDefaults(defineProps<{ scene: ListeningScene; cover?: string; motion?: boolean; active?: boolean; lyrics?: boolean }>(), { cover: '', motion: true, active: true, lyrics: false });
const palette = useAlbumPalette(() => undefined, () => props.cover);
const hidden = ref(document.hidden);
const running = computed(() => props.motion && props.active && !hidden.value);
const styleVars = computed(() => {
  const fallback = listeningScenes.find(scene => scene.id === props.scene)!.color;
  return { '--atm-base': palette.value.base, '--atm-accent': palette.value.isFallback ? fallback : palette.value.accent, '--atm-edge': palette.value.isFallback ? `color-mix(in srgb, ${fallback}, #101218 40%)` : palette.value.edge };
});
function visibility() { hidden.value = document.hidden; }
onMounted(() => document.addEventListener('visibilitychange', visibility));
onBeforeUnmount(() => document.removeEventListener('visibilitychange', visibility));
</script>

<template>
  <div class="listening-backdrop" :class="{ 'is-running': running, 'for-lyrics': lyrics, 'motion-disabled': !motion }" :style="styleVars" aria-hidden="true">
    <Transition name="ambience-fade">
      <div :key="scene" class="ambience-scene" :class="`scene-${scene}`">
        <template v-if="scene === 'gallery-mat'">
          <div class="gallery-beam"></div>
          <div class="gallery-floor"></div>
          <div class="ambience-grain"></div>
        </template>
        <template v-else-if="scene === 'fluted-glass'">
          <div class="fluted-light"></div>
          <div class="fluted-ribs"></div>
          <div class="fluted-vignette"></div>
        </template>
        <template v-else-if="scene === 'velvet-drift'">
          <div class="velvet-first"></div>
          <div class="velvet-second"></div>
          <div class="ambience-grain"></div>
        </template>
        <template v-else>
          <div class="nocturne-halo"></div>
          <div class="nocturne-vignette"></div>
          <div class="ambience-grain film-grain"></div>
        </template>
      </div>
    </Transition>
    <div class="ambience-reading-guard"></div>
  </div>
</template>

<style scoped>
.listening-backdrop{position:absolute;inset:0;z-index:0;overflow:hidden;pointer-events:none;border-radius:inherit;contain:paint;background:#0e1014}
.ambience-scene{position:absolute;inset:0;overflow:hidden}
.scene-gallery-mat{background:color-mix(in srgb,var(--atm-base) 76%,#0b0c10)}
.gallery-beam{position:absolute;inset:-18%;background:conic-gradient(from 122deg at 16% 0%,transparent,color-mix(in srgb,var(--atm-accent) 44%,#ffffff14) 24deg,color-mix(in srgb,var(--atm-edge) 26%,transparent) 52deg,transparent 86deg);transform-origin:16% 0%;opacity:.86;animation:gallery-breathe 26s ease-in-out infinite alternate paused}
.gallery-floor{position:absolute;inset:0;background:linear-gradient(180deg,#080a0e0d,#080a0e57 68%,#06070ab8)}
.scene-fluted-glass{background:color-mix(in srgb,var(--atm-base) 82%,#0a0c10)}
.fluted-light{position:absolute;inset:-15% -25%;background:radial-gradient(36% 72% at 28% 36%,color-mix(in srgb,var(--atm-accent) 62%,transparent),transparent 74%),radial-gradient(42% 68% at 74% 62%,color-mix(in srgb,var(--atm-edge) 58%,transparent),transparent 76%);animation:fluted-pan 32s ease-in-out infinite alternate paused}
.fluted-ribs{position:absolute;inset:0;background:repeating-linear-gradient(90deg,#ffffff08 0 1px,#00000024 1px 10px,#ffffff04 18px,transparent 24px);mask-image:linear-gradient(90deg,#000000f2,#00000052 36%,#00000052 64%,#000000f2)}
.fluted-vignette{position:absolute;inset:0;background:radial-gradient(80% 70% at 50% 45%,transparent 35%,#06080ca6)}
.scene-velvet-drift{background:color-mix(in srgb,var(--atm-base) 86%,#090a0e)}
.velvet-first,.velvet-second{position:absolute;inset:-24%;animation:velvet-first-drift 30s ease-in-out infinite alternate paused}
.velvet-first{background:linear-gradient(132deg,transparent 18%,color-mix(in srgb,var(--atm-accent) 46%,transparent) 44%,color-mix(in srgb,var(--atm-edge) 20%,transparent) 58%,transparent 76%)}
.velvet-second{background:linear-gradient(-38deg,transparent 24%,color-mix(in srgb,var(--atm-edge) 48%,transparent) 52%,transparent 78%);opacity:.72;animation-name:velvet-second-drift;animation-duration:36s}
.scene-nocturne-grain{background:#0d0e12}
.nocturne-halo{position:absolute;inset:-10%;background:radial-gradient(48% 54% at 14% 82%,color-mix(in srgb,var(--atm-accent) 32%,transparent),transparent 75%),radial-gradient(44% 50% at 88% 18%,color-mix(in srgb,var(--atm-edge) 34%,transparent),transparent 75%);animation:nocturne-pulse 24s ease-in-out infinite alternate paused}
.nocturne-vignette{position:absolute;inset:0;background:radial-gradient(74% 68% at 50% 48%,#0d0e121f,#08090cc2)}
.ambience-grain{position:absolute;inset:0;opacity:.038;background-image:url("data:image/svg+xml,%3Csvg viewBox='0 0 160 160' xmlns='http://www.w3.org/2000/svg'%3E%3Cfilter id='grain'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='.8' numOctaves='3' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='100%25' height='100%25' filter='url(%23grain)'/%3E%3C/svg%3E");mix-blend-mode:overlay}
.film-grain{opacity:.068}
.ambience-reading-guard{position:absolute;inset:0;background:radial-gradient(75% 75% at 50% 50%,#090a0e5c,#090a0e24);opacity:0;transition:opacity .4s ease}
.for-lyrics .ambience-reading-guard{opacity:1}
.is-running .gallery-beam,.is-running .fluted-light,.is-running .velvet-first,.is-running .velvet-second,.is-running .nocturne-halo{animation-play-state:running}
.ambience-fade-enter-active,.ambience-fade-leave-active{transition:opacity .65s ease}
.ambience-fade-enter-from,.ambience-fade-leave-to{opacity:0}
.motion-disabled *{transition:none!important}
@keyframes gallery-breathe{from{transform:rotate(-1.5deg) scale(1);opacity:.78}to{transform:rotate(2.1deg) scale(1.04);opacity:.94}}
@keyframes fluted-pan{from{transform:translate3d(-4%,0,0)}to{transform:translate3d(4%,-2%,0)}}
@keyframes velvet-first-drift{from{transform:translate3d(-3%,-2%,0) rotate(-1deg)}to{transform:translate3d(3%,2%,0) rotate(1.5deg)}}
@keyframes velvet-second-drift{from{transform:translate3d(2%,2%,0)}to{transform:translate3d(-3%,-2%,0)}}
@keyframes nocturne-pulse{from{opacity:.72;transform:scale(1)}to{opacity:.96;transform:scale(1.03)}}
@media(prefers-reduced-motion:reduce){.listening-backdrop *{animation:none!important;transition:none!important}}
</style>
