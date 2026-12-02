<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute } from 'vue-router';
import { albumsService } from '../api';
import type { ListeningAlbum } from '../data/catalog';
import type { SubscribeAlbumsInterface } from '../api/albums/interfaces';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { demoChapters } from '../data/catalog';
import { formatTime } from '../utils/storage';
import { isDemoMode } from '../config';
import AlbumCard from '../components/AlbumCard.vue';
import AppIcon from '../components/AppIcon.vue';

const route = useRoute();
const library = useLibraryStore();
const player = usePlayerStore();
const isHistory = computed(() => route.path === '/history');
const tab = ref('local');
const remoteAlbums = ref<ListeningAlbum[]>([]);
const loading = ref(false);
const error = ref('');

async function chooseTab(value: string) {
  tab.value = value;
  error.value = '';
  if (value !== 'remote') return;
  if (isDemoMode || !localStorage.getItem('token')) { error.value = '登录与内容服务接通后，这里将显示真实订阅。当前本地收藏不会自动上传。'; return; }
  loading.value = true;
  try {
    const response = await albumsService.getSubscribeAlbums({ page: 1, limit: 30 });
    const records: unknown = response.data.records;
    if (!Array.isArray(records)) throw new Error('订阅服务暂未返回专辑列表。');
    remoteAlbums.value = records.map((item: SubscribeAlbumsInterface) => ({ id: item.albumId, title: item.albumTitle, cover: item.coverUrl, count: item.includeTrackCount, category: '', creator: '', description: '', demo: false }));
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '云端书架暂时无法加载'; }
  finally { loading.value = false; }
}
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">{{ isHistory ? 'PICK UP WHERE YOU LEFT OFF' : 'YOUR OWN LISTENING ROOM' }}</span><h1>{{ isHistory ? '最近收听' : '我的书架' }}</h1><p>{{ isHistory ? '每一段听过的声音，都有迹可循。' : '把喜欢的声音留下来，随时接着听。' }}</p></div><span class="quiet-tag">当前浏览器 · 本地记录</span></section>
  <template v-if="isHistory"><div v-if="library.history.length" class="history-list"><article v-for="record in library.history" :key="record.album.id" class="history-card"><RouterLink :to="`/album/${record.album.id}`"><img :src="record.album.cover" :alt="record.album.title" /></RouterLink><div><RouterLink :to="`/album/${record.album.id}`"><h2>{{ record.album.title }}</h2></RouterLink><p>{{ record.chapter.title }}</p><small>上次听到 {{ formatTime(record.position) }} · {{ new Date(record.updatedAt).toLocaleDateString('zh-CN') }}</small></div><button class="secondary-button" @click="record.album.demo ? player.playAlbum(record.album, demoChapters(record.album), Math.max(0, demoChapters(record.album).findIndex(chapter => chapter.id === record.chapter.id))) : player.playAlbum(record.album, [record.chapter])"><AppIcon name="Play" :size="17" />继续收听</button></article></div><section v-else class="empty-state"><AppIcon name="History" :size="42" /><h2>你的声音旅程，还没开始</h2><p>播放一个章节后，收听进度会自动保存在此浏览器。</p><RouterLink class="primary-button" to="/">去发现好声音<AppIcon name="ArrowRight" :size="16" /></RouterLink></section></template>
  <template v-else><nav class="detail-tabs"><button :class="{ selected: tab === 'local' }" @click="chooseTab('local')">本地收藏<span>{{ library.saved.length }}</span></button><button :class="{ selected: tab === 'remote' }" @click="chooseTab('remote')">云端订阅</button></nav><p v-if="error" class="soft-note library-note">{{ error }}</p><div v-if="loading" class="loading-panel"><AppIcon name="LoaderCircle" class="spin" />正在读取云端书架…</div><div v-else-if="(tab === 'local' ? library.saved : remoteAlbums).length" class="browse-grid"><AlbumCard v-for="album in tab === 'local' ? library.saved : remoteAlbums" :key="album.id" :album="album" /></div><section v-else-if="!error" class="empty-state"><AppIcon name="Library" :size="42" /><h2>给喜欢的声音，留一个位置</h2><p>{{ tab === 'local' ? '点击专辑卡片的爱心，就能加入本地书架。' : '这里暂时没有订阅专辑。' }}</p><RouterLink class="primary-button" to="/categories">发现下一本好书<AppIcon name="ArrowRight" :size="16" /></RouterLink></section></template>
  <p class="content-footnote">本地记录仅保存在当前浏览器。清理浏览器数据后不会保留，也不会被当作真实服务端订阅。</p>
</template>
