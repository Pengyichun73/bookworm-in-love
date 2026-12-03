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
import AlbumCard from '../components/AlbumCard.vue';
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
const error = ref('');
const subscribed = ref(false);
const activeTab = ref('chapters');
const related = computed(() => album.value?.demo ? demoAlbums.filter(item => item.id !== album.value?.id).slice(0, 4) : []);
const saved = computed(() => library.saved.some(item => item.id === album.value?.id));

async function load() {
  const id = String(route.params.id);
  album.value = null;
  chapters.value = [];
  error.value = '';
  subscribed.value = false;
  pricing.value = null;
  const demoAlbum = demoAlbums.find(item => item.id === id);
  if (demoAlbum) { album.value = demoAlbum; chapters.value = demoChapters(demoAlbum); return; }
  if (isDemoMode) { error.value = '当前演示中没有这张专辑，真实专辑将在内容服务接通后提供。'; return; }
  loading.value = true;
  try {
    const response = await albumsService.getAlbumDetail(id);
    const detail = response.data;
    const info = detail.albumInfo;
    pricing.value = info;
    album.value = { id: info.id, title: info.albumTitle, creator: detail.announcer.nickname, category: detail.baseCategoryView.category1Name, cover: info.coverUrl, description: info.albumIntro, count: info.includeTrackCount, demo: false };
    if (localStorage.getItem('token')) {
      try {
        const subscribeResponse = await albumsService.isSubscribeAlbum(Number(info.id));
        subscribed.value = Boolean(subscribeResponse.data);
      } catch { subscribed.value = false; }
    }
    const trackResponse = await albumsService.getAlbumTrackList({ albumId: id, page: 1, limit: 50 });
    chapters.value = trackResponse.data.records.map(track => ({ id: track.trackId, title: track.trackTitle, duration: track.mediaDuration, locked: track.isShowPaidMark }));
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '专辑暂时无法加载'; }
  finally { loading.value = false; }
}

function playChapter(index: number) {
  if (!album.value) return;
  const chapter = chapters.value[index];
  if (chapter?.locked) {
    if (pricing.value?.payType === '0102') { void router.push('/membership'); return; }
    void router.push({ path: '/checkout', query: { itemType: pricing.value?.priceType === '0201' ? '1002' : '1001', itemId: pricing.value?.priceType === '0201' ? chapter.id : album.value.id, albumId: album.value.id } });
    return;
  }
  const available = chapters.value.filter(item => !item.locked);
  const position = available.findIndex(item => item.id === chapter?.id);
  if (position >= 0) player.playAlbum(album.value, available, position);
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
    <div class="album-detail-grid"><section><nav class="detail-tabs"><button :class="{ selected: activeTab === 'chapters' }" @click="activeTab = 'chapters'">章节目录<span>{{ chapters.length }}</span></button><button :class="{ selected: activeTab === 'intro' }" @click="activeTab = 'intro'">专辑介绍</button></nav><template v-if="activeTab === 'chapters'"><div class="chapter-table-heading"><span>#</span><span>声音</span><span>{{ album.demo ? '试听' : '时长' }}</span></div><button v-for="(chapter, index) in chapters" :key="chapter.id" class="chapter-row" :class="{ selected: player.chapter?.id === chapter.id }" @click="playChapter(index)"><span class="chapter-index"><span>{{ String(index + 1).padStart(2, '0') }}</span><AppIcon :name="chapter.locked ? 'Lock' : player.chapter?.id === chapter.id && player.playing ? 'AudioLines' : 'Play'" :size="16" /></span><span><strong>{{ chapter.title }}</strong><small>{{ chapter.locked ? pricing?.payType === '0102' ? 'VIP 免费 · 开通会员' : '付费内容 · 余额购买' : album.demo ? '播放器体验 · 非书籍正文' : '可收听' }}</small></span><span class="chapter-duration">{{ chapter.duration ? formatTime(chapter.duration) : '—' }}</span></button><p v-if="!chapters.length" class="empty-copy">暂时没有可播放的章节。</p></template><div v-else class="long-intro"><h2>关于《{{ album.title }}》</h2><p>{{ album.description }}</p><p v-if="album.demo">这些文字和章节仅用于演示内容平台的页面布局。真实专辑内容将在后端服务接通后加载。</p></div></section><aside class="album-about"><span class="eyebrow">ABOUT THIS ALBUM</span><h2>关于这张专辑</h2><p>{{ album.description }}</p><div class="about-divider"></div><span class="tiny-label">{{ album.demo ? '内容说明' : '创作者' }}</span><p>{{ album.demo ? '演示文字与封面来自本次设计流程。播放、收藏和进度体验仅作用于本地浏览器。' : album.creator }}</p></aside></div>
    <section v-if="related.length" class="content-section"><header class="section-heading"><h2>下一段旅程，从这里开始</h2><RouterLink to="/categories">更多好声音<AppIcon name="ArrowRight" :size="16" /></RouterLink></header><div class="album-grid related-grid"><AlbumCard v-for="item in related" :key="item.id" :album="item" compact /></div></section>
  </template>
</template>
