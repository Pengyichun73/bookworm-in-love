<script setup lang="ts">
import { computed } from 'vue';
import { useAlbumPalette } from '../composables/useAlbumPalette';

const props = defineProps<{ albumId: string | number; cover?: string }>();
const palette = useAlbumPalette(() => props.albumId, () => props.cover);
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
.album-hero-backdrop{position:absolute;inset:0;z-index:0;pointer-events:none;border-radius:inherit;overflow:hidden;background:var(--album-base,#14161a)}
.album-hero-light{position:absolute;inset:0;background:radial-gradient(65% 130% at 90% 6%,color-mix(in srgb,var(--album-accent) 72%,transparent),transparent 70%),linear-gradient(122deg,var(--album-base),color-mix(in srgb,var(--album-edge) 75%,var(--album-base)) 55%,var(--album-base))}
.album-hero-grain{position:absolute;inset:0;opacity:.04;background-image:url("data:image/svg+xml,%3Csvg viewBox='0 0 160 160' xmlns='http://www.w3.org/2000/svg'%3E%3Cfilter id='grain'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='.85' numOctaves='3' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='100%25' height='100%25' filter='url(%23grain)'/%3E%3C/svg%3E");mix-blend-mode:overlay}
.album-hero-scrim{position:absolute;inset:0;background:linear-gradient(90deg,#0a0c1085,#0a0c1038 55%,#0a0c101f),linear-gradient(180deg,#0a0c100f,#0a0c1073)}
</style>
