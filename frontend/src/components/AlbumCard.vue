<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import type { ListeningAlbum } from '../data/catalog';
import { demoChapters } from '../data/catalog';
import { usePlayerStore } from '../stores/player';
import AppIcon from './AppIcon.vue';
import AccessBadge from './AccessBadge.vue';
import { useImageReveal } from '../composables/useImageReveal';
import ContextMenu from './ContextMenu.vue';
import { usePlaylistsStore } from '../stores/playlists';
import SearchSuggestionTitle from './SearchSuggestionTitle.vue';

const props = defineProps<{ album: ListeningAlbum; compact?: boolean; priority?: boolean }>();
const { image, ready, failed, reveal, fail } = useImageReveal(() => props.album.cover);
const player = usePlayerStore();
const playlists = usePlaylistsStore();
const router = useRouter();
const isCurrent = computed(() => Boolean(player.chapter && String(player.album?.id) === String(props.album.id)));
const isPlaying = computed(() => isCurrent.value && player.playing);
function play(album: ListeningAlbum) {
  if (isCurrent.value) void player.toggle();
  else if (album.demo) void player.playAlbum(album, demoChapters(album));
  else void router.push(`/album/${album.id}`);
}
</script>

<template>
  <ContextMenu :items="[{ command: { id: 'album.open', album } }, { command: { id: 'album.save', album } }, { command: { id: 'album.copy', album } }]"><article class="album-card" :class="{ compact, 'is-playing': isPlaying }">
    <div class="album-art">
      <RouterLink class="album-cover-link" :to="`/album/${album.id}`" :aria-label="`查看专辑：${album.title}`" :aria-busy="Boolean(album.cover && !ready && !failed)"><span v-if="album.cover && !ready && !failed" class="album-image-placeholder" aria-hidden="true"><AppIcon name="BookOpen" :size="30" /></span><img v-if="album.cover && !failed" :key="album.cover" ref="image" :src="album.cover" :alt="`${album.title}封面`" :class="{ 'is-ready': ready }" :loading="priority ? 'eager' : 'lazy'" :fetchpriority="priority ? 'high' : 'auto'" decoding="async" width="320" height="320" @load="reveal" @error="fail" /><span v-else class="art-fallback">{{ album.title }}</span></RouterLink>
      <span v-if="album.demo" class="art-badge">演示</span>
      <span v-else-if="album.payType" class="art-badge"><AccessBadge :pay-type="album.payType" :price-type="album.priceType" /></span>
      <button class="art-save icon-button" :class="{ active: playlists.contains(album) }" :aria-label="`收录${album.title}到书架`" @click="playlists.choose(album)"><AppIcon name="Heart" :size="17" /></button>
      <button class="cover-play" :disabled="isCurrent && player.loading" :title="isCurrent ? isPlaying ? '暂停当前声音' : '继续当前声音' : album.demo ? '体验演示音源' : '打开专辑并选择声音'" :aria-label="isCurrent ? `${isPlaying ? '暂停' : '继续收听'}${album.title}` : album.demo ? `播放${album.title}` : `打开${album.title}并选择声音`" @click="play(album)"><AppIcon :name="isPlaying ? 'Pause' : 'Play'" :size="23" /></button>
    </div>
    <RouterLink class="album-title" :to="`/album/${album.id}`"><SearchSuggestionTitle :title="album.title" :highlight="album.titleHighlight" /></RouterLink>
    <p>{{ album.category }} · <RouterLink v-if="album.creatorId" :to="`/creator/${album.creatorId}`">{{ album.creator }}</RouterLink><template v-else>{{ album.demo ? '示例专辑' : album.creator }}</template></p>
    <span v-if="!compact" class="album-description">{{ album.description }}</span>
  </article></ContextMenu>
</template>

<style scoped>
.album-cover-link{position:relative;display:block;width:100%;height:100%}.album-image-placeholder{position:absolute;inset:0;display:grid;place-items:center;color:var(--muted);background:var(--surface-hover)}
.album-title :deep(strong){display:inline;font:inherit;font-weight:inherit}
</style>
