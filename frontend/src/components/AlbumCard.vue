<script setup lang="ts">
import type { ListeningAlbum } from '../data/catalog';
import { demoChapters } from '../data/catalog';
import { usePlayerStore } from '../stores/player';
import { useLibraryStore } from '../stores/library';
import AppIcon from './AppIcon.vue';
import AccessBadge from './AccessBadge.vue';
import { useImageReveal } from '../composables/useImageReveal';
import ContextMenu from './ContextMenu.vue';

const props = defineProps<{ album: ListeningAlbum; compact?: boolean; priority?: boolean }>();
const { image, ready, failed, reveal, fail } = useImageReveal(() => props.album.cover);
const player = usePlayerStore();
const library = useLibraryStore();
function play(album: ListeningAlbum) {
  if (album.demo) void player.playAlbum(album, demoChapters(album));
  else library.notify('打开专辑后选择章节即可收听。');
}
</script>

<template>
  <ContextMenu :items="[{ command: { id: 'album.open', album } }, { command: { id: 'album.save', album } }, { command: { id: 'album.copy', album } }]"><article class="album-card" :class="{ compact }">
    <div class="album-art">
      <RouterLink :to="`/album/${album.id}`" :aria-label="`查看专辑：${album.title}`" :aria-busy="Boolean(album.cover && !ready && !failed)"><img v-if="album.cover && !failed" :key="album.cover" ref="image" :src="album.cover" :alt="`${album.title}封面`" :class="{ 'is-ready': ready }" :loading="priority ? 'eager' : 'lazy'" :fetchpriority="priority ? 'high' : 'auto'" decoding="async" width="320" height="320" @load="reveal" @error="fail" /><span v-else class="art-fallback">{{ album.title }}</span></RouterLink>
      <span v-if="album.demo" class="art-badge">演示</span>
      <span v-else-if="album.payType" class="art-badge"><AccessBadge :pay-type="album.payType" :price-type="album.priceType" /></span>
      <button class="art-save icon-button" :class="{ active: library.saved.some(item => item.id === album.id) }" :aria-label="`收藏${album.title}到本地书架`" @click="library.toggleSaved(album)"><AppIcon name="Heart" :size="17" /></button>
      <button class="cover-play" :aria-label="`播放${album.title}`" @click="play(album)"><AppIcon name="Play" :size="23" /></button>
    </div>
    <RouterLink class="album-title" :to="`/album/${album.id}`">{{ album.title }}</RouterLink>
    <p>{{ album.category }} · <RouterLink v-if="album.creatorId" :to="`/creator/${album.creatorId}`">{{ album.creator }}</RouterLink><template v-else>{{ album.demo ? '示例专辑' : album.creator }}</template></p>
    <span v-if="!compact" class="album-description">{{ album.description }}</span>
  </article></ContextMenu>
</template>

<style scoped>
@media(hover:hover) and (pointer:fine){.album-art img.is-ready{transition:opacity 180ms ease,transform 450ms cubic-bezier(.2,.7,.2,1)}.album-card:hover .album-art img.is-ready{transform:scale(1.035)}.album-card:focus-within{background:var(--surface-hover)}}
@media(prefers-reduced-motion:reduce){.album-art img.is-ready{transition:none}.album-card:hover .album-art img.is-ready{transform:none}}
</style>
