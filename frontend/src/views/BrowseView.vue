<script setup lang="ts">
import { computed, ref, watch } from 'vue';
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

const route = useRoute();
const router = useRouter();
const content = useContentStore();
const selected = computed<number | string>(() => isDemoMode ? String(route.query.category || '') : Number(route.query.category) > 0 ? Number(route.query.category) : '');
const page = computed(() => { const value = Number(route.query.page || 1); return Number.isSafeInteger(value) && value > 0 && value <= 500 ? value : 1; });
const pageSize = 20;
const total = ref(0);
let requestVersion = 0;
const results = ref<ListeningAlbum[]>([]);
const loading = ref(false);
const error = ref('');
const keyword = computed(() => String(route.query.q || ''));
const isSearch = computed(() => route.path === '/search');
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
  if (isDemoMode) return;
  const version = ++requestVersion;
  loading.value = true;
  error.value = '';
  results.value = [];
  try {
    if (isRanking.value) {
      const category = selected.value || content.categoryOptions[0]?.id;
      if (category !== undefined) {
        const response = await albumsService.findRankingList(Number(category), rankingDimension.value);
        if (version !== requestVersion) return;
        results.value = (response.data as SearchItemInterface[]).map(toListeningAlbum);
        total.value = results.value.length;
      }
    } else {
      const response = await search.getSearchAlbumInfo({ keyword: isSearch.value ? keyword.value : '', pageNo: page.value, pageSize,
        ...(!isSearch.value && selected.value ? { category1Id: Number(selected.value) } : {}) });
      if (version !== requestVersion) return;
      results.value = response.data.list.map(toListeningAlbum);
      total.value = response.data.total;
      const lastPage = Math.max(1, Math.ceil(total.value / pageSize));
      if (page.value > lastPage) void router.replace({ query: { ...route.query, page: lastPage === 1 ? undefined : lastPage } });
    }
  } catch (failure) { if (version === requestVersion) { results.value = []; total.value = 0; error.value = failure instanceof Error ? failure.message : '内容暂时无法加载'; } }
  finally { if (version === requestVersion) loading.value = false; }
}

function chooseCategory(id: number | string) { void router.push({ query: { ...route.query, category: id || undefined, page: undefined } }); }
function changePage(value: number) { void router.push({ query: { ...route.query, page: value === 1 ? undefined : value } }); }
function changeRankingDimension(event: Event) { void router.push({ query: { ...route.query, dimension: (event.target as HTMLSelectElement).value, page: undefined } }); }
watch(() => route.fullPath, () => { total.value = 0; void load(); }, { immediate: true });
watch(() => content.categoryOptions[0]?.id, () => { if (isRanking.value && !selected.value) void load(); });
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">{{ isSearch ? 'FIND YOUR NEXT STORY' : isRanking ? 'LISTENING CHARTS' : 'EXPLORE YOUR WORLD' }}</span><h1>{{ title }}</h1><p>{{ isSearch ? '搜索专辑名称、创作者，或一个你感兴趣的主题。' : isRanking ? isDemoMode ? '示例排列，仅用于展示榜单界面，不代表真实热度。' : `${rankingCategory?.name || '默认分类'} · ${rankingLabel}，展示累计指标前十名公开专辑。` : '从你熟悉的领域出发，也去听听未曾抵达的远方。' }}</p></div><span class="quiet-tag">{{ isDemoMode ? '演示内容' : '服务端内容' }}</span></section>
  <div v-if="!isSearch" class="browse-categories"><button v-if="!isRanking || isDemoMode" :class="{ selected: !selected }" @click="chooseCategory('')">全部内容</button><button v-for="category in content.categoryOptions" :key="category.id" :class="{ selected: selected === category.id || (isRanking && !selected && category.id === rankingCategory?.id) }" @click="chooseCategory(category.id)">{{ category.name }}</button></div>
  <label v-if="isRanking && !isDemoMode" class="ranking-dimension">榜单类型 <select aria-label="榜单类型" :value="rankingDimension" @change="changeRankingDimension"><option v-for="item in rankingDimensions" :key="item.value" :value="item.value">{{ item.label }}</option></select></label>
  <div v-if="isSearch && !keyword" class="topic-strip"><span>从一个关键词开始</span><button v-for="topic in ['人间', '历史', '宇宙', '生活', '山海']" :key="topic" @click="router.push({ path: '/search', query: { q: topic } })">{{ topic }}<AppIcon name="ArrowUpRight" :size="13" /></button></div>
  <p v-if="error" class="error-panel">{{ error }} <button @click="load">重新加载</button></p>
  <CreatorSearchSection v-if="isSearch" :keyword="keyword" />
  <div v-if="loading" class="loading-panel"><AppIcon name="LoaderCircle" class="spin" />正在寻找好声音…</div>
  <div v-else class="browse-grid"><div v-for="(album, index) in visibleAlbums" :key="album.id" class="browse-card"><span v-if="isRanking" class="chart-number">{{ String(index + 1).padStart(2, '0') }}</span><AlbumCard :album="album" /></div></div>
  <PaginationControls :page="page" :page-size="pageSize" :total="resultTotal" :disabled="loading" label="张专辑" @change="changePage" />
  <section v-if="!loading && !visibleAlbums.length && !error" class="empty-state"><AppIcon name="Search" :size="38" /><h2>暂时没有找到这个声音</h2><p>换一个关键词，或者去看看其他分类。</p><RouterLink class="secondary-button" to="/categories">探索全部分类<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
</template>

<style scoped>
.ranking-dimension{display:flex;align-items:center;gap:12px;margin:0 0 24px;color:var(--muted);font-size:13px}
.ranking-dimension select{border:1px solid var(--line);border-radius:8px;padding:8px 12px;background:var(--surface);color:var(--text)}
</style>
