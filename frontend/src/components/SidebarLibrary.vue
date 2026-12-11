<script setup lang="ts">
import { computed, ref } from 'vue';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { useListeningProgressStore } from '../stores/listeningProgress';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';
import SearchSuggestionArtwork from './SearchSuggestionArtwork.vue';
import { usePlaylistsStore } from '../stores/playlists';

defineProps<{ collapsed: boolean }>();
const auth = useAuthStore();
const library = useLibraryStore();
const playlists = usePlaylistsStore();
const player = usePlayerStore();
const progress = useListeningProgressStore();
const tab = ref<'saved' | 'recent'>('saved');
const filter = ref('');
const visibleShelves = computed(() => playlists.shelves.filter(item => !filter.value.trim() || item.name.toLocaleLowerCase().includes(filter.value.trim().toLocaleLowerCase())));
interface LibraryRow { key: string; album: ListeningAlbum; chapter?: ListeningChapter; position?: number; positionLabel?: string }
const rows = computed<LibraryRow[]>(() => {
  if (tab.value === 'saved') return [];
  const records = [...progress.records].sort((left, right) => (right.updatedAt || 0) - (left.updatedAt || 0));
  const recent: LibraryRow[] = records.flatMap(record => {
    const cached = library.history.find(item => String(item.album.id) === String(record.albumId) && String(item.chapter.id) === String(record.trackId));
    const current = player.album && player.chapter && String(player.album.id) === String(record.albumId) && String(player.chapter.id) === String(record.trackId);
    const album = current ? player.album! : cached?.album;
    const chapter = current ? player.chapter! : cached?.chapter;
    return album && chapter ? [{ key: `recent-${record.albumId}-${record.trackId}`, album, chapter, position: record.positionSeconds }] : [];
  });
  if (player.album && player.chapter && !recent.some(row => String(row.album.id) === String(player.album!.id) && String(row.chapter?.id) === String(player.chapter!.id))) {
    recent.unshift({ key: `recent-${player.album.id}-${player.chapter.id}`, album: player.album, chapter: player.chapter, position: player.position, positionLabel: player.restoredPending ? '已恢复' : '当前' });
  }
  return recent;
});
const visible = computed(() => {
  const keyword = filter.value.trim().toLocaleLowerCase();
  return rows.value.filter(row => !keyword || `${row.album.title} ${row.album.creator} ${row.chapter?.title || ''}`.toLocaleLowerCase().includes(keyword)).slice(0, 8);
});
const scope = computed(() => tab.value === 'saved' ? playlists.scopeLabel : auth.isAuthenticated ? '当前账号 · 本机及本次收听' : '当前游客 · 本机及本次收听');
function resume(row: LibraryRow) {
  if (!row.chapter) return;
  void player.playAlbum(row.album, [{ ...row.chapter, resumePosition: row.position || 0 }]);
}
</script>

<template>
  <section class="sidebar-library" :class="{ compact: collapsed }" aria-label="声音馆藏快捷入口">
    <header><h2><AppIcon name="Library" :size="17" /><span>我的书架</span></h2><button class="library-create" :disabled="!playlists.scope" aria-label="创建书架" title="新建书架" @click="playlists.chooseCreate"><AppIcon name="Plus" :size="16" /></button></header>
    <div class="library-quick-tabs" role="group" aria-label="馆藏来源"><button type="button" :aria-pressed="tab === 'recent'" aria-label="最近收听" title="最近收听" @click="tab = 'recent'"><AppIcon name="History" :size="14" /><span>最近</span></button><button type="button" :aria-pressed="tab === 'saved'" aria-label="我的书架" title="我的书架" @click="tab = 'saved'"><AppIcon name="Library" :size="14" /><span>书架</span></button></div>
    <label v-if="!collapsed" class="library-local-search"><AppIcon name="Search" :size="14" /><input v-model="filter" type="search" placeholder="在馆藏中寻找" aria-label="筛选本机馆藏标题或创作者" /><button v-if="filter" type="button" aria-label="清除馆藏筛选" @click="filter = ''"><AppIcon name="X" :size="12" /></button></label>
    <p v-if="!collapsed" class="library-scope">{{ scope }}</p>
    <div class="library-quick-list">
      <template v-if="tab === 'saved'"><article v-for="list in visibleShelves" :key="`playlist-${list.id}`"><RouterLink class="library-row-link" :to="{ path: '/library', query: { playlist: list.id } }" :title="`${list.name} · ${playlists.scopeLabel}`"><SearchSuggestionArtwork :cover="list.items[0]?.cover" /><span v-if="!collapsed" class="library-row-copy"><strong>{{ list.name }}</strong><small>书架 · {{ list.items.length }} 项</small></span></RouterLink></article></template>
      <article v-for="row in visible" :key="row.key" :class="{ 'is-current': String(player.album?.id) === String(row.album.id) && (!row.chapter || String(player.chapter?.id) === String(row.chapter.id)) }">
        <RouterLink class="library-row-link" :to="row.chapter ? `/track/${row.chapter.id}` : `/album/${row.album.id}`" :title="row.chapter?.title || row.album.title"><SearchSuggestionArtwork :cover="row.album.cover" /><span v-if="!collapsed" class="library-row-copy"><strong>{{ row.chapter?.title || row.album.title }}</strong><small>{{ row.chapter ? `${row.positionLabel || '上次'} ${formatTime(row.position || 0)} · ${row.album.title}` : row.album.creator || '本机收藏' }}</small></span></RouterLink>
        <button v-if="row.chapter && !collapsed" type="button" class="library-row-resume" :disabled="player.loading" :aria-label="`继续收听 ${row.chapter.title}`" title="从保存的位置继续" @click="resume(row)"><AppIcon name="Play" :size="14" /></button>
      </article>
      <p v-if="!collapsed && (tab === 'saved' ? !visibleShelves.length : !visible.length)" class="library-empty">{{ filter ? '馆藏里暂时没有匹配内容。' : tab === 'saved' ? '创建一个书架，留住喜欢的声音。' : '开始收听后，进度会在这里接上。' }}</p>
    </div>
    <RouterLink v-if="!collapsed" class="library-see-all" :to="tab === 'saved' ? '/library' : '/history'">{{ tab === 'saved' ? '打开我的书架' : '打开本机收听记录' }}<AppIcon name="ArrowUpRight" :size="13" /></RouterLink>
  </section>
</template>

<style scoped>
.sidebar-library{min-width:0;padding:16px 6px 8px;border-top:1px solid var(--line-soft)}.sidebar-library header{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:12px}.sidebar-library h2{display:flex;align-items:center;gap:8px;font-size:12px;font-weight:650;color:var(--text)}.library-create{display:grid;place-items:center;width:28px;height:28px;border-radius:50%;color:var(--muted);background:var(--surface-hover)}.library-create:hover{color:var(--text);transform:rotate(8deg)}.library-create:active{transform:scale(.92)}.library-quick-tabs{display:flex;gap:6px}.library-quick-tabs button{display:flex;align-items:center;justify-content:center;gap:5px;min-height:30px;padding:5px 10px;border-radius:20px;font-size:11px;color:var(--muted);background:var(--surface-elevated)}.library-quick-tabs button[aria-pressed=true]{background:var(--text);color:var(--bg)}.library-local-search{display:flex;align-items:center;gap:7px;border:1px solid var(--line);border-radius:8px;padding:8px;margin:12px 0 8px;color:var(--muted)}.library-local-search input{min-width:0;width:100%;padding:0;font-size:11px;background:transparent;border:0;color:var(--text)}.library-local-search:focus-within{outline:2px solid var(--focus-ring);outline-offset:2px}.library-local-search input:focus{outline:none}.library-scope{font-size:9px;color:var(--subdued);line-height:1.7;margin-bottom:9px}.library-quick-list{max-height:280px;overflow-y:auto;overscroll-behavior:contain;scrollbar-width:thin;scrollbar-color:var(--line) transparent}.library-quick-list article{display:flex;align-items:center;gap:5px;min-width:0;border-radius:7px;transition:background-color 150ms ease}.library-quick-list article:hover,.library-quick-list article:focus-within{background:var(--surface-hover)}.library-quick-list article.is-current .library-row-copy strong{color:var(--primary)}.library-row-link{display:flex;align-items:center;gap:9px;flex:1;min-width:0;padding:7px 3px}.library-row-copy{display:grid;gap:5px;min-width:0}.library-row-copy strong,.library-row-copy small{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.library-row-copy strong{font-size:11px;font-weight:600}.library-row-copy small{font-size:9px;color:var(--muted);font-variant-numeric:tabular-nums}.library-row-resume{display:grid;place-items:center;width:26px;height:26px;flex-shrink:0;border-radius:50%;color:var(--text);margin-right:4px}.library-row-resume:hover{color:var(--primary);background:var(--surface)}.library-row-resume:active{transform:scale(.9)}.library-empty{font-size:11px;line-height:1.8;color:var(--muted);padding:14px 4px}.library-see-all{display:flex;align-items:center;justify-content:space-between;gap:6px;color:var(--muted);font-size:10px;padding:12px 3px 0}.library-see-all:hover{color:var(--text)}.sidebar-library :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}.compact{padding-inline:0}.compact header h2,.compact .library-create,.compact .library-quick-tabs span{display:none}.compact header{display:none}.compact .library-quick-tabs{flex-direction:column;gap:5px;margin-bottom:9px}.compact .library-quick-tabs button{padding:7px}.compact .library-row-link{justify-content:center;padding-block:7px}.compact .library-quick-list{max-height:220px}@media(prefers-reduced-motion:reduce){.sidebar-library *{transition:none!important}.library-create:hover,.library-create:active,.library-row-resume:active{transform:none}}
@media(min-width:721px){.sidebar-library{padding:16px 2px 8px}.sidebar-library h2{font-size:14px}.library-quick-tabs button{font-size:12px;min-height:32px}.library-local-search input{font-size:14px}.library-scope{font-size:11px;color:var(--muted)}.library-row-link{min-height:56px;padding-block:8px}.library-row-copy{gap:3px}.library-row-copy strong{font-size:14px;line-height:1.45}.library-row-copy small{font-size:12px;line-height:1.4}.library-quick-list article:hover,.library-quick-list article:focus-within{background:var(--surface-row-hover)}.library-quick-list article.is-current{background:var(--surface-row-selected)}.library-empty{font-size:14px;line-height:1.65}.library-see-all{font-size:12px}.library-create:hover{transform:scale(1.04)}.compact .library-quick-tabs{align-items:center}.compact .library-quick-tabs button{width:40px;height:36px;padding:0;border-radius:10px}.compact .library-quick-list{scrollbar-gutter:auto;overflow-x:hidden}.compact .library-row-link{width:48px;height:48px;min-height:48px;margin-inline:auto;padding:4px;justify-content:center}.compact :deep(.suggestion-artwork){flex:0 0 40px;width:40px;height:40px;border-radius:6px}}
</style>
