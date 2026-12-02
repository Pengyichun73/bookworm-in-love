<script setup lang="ts">
import type { ListeningAlbum } from '../data/catalog';
import { demoChapters } from '../data/catalog';
import { usePlayerStore } from '../stores/player';
import { useLibraryStore } from '../stores/library';
import AppIcon from './AppIcon.vue';

defineProps<{ album: ListeningAlbum; compact?: boolean }>();
const player = usePlayerStore();
const library = useLibraryStore();
function play(album: ListeningAlbum) {
  if (album.demo) void player.playAlbum(album, demoChapters(album));
  else library.notify('打开专辑后选择章节即可收听。');
}
</script>

<template>
  <article class="album-card" :class="{ compact }">
    <div class="album-art">
      <RouterLink :to="`/album/${album.id}`" :aria-label="`查看专辑：${album.title}`"><img v-if="album.cover" :src="album.cover" :alt="`${album.title}封面`" loading="lazy" /><span v-else class="art-fallback">{{ album.title }}</span></RouterLink>
      <span v-if="album.demo" class="art-badge">演示</span>
      <button class="art-save icon-button" :class="{ active: library.saved.some(item => item.id === album.id) }" :aria-label="`收藏${album.title}到本地书架`" @click="library.toggleSaved(album)"><AppIcon name="Heart" :size="17" /></button>
      <button class="cover-play" :aria-label="`播放${album.title}`" @click="play(album)"><AppIcon name="Play" :size="23" /></button>
    </div>
    <RouterLink class="album-title" :to="`/album/${album.id}`">{{ album.title }}</RouterLink>
    <p>{{ album.category }} · {{ album.demo ? '示例专辑' : album.creator }}</p>
    <span v-if="!compact" class="album-description">{{ album.description }}</span>
  </article>
</template>
