<script setup lang="ts">
import { computed } from 'vue';
import { useAlbumPalette } from '../composables/useAlbumPalette';

const props = defineProps<{ albumId: string | number; cover?: string; themeColor?: string | null; stickyColor?: string | null }>();
const palette = useAlbumPalette(() => props.albumId, () => props.cover, () => props);
const styleVars = computed(() => ({ '--album-base': palette.value.base, '--album-accent': palette.value.accent, '--album-edge': palette.value.edge }));
</script>

<template>
  <div class="album-hero-backdrop" :style="styleVars" aria-hidden="true">
    <div class="album-hero-light"></div>
    <div class="album-hero-grain"></div>
    <div class="album-hero-scrim"></div>
  </div>
</template>

<style scoped>
.album-hero-backdrop{position:absolute;inset:0;z-index:0;pointer-events:none;border-radius:inherit;overflow:hidden;background-color:var(--album-accent,#2a3e4a);transition:background-color 750ms cubic-bezier(.3,0,.2,1)}
.album-hero-light{position:absolute;inset:0;background:radial-gradient(62% 85% at 18% 12%,color-mix(in srgb,var(--album-accent,#2a3e4a) 44%,transparent),transparent 70%),linear-gradient(180deg,rgba(18,18,18,.08),rgba(18,18,18,.66) 68%,#121212);transition:opacity 600ms var(--ease-standard)}
.album-hero-grain{position:absolute;inset:0;opacity:.04;background-image:url("data:image/svg+xml,%3Csvg viewBox='0 0 160 160' xmlns='http://www.w3.org/2000/svg'%3E%3Cfilter id='grain'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='.85' numOctaves='3' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='100%25' height='100%25' filter='url(%23grain)'/%3E%3C/svg%3E");mix-blend-mode:overlay}
.album-hero-scrim{position:absolute;inset:0;background:linear-gradient(180deg,#0009,#0000 360px),linear-gradient(180deg,transparent,#121212)}
@media(prefers-reduced-motion:reduce){.album-hero-backdrop,.album-hero-light{transition:none}}
</style>
