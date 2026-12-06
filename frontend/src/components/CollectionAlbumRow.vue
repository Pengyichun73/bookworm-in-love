<script setup lang="ts">
import { computed } from 'vue';
import type { ListeningAlbum } from '../data/catalog';
import { useLibraryStore } from '../stores/library';
import { useCommandsStore } from '../stores/commands';
import { useImageReveal } from '../composables/useImageReveal';
import AppIcon from './AppIcon.vue';
import AccessBadge from './AccessBadge.vue';
import ContextMenu from './ContextMenu.vue';

const props = defineProps<{ album: ListeningAlbum; compact: boolean; sourceLabel: string }>();
const library = useLibraryStore();
const commands = useCommandsStore();
const { image, ready, failed, reveal, fail } = useImageReveal(() => props.album.cover);
const saved = computed(() => library.saved.some(item => item.id === props.album.id));
</script>

<template>
  <ContextMenu :items="[{ command: { id: 'album.open', album } }, { command: { id: 'album.save', album } }, { command: { id: 'album.copy', album } }]"><article class="collection-album-row" :class="{ compact }">
    <RouterLink class="collection-album-cover" :to="`/album/${album.id}`" :aria-label="`查看专辑：${album.title}`"><img v-if="album.cover && !failed" :key="album.cover" ref="image" :src="album.cover" :alt="`${album.title}封面`" :class="{ ready }" width="64" height="64" loading="lazy" decoding="async" @load="reveal" @error="fail" /><AppIcon v-else name="BookOpen" :size="22" /></RouterLink>
    <div class="collection-album-copy"><RouterLink :to="`/album/${album.id}`"><h2>{{ album.title }}</h2></RouterLink><p><RouterLink v-if="album.creatorId" :to="`/creator/${album.creatorId}`">{{ album.creator }}</RouterLink><span v-else-if="album.creator">{{ album.creator }}</span><span v-if="album.category"> · {{ album.category }}</span></p><div><span class="collection-source">{{ sourceLabel }}</span><AccessBadge v-if="album.payType" :pay-type="album.payType" :price-type="album.priceType" /><span v-if="album.demo" class="collection-source">演示专辑</span></div></div>
    <button type="button" class="icon-button" :aria-pressed="saved" :aria-label="`${saved ? '移出' : '加入'}本地书架：${album.title}`" :title="saved ? '移出本地书架（不取消云端订阅）' : '加入本地书架'" @click="commands.execute({ id: 'album.save', album })"><AppIcon :name="saved ? 'Check' : 'Plus'" :size="18" /></button><RouterLink class="collection-album-open" :to="`/album/${album.id}`" :aria-label="`打开专辑：${album.title}`">查看目录<AppIcon name="ArrowUpRight" :size="14" /></RouterLink>
  </article></ContextMenu>
</template>

<style scoped>
.collection-album-row{display:flex;align-items:center;gap:16px;padding:16px;border-radius:var(--radius-panel);background:var(--surface-elevated);min-width:0}.collection-album-cover{width:64px;height:64px;display:grid;place-items:center;flex-shrink:0;border-radius:6px;overflow:hidden;background:var(--surface-hover);color:var(--muted)}.collection-album-cover img{width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity var(--motion-hover)}.collection-album-cover img.ready{opacity:1}.collection-album-copy{flex:1;min-width:0}.collection-album-copy h2{font-size:14px;white-space:nowrap;text-overflow:ellipsis;overflow:hidden}.collection-album-copy>a:hover{text-decoration:underline}.collection-album-copy p{font-size:11px;line-height:1.7;color:var(--muted);overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.collection-album-copy p:empty{display:none}.collection-album-copy>div{display:flex;gap:6px;align-items:center;flex-wrap:wrap;margin-top:6px}.collection-source{font-size:10px;color:var(--muted)}.collection-album-open{display:flex;align-items:center;gap:5px;font-size:11px;white-space:nowrap;flex-shrink:0;padding:8px 10px;border:1px solid var(--line);border-radius:999px}.collection-album-row :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.compact{padding:10px 12px;gap:12px;border-radius:8px}.compact .collection-album-cover{width:40px;height:40px}.compact .collection-album-copy h2{font-size:12px}.compact .collection-album-copy p{display:none}.compact .collection-album-copy>div{margin-top:3px}
@media(max-width:720px){.collection-album-row{gap:10px;flex-wrap:wrap;padding:12px}.collection-album-cover{width:48px;height:48px}.collection-album-copy{flex-basis:calc(100% - 100px)}.collection-album-open{margin-left:auto}.compact .collection-album-cover{width:36px;height:36px}}
@media(prefers-reduced-motion:reduce){.collection-album-cover img{transition:none}}
</style>
