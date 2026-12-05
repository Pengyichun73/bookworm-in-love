<script setup lang="ts">
import { computed, ref, watch } from 'vue';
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
import PaginationControls from '../components/PaginationControls.vue';
import { useAuthStore } from '../stores/auth';

const route = useRoute();
const library = useLibraryStore();
const player = usePlayerStore();
const auth = useAuthStore();
const isHistory = computed(() => route.path === '/history');
const tab = ref('local');
const remoteAlbums = ref<ListeningAlbum[]>([]);
const purchases = ref<{ itemType: string; albumId: number; itemId: number; orderNo: string; purchasedAt: string; title: string; available: boolean }[]>([]);
const loading = ref(false);
const error = ref('');
const page = ref(1);
const pageSize = 20;
const remoteTotal = ref(0);
let requestVersion = 0;
const total = computed(() => isHistory.value ? library.history.length : tab.value === 'local' ? library.saved.length : remoteTotal.value);
const visibleHistory = computed(() => library.history.slice((page.value - 1) * pageSize, page.value * pageSize));
const visibleAlbums = computed(() => tab.value === 'local' ? library.saved.slice((page.value - 1) * pageSize, page.value * pageSize) : remoteAlbums.value);

async function chooseTab(value: string) {
  requestVersion++;
  tab.value = value;
  page.value = 1;
  error.value = '';
  loading.value = false;
  if (value === 'purchases') { await loadPurchases(1); return; }
  if (value !== 'remote') return;
  await loadRemote(1);
}

async function loadRemote(requestPage: number) {
  const version = ++requestVersion;
  remoteAlbums.value = [];
  remoteTotal.value = 0;
  if (isDemoMode || !localStorage.getItem('token')) { error.value = '登录与内容服务接通后，这里将显示真实订阅。当前本地收藏不会自动上传。'; return; }
  loading.value = true;
  error.value = '';
  try {
    const response = await albumsService.getSubscribeAlbums({ page: requestPage, limit: pageSize });
    if (version !== requestVersion) return;
    const records: unknown = response.data.records;
    if (!Array.isArray(records)) throw new Error('订阅服务暂未返回专辑列表。');
    remoteTotal.value = Number(response.data.total);
    page.value = requestPage;
    const lastPage = Math.max(1, Number(response.data.pages));
    if (requestPage > lastPage) { await loadRemote(lastPage); return; }
    remoteAlbums.value = records.map((item: SubscribeAlbumsInterface) => ({ id: item.albumId, title: item.albumTitle, cover: item.coverUrl, count: item.includeTrackCount, category: '', creator: '', description: '', demo: false }));
  } catch (failure) { if (version === requestVersion) error.value = failure instanceof Error ? failure.message : '云端书架暂时无法加载'; }
  finally { if (version === requestVersion) loading.value = false; }
}
async function loadPurchases(requestPage: number) {
  const version = ++requestVersion;
  purchases.value = []; remoteTotal.value = 0; error.value = '';
  if (isDemoMode || !auth.isAuthenticated) { error.value = '登录后可查看本人真实购买记录。'; return; }
  loading.value = true;
  try {
    const response = await albumsService.getPurchases(requestPage, pageSize);
    if (version !== requestVersion) return;
    purchases.value = response.data.records; remoteTotal.value = response.data.total; page.value = requestPage;
  } catch (failure) { if (version === requestVersion) error.value = failure instanceof Error ? failure.message : '已购内容读取失败'; }
  finally { if (version === requestVersion) loading.value = false; }
}
function changePage(value: number) { if (!isHistory.value && tab.value === 'remote') void loadRemote(value); else if (!isHistory.value && tab.value === 'purchases') void loadPurchases(value); else page.value = value; }
watch([() => route.path, () => route.query.tab], () => {
  requestVersion++; page.value = 1; tab.value = 'local'; loading.value = false; error.value = '';
  if (!isHistory.value && (route.query.tab === 'remote' || route.query.tab === 'purchases')) void chooseTab(route.query.tab);
}, { immediate: true });
watch(total, value => { const lastPage = Math.max(1, Math.ceil(value / pageSize)); if (page.value > lastPage && (isHistory.value || tab.value === 'local')) page.value = lastPage; });
watch(() => auth.token, () => {
  requestVersion++;
  remoteAlbums.value = [];
  purchases.value = [];
  remoteTotal.value = 0;
  loading.value = false;
  if (tab.value === 'remote') { page.value = 1; void loadRemote(1); }
  if (tab.value === 'purchases') { page.value = 1; void loadPurchases(1); }
});
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">{{ isHistory ? 'PICK UP WHERE YOU LEFT OFF' : 'YOUR OWN LISTENING ROOM' }}</span><h1>{{ isHistory ? '最近收听' : '我的书架' }}</h1><p>{{ isHistory ? '每一段听过的声音，都有迹可循。' : '把喜欢的声音留下来，随时接着听。' }}</p></div><span class="quiet-tag">{{ isHistory || tab === 'local' ? '当前浏览器 · 本地记录' : tab === 'purchases' ? '当前账号 · 已购权益' : '当前账号 · 云端订阅' }}</span></section>
  <template v-if="isHistory">
    <div v-if="library.history.length" class="history-list">
      <article v-for="record in visibleHistory" :key="record.album.id" class="history-card"><RouterLink :to="`/album/${record.album.id}`"><img :src="record.album.cover" :alt="record.album.title" /></RouterLink><div><RouterLink :to="`/album/${record.album.id}`"><h2>{{ record.album.title }}</h2></RouterLink><p>{{ record.chapter.title }}</p><small>上次听到 {{ formatTime(record.position) }} · {{ new Date(record.updatedAt).toLocaleDateString('zh-CN') }}</small></div><button class="secondary-button" @click="record.album.demo ? player.playAlbum(record.album, demoChapters(record.album), Math.max(0, demoChapters(record.album).findIndex(chapter => chapter.id === record.chapter.id))) : player.playAlbum(record.album, [record.chapter])"><AppIcon name="Play" :size="17" />继续收听</button></article>
    </div>
    <section v-else class="empty-state"><AppIcon name="History" :size="42" /><h2>你的声音旅程，还没开始</h2><p>播放一个章节后，收听进度会自动保存在此浏览器。</p><RouterLink class="primary-button" to="/">去发现好声音<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  </template>
  <template v-else>
    <nav class="detail-tabs"><button :class="{ selected: tab === 'local' }" @click="chooseTab('local')">本地收藏<span>{{ library.saved.length }}</span></button><button :class="{ selected: tab === 'remote' }" @click="chooseTab('remote')">云端订阅</button><button :class="{ selected: tab === 'purchases' }" @click="chooseTab('purchases')">我的已购</button></nav>
    <p v-if="error" class="soft-note library-note">{{ error }}</p>
    <div v-if="loading" class="loading-panel"><AppIcon name="LoaderCircle" class="spin" />正在读取云端书架…</div>
    <section v-else-if="tab === 'purchases'" class="settings-panel">
      <article v-for="item in purchases" :key="`${item.itemType}-${item.itemId}-${item.orderNo}`" class="setting-row"><div><strong>{{ item.title }}</strong><p>{{ item.itemType === '1001' ? '整专辑' : '单曲' }} · 已购买 · {{ item.purchasedAt }}</p><small>订单号：{{ item.orderNo }}</small></div><RouterLink v-if="item.available" class="text-link" :to="`/album/${item.albumId}`">查看目录</RouterLink><span v-else class="quiet-tag">暂不可用</span></article>
      <p v-if="!purchases.length && !error">暂无已到账的内容购买。VIP 套餐请到会员中心查看。</p>
    </section>
    <div v-else-if="visibleAlbums.length" class="browse-grid"><AlbumCard v-for="album in visibleAlbums" :key="album.id" :album="album" /></div>
    <section v-else-if="!error" class="empty-state"><AppIcon name="Library" :size="42" /><h2>给喜欢的声音，留一个位置</h2><p>{{ tab === 'local' ? '点击专辑卡片的爱心，就能加入本地书架。' : '这里暂时没有订阅专辑。' }}</p><RouterLink class="primary-button" to="/categories">发现下一本好书<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  </template>
  <PaginationControls :page="page" :page-size="pageSize" :total="total" :disabled="loading" :label="isHistory ? '条记录' : tab === 'purchases' ? '项内容' : '张专辑'" @change="changePage" />
  <p class="content-footnote">本地记录仅保存在当前浏览器。清理浏览器数据后不会保留，也不会被当作真实服务端订阅。</p>
</template>
