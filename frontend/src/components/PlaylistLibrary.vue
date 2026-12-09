<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { usePlaylistsStore, playlistItemKey, DEFAULT_SHELF_ID } from '../stores/playlists';
import { usePreviewReelStore, type PreviewEntry } from '../stores/previewReel';
import { usePlayerStore } from '../stores/player';
import { shelfEntries, shelfReader } from '../utils/shelfPreview';
import { readLocal, saveLocal } from '../utils/storage';
import AppIcon from './AppIcon.vue';
import SearchSuggestionArtwork from './SearchSuggestionArtwork.vue';
import ReelPreviewButton from './ReelPreviewButton.vue';
const lists = usePlaylistsStore(); const reel = usePreviewReelStore(); const player = usePlayerStore();
const route = useRoute(); const router = useRouter();
const active = computed(() => lists.shelves.find(list => list.id === (route.query.playlist || DEFAULT_SHELF_ID)));
const rename = ref(''); const deleting = ref(false); const busy = ref(false); const error = ref('');
const view = ref<'list' | 'grid'>(readLocal<string>('bookworm.shelf.view', 'list') === 'grid' ? 'grid' : 'list');
const covers = computed(() => [...new Set(active.value?.items.map(item => item.cover).filter(Boolean))].slice(0, 4));
const failed = ref(new Set<string>());
let controller: AbortController | undefined; let generation = 0;
function changed() { generation++; controller?.abort(); busy.value = false; rename.value = active.value?.name || ''; deleting.value = false; error.value = ''; }
watch([() => active.value?.id, () => lists.scope], changed, { immediate: true });
watch(() => active.value?.name, value => { rename.value = value || ''; });
watch(view, value => saveLocal('bookworm.shelf.view', value));
onMounted(() => { if (lists.cloud) void lists.reload(); });
async function remove() { const id = active.value?.id; if (id && await lists.remove(id) && route.query.playlist === id) { const query = { ...route.query }; delete query.playlist; void router.replace({ path: route.path, query }); } }
async function resolve(mode: 'preview' | 'play') {
  if (!active.value?.items.length || busy.value) return;
  const version = ++generation; const shelf = active.value; const request = new AbortController(); controller = request; busy.value = true; error.value = '';
  try {
    if (mode === 'play') {
      const next = shelfReader(shelf.items);
      const batch = await next(request.signal);
      if (version !== generation || request.signal.aborted) return;
      const first = batch.entries[0];
      if (!first) { error.value = '书架中暂无可播放的声音。'; return; }
      await player.playAlbum(first.album, batch.entries.map(item => item.chapter), 0, undefined, false, { entries: batch.entries, next: batch.more ? next : null });
      return;
    }
    const entries: PreviewEntry[] = [];
    for (const item of shelf.items) {
      entries.push(...await shelfEntries(item, request.signal));
      if (version !== generation || request.signal.aborted) return;
    }
    const seen = new Set<string>();
    const unique = entries.filter(entry => { const key = `${entry.album.id}:${entry.chapter.id}`; if (seen.has(key)) return false; seen.add(key); return true; });
    reel.showCollection(shelf.name, unique);
  } catch (failure) { if (version === generation && !request.signal.aborted) error.value = failure instanceof Error ? failure.message : '书架内容暂时无法读取，未使用其他内容替代。'; }
  finally { if (version === generation) busy.value = false; }
}
onBeforeUnmount(changed);
</script>
<template><section class="custom-playlists" aria-labelledby="custom-playlists-heading"><header><div><h2 id="custom-playlists-heading">我的书架</h2><p role="status">{{ lists.scopeLabel }}{{ lists.busy ? ' · 正在同步…' : '' }}</p></div><button class="secondary-button" :disabled="!lists.ready || lists.busy" @click="lists.chooseCreate"><AppIcon name="Plus" :size="16" />新建书架</button></header>
  <div v-if="lists.cloud" class="shelf-manage"><button class="text-link" :disabled="lists.busy" @click="lists.reload">刷新云端书架</button><button class="text-link" :disabled="!lists.ready || lists.busy" @click="lists.prepareImport">检查本机旧收藏</button></div>
  <section v-if="lists.importPlan" class="soft-note"><h3>导入当前账号</h3><p>以下内容来自当前账号的旧书架和此浏览器共享的旧专辑收藏，请确认归属。</p><ul><li v-for="shelf in lists.importPlan.lists" :key="shelf.id"><details><summary>{{ shelf.name }} · {{ shelf.items.length }} 项</summary><p v-for="entry in shelf.items" :key="playlistItemKey(entry)">{{ entry.title }}</p></details></li></ul><button class="secondary-button" :disabled="lists.busy || !lists.ready" @click="lists.confirmImport">确认合并到我的云端书架</button><button class="text-link" @click="lists.importPlan = null">取消</button></section>
  <p v-if="lists.error" class="soft-note" role="alert">{{ lists.error }} <button @click="lists.reload">重新读取</button></p>
  <nav class="shelf-tabs" aria-label="切换书架"><RouterLink v-for="shelf in lists.shelves" :key="shelf.id" :to="{ path: '/library', query: { ...route.query, playlist: shelf.id } }" :aria-current="active?.id === shelf.id ? 'page' : undefined"><AppIcon :name="shelf.id === DEFAULT_SHELF_ID ? 'Heart' : 'Library'" :size="16" /><span>{{ shelf.name }}</span><small>{{ shelf.items.length }}</small></RouterLink></nav>
  <template v-if="active && (lists.ready || lists.playlists.length)"><div class="shelf-hero"><div class="shelf-mosaic" :class="{ single: covers.length <= 1 }" aria-hidden="true"><template v-for="position in covers.length <= 1 ? 1 : 4" :key="position"><img v-if="covers[(position - 1) % covers.length] && !failed.has(covers[(position - 1) % covers.length]!)" :src="covers[(position - 1) % covers.length]" alt="" decoding="async" @error="failed.add(covers[(position - 1) % covers.length]!)" /><span v-else><AppIcon name="Library" :size="30" /></span></template></div><div><span class="shelf-kind">{{ active.id === DEFAULT_SHELF_ID ? '默认书架 · 不可删除' : '个人书架' }}</span><h3>{{ active.name }}</h3><p>{{ active.items.length }} 项专辑与单曲</p><div class="shelf-main-actions"><button class="shelf-play" :disabled="busy || !active.items.length || !lists.scope" aria-label="从书架首个可播放项开始" @click="resolve('play')"><AppIcon :name="busy ? 'LoaderCircle' : 'Play'" :size="24" /></button><ReelPreviewButton :cover="covers[0]" :disabled="busy || !active.items.length || !lists.scope" @click="resolve('preview')" /><button v-if="busy" class="text-link" @click="changed">停止读取</button></div></div></div>
    <div class="shelf-manage"><form v-if="active.id !== DEFAULT_SHELF_ID" @submit.prevent="lists.rename(active.id, rename)"><input v-model="rename" aria-label="修改书架名称" maxlength="60" required /><button class="text-link" :disabled="!rename.trim() || rename.trim() === active.name">保存名称</button><button type="button" class="text-link" @click="deleting = !deleting">删除书架</button></form><div role="group" aria-label="书架显示方式"><button class="icon-button" :aria-pressed="view === 'list'" aria-label="列表显示" @click="view = 'list'"><AppIcon name="ListMusic" :size="18" /></button><button class="icon-button" :aria-pressed="view === 'grid'" aria-label="卡片显示" @click="view = 'grid'"><AppIcon name="LayoutGrid" :size="18" /></button></div></div>
    <div v-if="deleting" class="soft-note" role="alert">仅删除此书架容器，不删除音频、其他书架或购买权益。<button @click="deleting = false">取消</button> <button @click="remove">确认删除</button></div><p v-if="error" class="soft-note" role="status">{{ error }}</p>
    <div class="shelf-entries" :class="view"><article v-for="item in active.items" :key="playlistItemKey(item)"><RouterLink :to="`/${item.kind === 'track' ? 'track' : 'album'}/${encodeURIComponent(item.id)}`"><SearchSuggestionArtwork :cover="item.cover" /><span><strong>{{ item.title }}</strong><small>{{ item.kind === 'track' ? '单曲' : '专辑' }} · {{ item.creator }}</small></span></RouterLink><button class="icon-button" :aria-label="`从${active.name}移除${item.title}`" @click="lists.removeItem(active.id, playlistItemKey(item))"><AppIcon name="X" :size="17" /></button></article></div><p v-if="!active.items.length" class="shelf-note">这里还是空的。点击内容上的收录按钮，可同时选择多个书架。</p><p class="shelf-note">按书架顺序连续播放可收听的声音。专辑分批载入，滚动预览展示每张专辑的前 20 曲。</p>
  </template><p v-else-if="lists.ready" class="shelf-note">此书架不存在，可能已在其他设备删除。</p>
</section></template>
<style scoped>
.custom-playlists{display:grid;gap:20px;padding:24px 0;min-width:0}.custom-playlists>header{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:16px}.custom-playlists h2{font-size:24px}.custom-playlists header p,.shelf-note{font-size:12px;line-height:var(--body-leading,1.65);color:var(--muted);margin-top:8px}.custom-playlists header button{display:flex;align-items:center;gap:6px}.shelf-tabs{display:flex;flex-wrap:wrap;gap:8px}.shelf-tabs a{display:flex;align-items:center;gap:8px;padding:10px 14px;background:var(--surface-elevated);border-radius:999px;font-size:13px;max-width:100%}.shelf-tabs span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.shelf-tabs small{opacity:.65;font-variant-numeric:tabular-nums}.shelf-tabs [aria-current=page]{background:var(--selected-bg);color:var(--selected-text)}.shelf-hero{display:flex;align-items:center;gap:24px;padding:24px;border-radius:var(--radius-panel);background:linear-gradient(140deg,#ffffff08,transparent),var(--surface-base)}.shelf-mosaic{width:136px;height:136px;flex-shrink:0;display:grid;grid-template-columns:repeat(2,minmax(0,1fr));overflow:hidden;border-radius:6px;background:var(--surface-elevated);gap:2px}.shelf-mosaic.single{grid-template-columns:1fr}.shelf-mosaic img,.shelf-mosaic>span{width:100%;height:100%;min-height:0;object-fit:cover}.shelf-mosaic>span{display:grid;place-items:center;color:var(--muted)}.shelf-hero>div:last-child{min-width:0}.shelf-hero h3{font-size:calc(clamp(26px,4cqi,48px) * var(--font-scale,1));line-height:1.2;letter-spacing:var(--heading-tracking,-.03em);overflow-wrap:anywhere;margin:10px 0}.shelf-kind,.shelf-hero p{font-size:12px;color:var(--muted)}.shelf-main-actions{display:flex;align-items:center;gap:14px;flex-wrap:wrap;margin-top:18px}.shelf-play{width:56px;height:56px;border-radius:50%;display:grid;place-items:center;background:var(--primary);color:var(--on-primary)}.shelf-manage,.shelf-manage form{display:flex;align-items:center;flex-wrap:wrap;gap:12px}.shelf-manage{justify-content:space-between}.shelf-manage>div{display:flex;gap:8px}.shelf-manage [aria-pressed=true]{background:var(--surface-hover);color:var(--text)}.shelf-manage input{background:var(--surface-base);color:var(--text);border:1px solid var(--border-interactive);border-radius:6px;padding:9px 12px;max-width:100%;font:inherit;font-size:14px}.shelf-manage .text-link{font-size:12px}.shelf-entries{display:grid;gap:4px}.shelf-entries article{display:flex;align-items:center;min-height:56px;gap:12px;padding:8px;border-radius:6px}.shelf-entries article:hover,.shelf-entries article:focus-within{background:var(--row-hover)}.shelf-entries article>a{display:flex;align-items:center;gap:12px;flex:1;min-width:0}.shelf-entries article>a>span{min-width:0}.shelf-entries strong{display:block;font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.shelf-entries small{display:block;font-size:12px;color:var(--muted);margin-top:4px}.shelf-entries.grid{grid-template-columns:repeat(auto-fill,minmax(min(100%,200px),1fr));gap:12px}.shelf-entries.grid article{background:var(--surface-elevated);padding:14px;align-items:flex-start}.shelf-entries.grid article>a{flex-direction:column;align-items:flex-start}.custom-playlists button:disabled{opacity:.4;cursor:not-allowed}.custom-playlists :is(button,input,a):focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}@container main-canvas (max-width:600px){.shelf-hero{align-items:flex-start;gap:16px;padding:18px}.shelf-mosaic{width:96px;height:96px}.shelf-hero h3{font-size:26px}.shelf-main-actions{gap:8px}}@media(max-width:720px){.shelf-hero{flex-wrap:wrap}.shelf-mosaic{width:112px;height:112px}}
</style>
