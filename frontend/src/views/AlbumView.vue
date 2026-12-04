<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { albumsService } from '../api';
import { demoAlbums, demoChapters, type ListeningAlbum, type ListeningChapter } from '../data/catalog';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { formatTime } from '../utils/storage';
import { isDemoMode } from '../config';
import AppIcon from '../components/AppIcon.vue';
import PaginationControls from '../components/PaginationControls.vue';
import AlbumCard from '../components/AlbumCard.vue';
import AccessBadge from '../components/AccessBadge.vue';
import type { AlbumInterface } from '../api/albums/interfaces';
import { useAuthStore } from '../stores/auth';

const route = useRoute();
const router = useRouter();
const auth = useAuthStore();
const pricing = ref<AlbumInterface | null>(null);
const library = useLibraryStore();
const player = usePlayerStore();
const album = ref<ListeningAlbum | null>(null);
const chapters = ref<ListeningChapter[]>([]);
const loading = ref(false);
const chapterLoading = ref(false);
const chapterError = ref('');
const requestedChapterPage = ref(1);
const chapterPage = ref(1);
const chapterTotal = ref(0);
const chapterPages = ref(0);
const chapterPageSize = 20;
let loadVersion = 0;
let chapterVersion = 0;
const error = ref('');
const subscribed = ref(false);
const activeTab = ref('chapters');
const related = computed(() => album.value?.demo ? demoAlbums.filter(item => item.id !== album.value?.id).slice(0, 4) : []);
const saved = computed(() => library.saved.some(item => item.id === album.value?.id));

async function load() {
  const version = ++loadVersion;
  chapterVersion++;
  loading.value = false;
  chapterLoading.value = false;
  chapterError.value = '';
  const id = String(route.params.id);
  album.value = null;
  chapters.value = [];
  error.value = '';
  subscribed.value = false;
  pricing.value = null;
  chapterPage.value = 1;
  chapterTotal.value = 0;
  chapterPages.value = 0;
  const demoAlbum = demoAlbums.find(item => item.id === id);
  if (demoAlbum) { album.value = demoAlbum; chapters.value = demoChapters(demoAlbum); chapterTotal.value = chapters.value.length; return; }
  if (isDemoMode) { error.value = '当前演示中没有这张专辑，真实专辑将在内容服务接通后提供。'; return; }
  loading.value = true;
  try {
    const response = await albumsService.getAlbumDetail(id);
    if (version !== loadVersion) return;
    const detail = response.data;
    const info = detail.albumInfo;
    pricing.value = info;
    album.value = { id: info.id, title: info.albumTitle, creator: detail.announcer?.nickname || '创作者资料暂缺', creatorId: detail.announcer?.id, category: detail.baseCategoryView.category1Name, cover: info.coverUrl, description: info.albumIntro, count: info.includeTrackCount, demo: false, payType: info.payType, priceType: info.priceType };
    if (localStorage.getItem('token')) {
      try {
        const subscribeResponse = await albumsService.isSubscribeAlbum(Number(info.id));
        if (version === loadVersion) subscribed.value = Boolean(subscribeResponse.data);
      } catch { if (version === loadVersion) subscribed.value = false; }
    }
    if (version !== loadVersion) return;
    await loadChapters(1);
  } catch (failure) { if (version === loadVersion) error.value = failure instanceof Error ? failure.message : '专辑暂时无法加载'; }
  finally { if (version === loadVersion) loading.value = false; }
}

async function loadChapters(page: number) {
  if (!album.value || album.value.demo) return;
  const version = ++chapterVersion;
  const id = album.value.id;
  chapterLoading.value = true;
  chapterError.value = '';
  requestedChapterPage.value = page;
  try {
    const response = await albumsService.getAlbumTrackList({ albumId: id, page, limit: chapterPageSize });
    if (version !== chapterVersion || album.value?.id !== id) return;
    chapterPage.value = page;
    chapterTotal.value = Number(response.data.total);
    chapterPages.value = Number(response.data.pages);
    const lastPage = Math.max(1, chapterPages.value);
    if (page > lastPage) { await loadChapters(lastPage); return; }
    chapters.value = response.data.records.map(track => ({ id: track.trackId, title: track.trackTitle, duration: track.mediaDuration, locked: track.playable === undefined ? track.isShowPaidMark : !track.playable, accessState: track.accessState, accessLabel: track.accessLabel, status: track.status, isOpen: track.isOpen }));
  } catch (failure) { if (version === chapterVersion) chapterError.value = failure instanceof Error ? failure.message : '章节读取失败'; }
  finally { if (version === chapterVersion) chapterLoading.value = false; }
}

function playChapter(index: number) {
  if (!album.value || chapterLoading.value || loading.value) return;
  const chapter = chapters.value[index];
  if (chapter?.locked) {
    if (pricing.value?.payType === '0102') { library.notify('可开通 VIP 或使用下方余额购买入口解锁。'); return; }
    void router.push({ path: '/checkout', query: { itemType: pricing.value?.priceType === '0201' ? '1002' : '1001', itemId: pricing.value?.priceType === '0201' ? chapter.id : album.value.id, albumId: album.value.id } });
    return;
  }
  const available = chapters.value.filter(item => !item.locked);
  const position = available.findIndex(item => item.id === chapter?.id);
  if (position >= 0) player.playAlbum(album.value, available, position, album.value.demo ? undefined : { page: chapterPage.value, pageSize: chapterPageSize, pages: chapterPages.value });
}

async function subscribe() {
  if (!album.value) return;
  if (album.value.demo) { library.toggleSaved(album.value); return; }
  if (!localStorage.getItem('token')) { library.loginOpen = true; return; }
  const next = !subscribed.value;
  try {
    const response = await albumsService.setSubscribeAlbum(Number(album.value.id), next);
    subscribed.value = Boolean(response.data);
    library.notify(subscribed.value ? '已订阅专辑' : '已取消订阅');
  }
  catch (failure) { library.notify(failure instanceof Error ? failure.message : '订阅未完成'); }
}

function purchaseChapter(chapter: ListeningChapter) {
  if (!album.value) return;
  void router.push({ path: '/checkout', query: { itemType: pricing.value?.priceType === '0201' ? '1002' : '1001', itemId: pricing.value?.priceType === '0201' ? chapter.id : album.value.id, albumId: album.value.id } });
}

async function copyLink() {
  try { await navigator.clipboard.writeText(location.href); library.notify('专辑链接已复制'); }
  catch { library.notify('当前浏览器暂不支持复制链接'); }
}

watch([() => route.params.id, () => auth.isAuthenticated], () => { activeTab.value = 'chapters'; void load(); }, { immediate: true });
</script>

<template>
  <div v-if="loading" class="loading-panel"><AppIcon name="LoaderCircle" class="spin" />专辑正在加载…</div>
  <section v-if="error" class="empty-state"><AppIcon name="BookOpen" :size="38" /><h2>这段声音暂时无法抵达</h2><p>{{ error }}</p><RouterLink class="secondary-button" to="/">返回发现<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  <template v-if="album">
    <nav class="breadcrumbs" aria-label="面包屑"><RouterLink to="/">发现</RouterLink><AppIcon name="ChevronRight" :size="13" /><RouterLink to="/categories">{{ album.category || '专辑' }}</RouterLink><AppIcon name="ChevronRight" :size="13" /><span>{{ album.title }}</span></nav>
    <section class="album-hero"><div class="detail-cover"><img v-if="album.cover" :src="album.cover" :alt="album.title" /><span v-else>{{ album.title }}</span></div><div class="album-overview"><span class="eyebrow">{{ album.demo ? 'DEMO AUDIOBOOK' : 'AUDIOBOOK' }} / {{ album.category }}</span><h1>{{ album.title }}</h1><p class="album-intro">{{ album.description }}</p><div class="album-facts"><span class="creator-avatar"><AppIcon name="User" :size="13" /></span><span>{{ album.creator }}</span><span>·</span><span>{{ album.demo ? '演示专辑' : `${album.count} 个声音` }}</span><span v-if="pricing" class="quiet-tag">{{ pricing.payType === '0101' ? '免费' : pricing.payType === '0102' ? 'VIP 免费' : pricing.priceType === '0201' ? '按集付费' : '整专辑付费' }}</span></div><div class="detail-actions"><button class="primary-button" :disabled="!chapters.length" @click="playChapter(0)"><AppIcon name="Play" :size="19" />{{ album.demo ? '体验播放器' : chapters[0]?.locked ? '解锁收听' : '开始收听' }}</button><button class="secondary-button" :class="{ active: album.demo ? saved : subscribed }" @click="subscribe"><AppIcon :name="(album.demo ? saved : subscribed) ? 'Check' : 'Plus'" :size="18" />{{ album.demo ? saved ? '已加入本地书架' : '加入本地书架' : subscribed ? '已订阅' : '订阅专辑' }}</button><button class="icon-button round-more" aria-label="复制专辑链接" @click="copyLink"><AppIcon name="MoreHorizontal" /></button></div><p v-if="pricing && chapters.some(item => item.locked)" class="soft-note">{{ pricing.payType === '0102' ? '开通有效会员后可收听全部章节。' : `余额购买${pricing.priceType === '0201' ? '单集' : '整专辑'}，原价 ¥${Number(pricing.price).toFixed(2)}；实际金额以结算单为准。` }}</p></div></section>
    <p v-if="album.demo" class="demo-notice"><AppIcon name="Headphones" :size="16" />本专辑为界面演示。播放器使用公共器乐示例，不是书籍正文；不会产生购买、订阅或服务端记录。</p>
    <p v-if="pricing && (pricing.isOpen !== '1' || pricing.status !== '0301')" class="soft-note">管理预览 · {{ pricing.isOpen !== '1' ? '专辑未公开' : '专辑审核未通过' }}，普通听众不可访问。</p>
    <div class="album-detail-grid">
      <RouterLink v-if="album.creatorId" class="creator-profile-link text-link" :to="`/creator/${album.creatorId}`"><AppIcon name="User" :size="15" />查看 {{ album.creator }} 的主页</RouterLink>
      <section>
        <nav class="detail-tabs"><button :class="{ selected: activeTab === 'chapters' }" @click="activeTab = 'chapters'">章节目录<span>{{ chapterTotal }}</span></button><button :class="{ selected: activeTab === 'intro' }" @click="activeTab = 'intro'">专辑介绍</button></nav>
        <template v-if="activeTab === 'chapters'">
          <p v-if="chapterError" class="error-panel" role="alert">{{ chapterError }} <button @click="loadChapters(requestedChapterPage)">重新加载</button></p>
          <div class="chapter-table-heading"><span>#</span><span>声音</span><span>{{ album.demo ? '试听' : '时长' }}</span></div>
          <p v-if="chapterLoading" class="empty-copy" role="status">正在读取章节…</p>
          <template v-else>
            <div v-for="(chapter, index) in chapters" :key="chapter.id">
            <div class="chapter-row" :class="{ selected: player.chapter?.id === chapter.id }">
              <button class="chapter-index" :aria-label="`${chapter.locked ? '解锁' : '播放'}${chapter.title}`" @click="playChapter(index)"><span>{{ String((chapterPage - 1) * chapterPageSize + index + 1).padStart(2, '0') }}</span><AppIcon :name="chapter.locked ? 'Lock' : player.chapter?.id === chapter.id && player.playing ? 'AudioLines' : 'Play'" :size="16" /></button>
              <span><RouterLink class="chapter-title-link" :to="`/track/${chapter.id}`"><strong>{{ chapter.title }}</strong></RouterLink><AccessBadge v-if="!album.demo" :state="chapter.accessState" :label="chapter.accessLabel" :pay-type="pricing?.payType" :price-type="pricing?.priceType" /><small v-else>播放器体验 · 非书籍正文</small><small v-if="chapter.isOpen === '0' || chapter.status && chapter.status !== '0501'">{{ chapter.isOpen === '0' ? '未公开' : '' }} {{ chapter.status && chapter.status !== '0501' ? '审核未通过' : '' }}</small></span>
              <span class="chapter-duration">{{ chapter.duration ? formatTime(chapter.duration) : '—' }}</span>
            </div>
            <div v-if="chapter.locked && pricing?.payType === '0102'" class="vip-unlock-actions">
              <RouterLink class="text-link" to="/membership">开通 VIP 免费收听</RouterLink>
              <button class="text-link" @click="purchaseChapter(chapter)">余额购买{{ pricing.priceType === '0201' ? '本曲' : '专辑' }}</button>
            </div>
            </div>
            <p v-if="!chapters.length" class="empty-copy">暂时没有可播放的章节。</p>
          </template>
          <PaginationControls v-if="!album.demo" :page="chapterPage" :page-size="chapterPageSize" :total="chapterTotal" :disabled="chapterLoading || loading" label="个声音" @change="loadChapters" />
        </template>
        <div v-else class="long-intro"><h2>关于《{{ album.title }}》</h2><p>{{ album.description }}</p><p v-if="album.demo">这些文字和章节仅用于演示内容平台的页面布局。真实专辑内容将在后端服务接通后加载。</p></div>
      </section>
      <aside class="album-about"><span class="eyebrow">ABOUT THIS ALBUM</span><h2>关于这张专辑</h2><p>{{ album.description }}</p><div class="about-divider"></div><span class="tiny-label">{{ album.demo ? '内容说明' : '创作者' }}</span><p>{{ album.demo ? '演示文字与封面来自本次设计流程。播放、收藏和进度体验仅作用于本地浏览器。' : album.creator }}</p></aside>
    </div>
    <section v-if="related.length" class="content-section"><header class="section-heading"><h2>下一段旅程，从这里开始</h2><RouterLink to="/categories">更多好声音<AppIcon name="ArrowRight" :size="16" /></RouterLink></header><div class="album-grid related-grid"><AlbumCard v-for="item in related" :key="item.id" :album="item" compact /></div></section>
  </template>
</template>

<style scoped>
.creator-profile-link{grid-column:1/-1}
.chapter-index{display:grid;place-items:center;min-height:32px;color:inherit}.chapter-title-link:hover{text-decoration:underline}.chapter-title-link:focus-visible,.chapter-index:focus-visible{outline:2px solid var(--primary);outline-offset:4px}
.vip-unlock-actions { display: flex; flex-wrap: wrap; gap: 18px; padding: 0 18px 14px 60px; font-size: 12px; }
</style>
