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

const route = useRoute();
const router = useRouter();
const content = useContentStore();
const selected = ref<number | string>('');
const results = ref<ListeningAlbum[]>([]);
const loading = ref(false);
const error = ref('');
const keyword = computed(() => String(route.query.q || ''));
const isSearch = computed(() => route.path === '/search');
const isRanking = computed(() => route.path === '/ranking');
const title = computed(() => isSearch.value ? keyword.value ? `“${keyword.value}”的搜索结果` : '寻找下一段好故事' : isRanking.value ? '听见更多可能' : '探索你的声音世界');
const visibleAlbums = computed(() => {
  if (!isDemoMode) return isSearch.value || isRanking.value ? results.value : content.albums;
  let source = isRanking.value ? [...rankedAlbums, ...demoAlbums.filter(album => !rankedAlbums.includes(album))] : demoAlbums;
  if (selected.value) source = source.filter(album => album.category === selected.value);
  if (keyword.value && isSearch.value) source = source.filter(album => `${album.title} ${album.category} ${album.creator} ${album.description}`.includes(keyword.value));
  return source;
});

async function load() {
  if (isDemoMode) return;
  loading.value = true;
  error.value = '';
  results.value = [];
  try {
    if (isSearch.value) results.value = (await search.getSearchAlbumInfo({ keyword: keyword.value, pageNo: 1, pageSize: 20 })).data.list.map(toListeningAlbum);
    else if (isRanking.value) {
      const category = selected.value || content.categoryOptions[0]?.id;
      if (category !== undefined) results.value = ((await albumsService.findRankingList(Number(category), 'playStatNum')).data as SearchItemInterface[]).map(toListeningAlbum);
    } else await content.loadCategory(selected.value || undefined);
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '内容暂时无法加载'; }
  finally { loading.value = false; }
}

function chooseCategory(id: number | string) { selected.value = id; void load(); }
watch(() => route.fullPath, () => { selected.value = ''; void load(); }, { immediate: true });
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">{{ isSearch ? 'FIND YOUR NEXT STORY' : isRanking ? 'LISTENING CHARTS' : 'EXPLORE YOUR WORLD' }}</span><h1>{{ title }}</h1><p>{{ isSearch ? '搜索专辑名称、创作者，或一个你感兴趣的主题。' : isRanking ? isDemoMode ? '示例排列，仅用于展示榜单界面，不代表真实热度。' : '按已配置内容服务返回的播放榜单展示。' : '从你熟悉的领域出发，也去听听未曾抵达的远方。' }}</p></div><span class="quiet-tag">{{ isDemoMode ? '演示内容' : '服务端内容' }}</span></section>
  <div v-if="!isSearch" class="browse-categories"><button :class="{ selected: !selected }" @click="chooseCategory('')">全部内容</button><button v-for="category in content.categoryOptions" :key="category.id" :class="{ selected: selected === category.id }" @click="chooseCategory(category.id)">{{ category.name }}</button></div>
  <div v-if="isSearch && !keyword" class="topic-strip"><span>从一个关键词开始</span><button v-for="topic in ['人间', '历史', '宇宙', '生活', '山海']" :key="topic" @click="router.push({ path: '/search', query: { q: topic } })">{{ topic }}<AppIcon name="ArrowUpRight" :size="13" /></button></div>
  <p v-if="error || content.error" class="error-panel">{{ error || content.error }} <button @click="load">重新加载</button></p>
  <div v-if="loading || content.loading" class="loading-panel"><AppIcon name="LoaderCircle" class="spin" />正在寻找好声音…</div>
  <div v-else class="browse-grid"><div v-for="(album, index) in visibleAlbums" :key="album.id" class="browse-card"><span v-if="isRanking" class="chart-number">{{ String(index + 1).padStart(2, '0') }}</span><AlbumCard :album="album" /></div></div>
  <section v-if="!loading && !content.loading && !visibleAlbums.length" class="empty-state"><AppIcon name="Search" :size="38" /><h2>暂时没有找到这个声音</h2><p>换一个关键词，或者去看看其他分类。</p><RouterLink class="secondary-button" to="/categories">探索全部分类<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
</template>
