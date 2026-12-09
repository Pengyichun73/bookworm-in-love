<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { search, albumsService } from '../api';
import type { ListeningAlbum } from '../data/catalog';
import type { SearchItemInterface } from '../api/search/interfaces';
import { demoAlbums, rankedAlbums } from '../data/catalog';
import { isDemoMode } from '../config';
import { useContentStore, toListeningAlbum } from '../stores/content';
import AlbumCard from '../components/AlbumCard.vue';
import AppIcon from '../components/AppIcon.vue';
import PaginationControls from '../components/PaginationControls.vue';
import CreatorSearchSection from '../components/CreatorSearchSection.vue';
import TrackSearchSection from '../components/TrackSearchSection.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import AtmosphereImage from '../components/AtmosphereImage.vue';
import { photoSoundscapes } from '../data/soundscapes';
import SearchFilters from '../components/SearchFilters.vue';
import { readSearchFilters } from '../utils/searchFilters';
import { readPageScroll, scrollPageTo } from '../utils/pageScroll';

const route = useRoute();
const router = useRouter();
const content = useContentStore();
const pageRoot = ref<HTMLElement>();
const retainedHeight = ref<number>();
const hasLoaded = ref(false);
const creatorsLoading = ref(false);
const tracksLoading = ref(false);
const filtersLoading = ref(false);
let operation: AbortController | undefined;
let scrollFrame = 0;
let historyNavigation = false;
let refreshPosition: { top: number; left: number; interrupted: boolean } | undefined;
function interruptScroll() { if (refreshPosition) refreshPosition.interrupted = true; }
function historyScroll() { historyNavigation = true; interruptScroll(); }
function scrollKey(event: KeyboardEvent) {
  if (event.target instanceof Element && event.target.closest('input,textarea,select,[contenteditable=true]')) return;
  if (['ArrowUp', 'ArrowDown', 'PageUp', 'PageDown', 'Home', 'End', ' '].includes(event.key)) interruptScroll();
}
async function restorePosition() {
  if (!refreshPosition || loading.value || creatorsLoading.value || tracksLoading.value || filtersLoading.value) return;
  const generation = requestVersion;
  await nextTick();
  cancelAnimationFrame(scrollFrame);
  scrollFrame = requestAnimationFrame(() => {
    if (generation !== requestVersion || loading.value || creatorsLoading.value || tracksLoading.value || filtersLoading.value) return;
    const previous = refreshPosition;
    retainedHeight.value = undefined;
    void nextTick(() => {
      if (generation !== requestVersion) return;
      if (previous && !previous.interrupted) scrollPageTo({ left: previous.left, top: previous.top });
      refreshPosition = undefined;
    });
  });
}
onMounted(() => { void content.loadCategories().catch(() => {}); });
const selected = computed<number | string>(() => isDemoMode ? String(route.query.category || '') : Number(route.query.category) > 0 ? Number(route.query.category) : '');
const page = computed(() => { const value = Number(route.query.page || 1); return Number.isSafeInteger(value) && value > 0 && value <= 500 ? value : 1; });
const pageSize = 20;
const total = ref(0);
let requestVersion = 0;
const results = ref<ListeningAlbum[]>([]);
const loading = ref(false);
const error = ref('');
const keyword = computed(() => String(route.query.q || ''));
const filters = computed(() => readSearchFilters(route.query));
const isSearch = computed(() => route.path === '/search');
const kinds = [{ id: 'all', label: '全部' }, { id: 'tracks', label: '声音' }, { id: 'albums', label: '专辑' }, { id: 'creators', label: '创作者' }];
const kind = computed(() => kinds.find(item => item.id === route.query.kind)?.id || 'all');
const showAlbums = computed(() => !isSearch.value || ['all', 'albums'].includes(kind.value));
function chooseKind(id: string) { void router.push({ query: { ...route.query, kind: id === 'all' ? undefined : id, page: undefined } }); }
const isRanking = computed(() => route.path === '/ranking');
const rankingDimensions = [{ value: 'playStatNum', label: '播放榜' }, { value: 'hotScore', label: '热度榜' }, { value: 'subscribeStatNum', label: '订阅榜' }, { value: 'buyStatNum', label: '购买榜' }, { value: 'commentStatNum', label: '评论榜' }];
const rankingDimension = computed(() => rankingDimensions.some(item => item.value === route.query.dimension) ? String(route.query.dimension) : 'playStatNum');
const rankingCategory = computed(() => content.categoryOptions.find(item => item.id === selected.value) || content.categoryOptions[0]);
const rankingLabel = computed(() => rankingDimensions.find(item => item.value === rankingDimension.value)?.label || '播放榜');
const title = computed(() => isSearch.value ? keyword.value ? `“${keyword.value}”的搜索结果` : '寻找下一段好故事' : isRanking.value ? '听见更多可能' : '探索你的声音世界');
const demoResults = computed(() => {
  let source = isRanking.value ? [...rankedAlbums, ...demoAlbums.filter(album => !rankedAlbums.includes(album))] : demoAlbums;
  if (selected.value) source = source.filter(album => album.category === selected.value);
  if (keyword.value && isSearch.value) source = source.filter(album => `${album.title} ${album.category} ${album.creator} ${album.description}`.includes(keyword.value));
  return source;
});
const visibleAlbums = computed(() => isDemoMode ? demoResults.value.slice((page.value - 1) * pageSize, page.value * pageSize)
  : isRanking.value ? results.value.slice((page.value - 1) * pageSize, page.value * pageSize) : results.value);
const resultTotal = computed(() => isDemoMode ? demoResults.value.length : total.value);

async function load() {
  const version = ++requestVersion;
  operation?.abort();
  if (hasLoaded.value && pageRoot.value) {
    retainedHeight.value = pageRoot.value.getBoundingClientRect().height;
    refreshPosition = { ...readPageScroll(), interrupted: historyNavigation };
  }
  historyNavigation = false;
  error.value = '';
  if (isDemoMode || !showAlbums.value) { loading.value = false; hasLoaded.value = true; void restorePosition(); return; }
  const controller = new AbortController();
  operation = controller;
  loading.value = true;
  try {
    if (isRanking.value) {
      const category = selected.value || content.categoryOptions[0]?.id;
      if (category !== undefined) {
        const response = await albumsService.findRankingList(Number(category), rankingDimension.value);
        if (version !== requestVersion) return;
        results.value = (response.data as SearchItemInterface[]).map(toListeningAlbum);
        total.value = results.value.length;
      } else { results.value = []; total.value = 0; }
    } else {
      const response = await search.getSearchAlbumInfo({ keyword: isSearch.value ? keyword.value : '', pageNo: page.value, pageSize,
        ...filters.value }, controller.signal);
      if (version !== requestVersion) return;
      results.value = response.data.list.map(toListeningAlbum);
      total.value = response.data.total;
      const lastPage = Math.max(1, Math.ceil(total.value / pageSize));
      if (page.value > lastPage) void router.replace({ query: { ...route.query, page: lastPage === 1 ? undefined : lastPage } });
    }
  } catch (failure) { if (version === requestVersion) { results.value = []; total.value = 0; error.value = failure instanceof Error ? failure.message : '内容暂时无法加载'; } }
  finally { if (version === requestVersion) { loading.value = false; hasLoaded.value = true; void restorePosition(); } }
}

function chooseCategory(id: number | string) { void router.push({ query: { ...route.query, category: id || undefined, category2: undefined, category3: undefined, attribute: undefined, page: undefined } }); }
function changePage(value: number) { void router.push({ query: { ...route.query, page: value === 1 ? undefined : value } }); }
function chooseRankingDimension(value: string) { void router.push({ query: { ...route.query, dimension: value, page: undefined } }); }
function rankNumberFor(index: number) { return (page.value - 1) * pageSize + index + 1; }
watch(() => route.fullPath, () => { void load(); }, { immediate: true });
watch([creatorsLoading, tracksLoading, filtersLoading], () => { void restorePosition(); });
watch(() => content.categoryOptions[0]?.id, () => { if (isRanking.value && !selected.value) void load(); });
onMounted(() => {
  window.addEventListener('wheel', interruptScroll, { passive: true });
  window.addEventListener('touchmove', interruptScroll, { passive: true });
  window.addEventListener('pointerdown', interruptScroll, { passive: true });
  window.addEventListener('popstate', historyScroll);
  window.addEventListener('keydown', scrollKey);
});
onBeforeUnmount(() => {
  requestVersion++;
  operation?.abort();
  cancelAnimationFrame(scrollFrame);
  window.removeEventListener('wheel', interruptScroll);
  window.removeEventListener('touchmove', interruptScroll);
  window.removeEventListener('pointerdown', interruptScroll);
  window.removeEventListener('popstate', historyScroll);
  window.removeEventListener('keydown', scrollKey);
});
</script>

<template>
  <div ref="pageRoot" class="browse-page" :style="retainedHeight ? { minHeight: `${retainedHeight}px` } : undefined">
  <section class="browse-heading" :class="{ 'with-soundscape': !isSearch }"><AtmosphereImage v-if="!isSearch" :scene="isRanking ? photoSoundscapes[0] : photoSoundscapes[1]" /><div><span class="eyebrow">{{ isSearch ? 'FIND YOUR NEXT STORY' : isRanking ? 'LISTENING CHARTS' : 'EXPLORE YOUR WORLD' }}</span><h1>{{ title }}</h1><p>{{ isSearch ? '输入曲名、专辑名称或创作者昵称。' : isRanking ? isDemoMode ? '示例排列，仅用于展示榜单界面，不代表真实热度。' : `${rankingCategory?.name || '默认分类'} · ${rankingLabel}，展示累计指标前十名公开专辑。` : '从你熟悉的领域出发，也去听听未曾抵达的远方。' }}</p></div><span class="quiet-tag">{{ isDemoMode ? '演示内容' : '服务端内容' }}</span></section>
  <div v-if="!isSearch" class="browse-filters" role="group" aria-label="专辑分类"><button v-if="!isRanking || isDemoMode" :class="{ selected: !selected }" :aria-pressed="!selected" @click="chooseCategory('')">全部内容</button><button v-for="category in content.categoryOptions" :key="category.id" :class="{ selected: selected === category.id || (isRanking && !selected && category.id === rankingCategory?.id) }" :aria-pressed="selected === category.id || (isRanking && !selected && category.id === rankingCategory?.id)" @click="chooseCategory(category.id)">{{ category.name }}</button></div>
  <div v-if="isRanking && !isDemoMode" class="browse-dimensions" role="group" aria-label="榜单类型"><button v-for="item in rankingDimensions" :key="item.value" :aria-pressed="rankingDimension === item.value" @click="chooseRankingDimension(item.value)">{{ item.label }}</button></div>
  <div v-if="isSearch && !keyword" class="browse-topics"><span><AppIcon name="Search" :size="16" />从一个关键词开始</span><div><button v-for="topic in ['人间', '历史', '宇宙', '生活', '山海']" :key="topic" @click="router.push({ path: '/search', query: { q: topic } })">{{ topic }}<AppIcon name="ArrowUpRight" :size="13" /></button></div></div>
  <p v-if="error" class="error-panel">{{ error }} <button @click="load">重新加载</button></p>
  <div v-if="isSearch" class="browse-filters" role="group" aria-label="搜索结果类型"><button v-for="item in kinds" :key="item.id" :aria-pressed="kind === item.id" :class="{ selected: kind === item.id }" @click="chooseKind(item.id)">{{ item.label }}</button></div>
  <TrackSearchSection v-if="isSearch && (kind === 'tracks' || (kind === 'all' && keyword.trim()))" :keyword="keyword" :page="page" :full="kind === 'tracks'" @loading="tracksLoading = $event" @page="changePage" @expand="chooseKind('tracks')" />
  <CreatorSearchSection v-if="isSearch && (kind === 'all' || kind === 'creators')" :keyword="keyword" :full="kind === 'creators'" @loading="creatorsLoading = $event" />
  <template v-if="showAlbums">
  <details v-if="isSearch" class="album-filter-options"><summary>专辑筛选条件</summary><SearchFilters @loading="filtersLoading = $event" /></details>
  <p class="browse-update-status" role="status">{{ loading ? hasLoaded ? '正在原位置更新结果，旧结果暂不可操作…' : '正在寻找好声音…' : `${resultTotal} 张匹配专辑` }}</p>
  <ContentSkeleton v-if="loading && !hasLoaded" variant="cards" :count="5" label="正在寻找好声音" />
  <div v-else class="browse-results" :aria-busy="loading" :inert="loading"><div v-for="(album, index) in visibleAlbums" :key="album.id" class="browse-result"><span v-if="isRanking" class="browse-rank" :class="{ 'is-top': rankNumberFor(index) <= 3 }"><span>{{ String(rankNumberFor(index)).padStart(2, '0') }}</span><small>{{ isDemoMode ? '示例排列' : rankingLabel }}</small></span><AlbumCard :album="album" /></div></div>
  <PaginationControls :page="page" :page-size="pageSize" :total="resultTotal" :disabled="loading" label="张专辑" @change="changePage" />
  <section v-if="!loading && !visibleAlbums.length && !error" class="empty-state"><AppIcon name="Search" :size="38" /><h2>暂时没有匹配的专辑</h2><p>换一个关键词，或者去看看其他分类。</p><RouterLink class="secondary-button" to="/categories">探索全部分类<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  </template>
  </div>
</template>

<style scoped>
.album-filter-options > summary { width:fit-content; padding:8px 0; cursor:pointer; font-weight:600 }
.browse-update-status{min-height:20px;color:var(--muted);font-size:12px;font-variant-numeric:tabular-nums;line-height:1.6;margin:0}.browse-results[aria-busy=true]{opacity:.55}
.browse-heading.with-soundscape{position:relative;isolation:isolate;overflow:hidden;align-items:flex-end;min-height:250px;padding:32px;border-radius:var(--radius-panel)}.browse-heading.with-soundscape>:not(.atmosphere-image){position:relative;z-index:1}.browse-heading.with-soundscape p{color:#ffffffc4;max-width:600px}.browse-heading.with-soundscape>.quiet-tag{background:#11181b8c;border-color:#ffffff29;color:#fff}@media(max-width:720px){.browse-heading.with-soundscape{min-height:230px;padding:24px 18px;flex-wrap:wrap}}
.browse-page{display:flex;flex-direction:column;gap:26px;min-width:0}.browse-heading{display:flex;align-items:flex-start;justify-content:space-between;gap:20px}.browse-heading>div{min-width:0}.browse-heading h1{font-size:clamp(28px,3.4vw,42px);font-weight:800;letter-spacing:-.04em;margin:12px 0;overflow-wrap:anywhere}.browse-heading p{font-size:13px;color:var(--muted);line-height:1.8}.browse-heading>.quiet-tag{flex-shrink:0;margin-top:6px}
.browse-filters,.browse-dimensions{display:flex;flex-wrap:wrap;gap:8px;min-width:0;max-width:100%}.browse-filters button,.browse-dimensions button{min-height:36px;padding:8px 16px;border-radius:var(--radius-pill);background:var(--surface-elevated);color:var(--text);font-size:12px;white-space:nowrap;transition:background-color var(--motion-hover),color var(--motion-hover)}.browse-filters button:hover,.browse-dimensions button:hover{background:var(--surface-hover)}.browse-filters button.selected{background:var(--selected-bg);color:var(--selected-text)}.browse-dimensions{width:fit-content;padding:4px;border-radius:var(--radius-pill);background:var(--input-bg);gap:4px}.browse-dimensions button{background:transparent}.browse-dimensions button[aria-pressed=true]{background:var(--surface-hover);color:var(--primary)}
.browse-topics{display:flex;flex-wrap:wrap;align-items:center;gap:16px 24px;padding:20px;border-radius:var(--radius-panel);background:var(--surface-elevated)}.browse-topics>span,.browse-topics button{display:inline-flex;align-items:center;gap:8px;font-size:12px}.browse-topics>span{color:var(--muted)}.browse-topics>div{display:flex;flex-wrap:wrap;gap:10px}.browse-topics button{padding:7px 11px;border-radius:var(--radius-pill);background:var(--input-bg)}.browse-topics button:hover{color:var(--primary)}
.browse-results{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:26px 18px}.browse-result{min-width:0}.browse-rank{display:flex;align-items:center;gap:10px;padding:0 10px 12px;color:var(--muted);font-variant-numeric:tabular-nums}.browse-rank>span{font-size:25px;font-weight:800;letter-spacing:-.04em}.browse-rank small{font-size:10px}.browse-rank.is-top>span{color:var(--primary)}.browse-page :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:1200px){.browse-results{grid-template-columns:repeat(4,minmax(0,1fr))}}@media(max-width:960px){.browse-results{grid-template-columns:repeat(3,minmax(0,1fr))}}@media(max-width:720px){.browse-page{gap:22px}.browse-heading{flex-direction:column;gap:4px}.browse-results{grid-template-columns:repeat(2,minmax(0,1fr));gap:22px 12px}.browse-filters{flex-wrap:nowrap;overflow-x:auto;padding:4px 2px 8px;scrollbar-width:none}.browse-filters::-webkit-scrollbar{display:none}.browse-dimensions{border-radius:var(--radius-panel)}.browse-dimensions button{padding-inline:12px}.browse-topics{padding:16px}.browse-rank{gap:7px;padding-left:4px}.browse-rank small{font-size:9px}}
@media(prefers-reduced-motion:reduce){.browse-filters button,.browse-dimensions button{transition:none}}
</style>
