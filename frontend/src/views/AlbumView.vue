<script setup lang="ts">
import { contentVisual } from '../utils/contentVisual';
import ContentUnavailable from '../components/ContentUnavailable.vue';
import AiPageHelpButton from '../components/ai/AiPageHelpButton.vue';
import { useSupportPage } from '../composables/usePageSupport';
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { albumsService } from '../api';
import { demoAlbums, demoChapters, type ListeningAlbum, type ListeningChapter } from '../data/catalog';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { formatTime } from '../utils/storage';
import { demoAudioUrl, isDemoMode } from '../config';
import AppIcon from '../components/AppIcon.vue';
import PaginationControls from '../components/PaginationControls.vue';
import AlbumCard from '../components/AlbumCard.vue';
import AccessBadge from '../components/AccessBadge.vue';
import type { AlbumInterface } from '../api/albums/interfaces';
import { useAuthStore } from '../stores/auth';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import MediaHeroBackdrop from '../components/MediaHeroBackdrop.vue';
import { useImageReveal } from '../composables/useImageReveal';
import { useAlbumPalette } from '../composables/useAlbumPalette';
import DetailStickyBar from '../components/DetailStickyBar.vue';
import ContextMenu from '../components/ContextMenu.vue';
import { useSubscriptionsStore } from '../stores/subscriptions';
import PlayingIndicator from '../components/PlayingIndicator.vue';
import ReelPreviewButton from '../components/ReelPreviewButton.vue';
import { usePreviewReelStore } from '../stores/previewReel';
import { usePlaylistsStore } from '../stores/playlists';

const route = useRoute();
const router = useRouter();
const auth = useAuthStore();
const pricing = ref<AlbumInterface | null>(null);
const library = useLibraryStore();
const reel = usePreviewReelStore();
const playlists = usePlaylistsStore();
const player = usePlayerStore();
const album = ref<ListeningAlbum | null>(null);
const albumPalette = useAlbumPalette(() => album.value?.id, () => album.value?.cover, () => pricing.value || undefined);
useSupportPage(() => album.value && ({ path: `/album/${album.value.id}`, title: album.value.title }));
const { image: coverImage, ready: coverReady, failed: coverFailed, reveal: revealCover, fail: failCover } = useImageReveal(() => album.value?.cover);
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
const subscriptions = useSubscriptionsStore();
const subscribed = computed(() => Boolean(subscriptions.values[String(album.value?.id)]));
const subscribing = computed(() => Boolean(subscriptions.pending[String(album.value?.id)]));
const copied = ref(false);
const chapterList = ref<HTMLElement | null>(null);
const primaryAction = ref<HTMLElement>();
let copyTimer: ReturnType<typeof setTimeout> | undefined;
const activeTab = ref<'chapters' | 'intro'>('chapters');
const related = computed(() => album.value?.demo ? demoAlbums.filter(item => item.id !== album.value?.id).slice(0, 4) : []);
const saved = computed(() => library.saved.some(item => item.id === album.value?.id));
const isCurrentAlbum = computed(() => Boolean(album.value && player.album && String(player.album.id) === String(album.value.id)));
const isCurrentAlbumPlaying = computed(() => isCurrentAlbum.value && player.playing);
const firstUnlockedIndex = computed(() => chapters.value.findIndex(chapter => !chapter.locked));
const firstLockedChapter = computed(() => chapters.value.find(chapter => chapter.locked && chapter.accessState !== 'UNAVAILABLE'));
const hasLockedChapters = computed(() => Boolean(firstLockedChapter.value));
const isPerTrack = computed(() => pricing.value?.priceType === '0201');
const pricingLabel = computed(() => !pricing.value ? '' : pricing.value.payType === '0101' ? '免费收听' : pricing.value.payType === '0102' ? 'VIP 免费' : isPerTrack.value ? '单曲付费' : '整专辑付费');
const priceText = computed(() => pricing.value?.price == null || !Number.isFinite(Number(pricing.value.price)) ? '—' : Number(pricing.value.price).toFixed(2));
const pricingSummary = computed(() => {
  if (!pricing.value) return '';
  if (pricing.value.payType === '0101') return '所有公开声音免费收听。';
  const trial = Number(pricing.value.tracksForFree || 0);
  return `${pricing.value.payType === '0102' ? '有效会员免费，非会员可余额购买' : '余额购买'}${isPerTrack.value ? '单曲' : '整专辑'} · 原价 ¥${priceText.value}${trial > 0 ? ` · 前 ${trial} 曲免费试听` : ''}。实际金额以结算单为准。`;
});
const primaryLabel = computed(() => {
  if (isCurrentAlbumPlaying.value) return '暂停收听';
  if (isCurrentAlbum.value && player.chapter) return '继续收听';
  if (album.value?.demo) return demoAudioUrl ? '体验播放器' : '仅供离线展示';
  if (firstUnlockedIndex.value >= 0) return chapters.value[firstUnlockedIndex.value]?.accessState === 'PREVIEW' ? '播放免费试听' : '开始收听';
  if (hasLockedChapters.value) return pricing.value?.payType === '0102' ? '开通 VIP 解锁' : '解锁收听';
  return '暂无可播放声音';
});
const primaryDisabled = computed(() => isCurrentAlbum.value && player.chapter ? player.loading : loading.value || chapterLoading.value || !chapters.value.length || (!hasLockedChapters.value && firstUnlockedIndex.value < 0) || Boolean(album.value?.demo && !demoAudioUrl));
const isAdminPreview = computed(() => Boolean(pricing.value && (pricing.value.isOpen !== '1' || pricing.value.status !== '0301')));
const isCurrentChapter = (chapter: ListeningChapter) => isCurrentAlbum.value && String(player.chapter?.id) === String(chapter.id);

function focusChapters() {
  activeTab.value = 'chapters';
  chapterList.value?.scrollIntoView({ behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth', block: 'start' });
  chapterList.value?.focus({ preventScroll: true });
}

function handlePrimaryAction() {
  if (!album.value || primaryDisabled.value) return;
  if (isCurrentAlbum.value && player.chapter) { void player.toggle(); return; }
  if (firstUnlockedIndex.value >= 0) { playChapter(firstUnlockedIndex.value); return; }
  if (pricing.value?.payType === '0102') { void router.push('/membership'); return; }
  if (firstLockedChapter.value) purchaseChapter(firstLockedChapter.value);
}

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
  copied.value = false;
  clearTimeout(copyTimer);
  pricing.value = null;
  chapterPage.value = 1;
  chapterTotal.value = 0;
  chapterPages.value = 0;
  const demoAlbum = demoAlbums.find(item => item.id === id);
  if (demoAlbum) { album.value = demoAlbum; chapters.value = demoChapters(demoAlbum); chapterTotal.value = chapters.value.length; return; }
  if (!/^\d+$/.test(id) || !Number.isSafeInteger(Number(id)) || Number(id) < 1) { error.value = '专辑链接中的编号无效。'; return; }
  if (isDemoMode) { error.value = '当前演示中没有这张专辑，真实专辑将在内容服务接通后提供。'; return; }
  loading.value = true;
  try {
    const response = await albumsService.getAlbumDetail(id);
    if (version !== loadVersion) return;
    const detail = response.data;
    const info = detail.albumInfo;
    pricing.value = info;
    album.value = { id: info.id, title: info.albumTitle, creator: detail.announcer?.nickname || '创作者资料暂缺', creatorId: detail.announcer?.id, category: detail.baseCategoryView.category1Name, cover: info.coverUrl, description: info.albumIntro, count: info.includeTrackCount, demo: false, payType: info.payType, priceType: info.priceType };
    const subscription = async () => {
      if (!auth.isAuthenticated) return;
      try {
        await subscriptions.load(Number(info.id));
      } catch { }
    };
    if (version !== loadVersion) return;
    await Promise.all([subscription(), loadChapters(1)]);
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
    chapters.value = response.data.records.map(track => ({ ...contentVisual(track), coverUrl: track.coverUrl, id: track.trackId, title: track.trackTitle, duration: track.mediaDuration, locked: track.playable === undefined ? track.isShowPaidMark : !track.playable, accessState: track.accessState, accessLabel: track.accessLabel, status: track.status, isOpen: track.isOpen }));
  } catch (failure) { if (version === chapterVersion) chapterError.value = failure instanceof Error ? failure.message : '章节读取失败'; }
  finally { if (version === chapterVersion) chapterLoading.value = false; }
}

function playChapter(index: number) {
  if (!album.value || chapterLoading.value || loading.value) return;
  const chapter = chapters.value[index];
  if (!chapter) return;
  if (chapter.accessState === 'UNAVAILABLE') { library.notify(chapter.accessLabel || '内容暂不可用'); return; }
  if (chapter?.locked) {
    if (pricing.value?.payType === '0102') { library.notify('可通过列表上方开通 VIP，或使用该声音的余额购买入口解锁。'); return; }
    purchaseChapter(chapter);
    return;
  }
  if (isCurrentChapter(chapter)) { void player.toggle(); return; }
  const available = chapters.value.filter(item => !item.locked);
  const position = available.findIndex(item => item.id === chapter?.id);
  if (position >= 0) player.playAlbum(album.value, available, position, album.value.demo ? undefined : { page: chapterPage.value, pageSize: chapterPageSize, pages: chapterPages.value });
}

async function subscribe() {
  if (!album.value || subscribing.value) return;
  if (album.value.demo) { library.toggleSaved(album.value); return; }
  if (!localStorage.getItem('token')) { library.loginOpen = true; return; }
  const version = loadVersion;
  const id = album.value.id;
  try {
    await subscriptions.toggle(Number(id));
    if (version !== loadVersion || album.value?.id !== id) return;
    library.notify(subscribed.value ? '已订阅专辑' : '已取消订阅');
  }
  catch (failure) { if (version === loadVersion) library.notify(failure instanceof Error ? failure.message : '订阅未完成'); }
}

function purchaseChapter(chapter: ListeningChapter) {
  if (!album.value || chapter.accessState === 'UNAVAILABLE') return;
  void router.push({ path: '/checkout', query: { itemType: pricing.value?.priceType === '0201' ? '1002' : '1001', itemId: pricing.value?.priceType === '0201' ? chapter.id : album.value.id, albumId: album.value.id } });
}

async function copyLink() {
  const version = loadVersion;
  try {
    await navigator.clipboard.writeText(location.href);
    if (version !== loadVersion) return;
    copied.value = true;
    clearTimeout(copyTimer);
    copyTimer = setTimeout(() => { copied.value = false; }, 1800);
    library.notify('专辑链接已复制');
  }
  catch { if (version === loadVersion) library.notify('当前浏览器暂不支持复制链接'); }
}

watch([() => route.params.id, () => auth.profile?.id, () => auth.token], () => { activeTab.value = 'chapters'; void load(); }, { immediate: true });
onBeforeUnmount(() => { loadVersion++; chapterVersion++; clearTimeout(copyTimer); });
</script>

<template>
  <ContentSkeleton v-if="loading && !album" variant="album" label="正在加载专辑与章节目录" />
  <ContentUnavailable v-if="error" title="这张专辑暂不可用" :message="error" retryable @retry="load" />
  <div v-if="album" class="album-page">
    <nav class="breadcrumbs" aria-label="面包屑"><RouterLink to="/">发现</RouterLink><AppIcon name="ChevronRight" :size="13" /><RouterLink to="/categories">{{ album.category || '专辑' }}</RouterLink><AppIcon name="ChevronRight" :size="13" /><span>{{ album.title }}</span></nav>
    <section class="album-hero-banner" aria-labelledby="album-title">
      <MediaHeroBackdrop :url="pricing?.heroBgUrl" :type="pricing?.heroBgType" :album-id="album.id" :cover="coverFailed ? '' : album.cover" :theme-color="pricing?.themeColor" :sticky-color="pricing?.stickyColor" />
      <div class="album-hero-inner">
        <div class="album-hero-cover">
          <template v-if="album.cover && !coverFailed">
            <ContentSkeleton v-if="!coverReady" variant="cover" label="正在加载专辑封面" />
            <img ref="coverImage" :src="album.cover" :alt="album.title" :class="{ 'is-ready': coverReady }" @load="revealCover" @error="failCover" />
          </template>
          <div v-else class="album-cover-fallback"><AppIcon name="AudioLines" :size="42" /><span>{{ album.title }}</span></div>
        </div>
        <div class="album-hero-copy">
          <span class="eyebrow">{{ album.demo ? '界面演示' : '专辑' }}<template v-if="album.category"> / {{ album.category }}</template></span>
          <h1 id="album-title">{{ album.title }}</h1>
          <p v-if="album.description" class="album-hero-description">{{ album.description }}</p>
          <div class="album-hero-facts">
            <RouterLink v-if="album.creatorId" class="album-creator-link" :to="`/creator/${album.creatorId}`"><AppIcon name="User" :size="15" />{{ album.creator }}</RouterLink>
            <span v-else>{{ album.creator }}</span>
            <span aria-hidden="true">·</span><span>{{ album.demo ? '演示专辑' : `${album.count} 个声音` }}</span>
            <span v-if="pricing" class="album-pricing-tag">{{ pricingLabel }}</span>
          </div>
        </div>
      </div>
    </section>
    <div class="album-hero-actions">
      <button ref="primaryAction" class="primary-button album-primary-action" :class="{ 'primary-play': firstUnlockedIndex >= 0 || isCurrentAlbum }" :disabled="primaryDisabled" :aria-label="primaryLabel" :title="primaryLabel" @click="handlePrimaryAction"><AppIcon :name="isCurrentAlbumPlaying ? 'Pause' : hasLockedChapters && firstUnlockedIndex < 0 ? 'Lock' : 'Play'" :size="24" /><span v-if="firstUnlockedIndex < 0 && !isCurrentAlbum">{{ primaryLabel }}</span></button>
      <ReelPreviewButton :cover="album.cover" :disabled="loading" @click="reel.showAlbum(album)" />
      <button class="secondary-button" :class="{ active: album.demo ? saved : subscribed }" :disabled="subscribing || loading" :aria-pressed="album.demo ? saved : subscribed" @click="subscribe"><AppIcon :name="(album.demo ? saved : subscribed) ? 'Check' : 'Plus'" :size="18" />{{ subscribing ? '正在更新…' : album.demo ? saved ? '已加入本地书架' : '加入本地书架' : subscribed ? '已订阅' : '订阅专辑' }}</button>
      <button class="secondary-button" @click="playlists.choose(album)"><AppIcon :name="playlists.contains(album) ? 'Check' : 'Library'" :size="18" />{{ playlists.contains(album) ? '管理收录书架' : '收录到书架' }}</button>
      <button class="icon-button album-share" :aria-label="copied ? '专辑链接已复制' : '复制专辑链接'" :title="copied ? '已复制' : '复制专辑链接'" @click="copyLink"><AppIcon :name="copied ? 'Check' : 'MoreHorizontal'" /></button>
    </div>
    <p v-if="pricingSummary" class="album-pricing-summary">{{ pricingSummary }}</p>
    <p v-if="album.demo" class="demo-notice"><AppIcon name="Headphones" :size="16" />{{ demoAudioUrl ? '本专辑为界面演示，配置的演示音源不是书籍正文。' : '本专辑仅供界面展示，未配置演示音源。' }}收藏仅保存在本地，不产生服务端订阅或购买记录。</p>
    <p v-if="isAdminPreview" class="soft-note">管理预览 · {{ pricing?.isOpen !== '1' ? '专辑未公开' : '专辑审核未通过' }}，普通听众不可访问。</p>
    <DetailStickyBar :title="album.title" :target="primaryAction" :sticky-color="albumPalette.stickyColor" :playing="isCurrentAlbumPlaying" :disabled="primaryDisabled" :action-label="primaryLabel" :icon="hasLockedChapters && firstUnlockedIndex < 0 ? 'Lock' : 'Play'" @play="handlePrimaryAction" />
    <div class="album-stage-grid">
      <section ref="chapterList" class="album-main" tabindex="-1" aria-label="专辑内容">
        <nav class="album-tabs" aria-label="专辑内容切换"><button :class="{ selected: activeTab === 'chapters' }" :aria-pressed="activeTab === 'chapters'" @click="activeTab = 'chapters'">章节目录<span>{{ chapterLoading ? '…' : chapterTotal }}</span></button><button :class="{ selected: activeTab === 'intro' }" :aria-pressed="activeTab === 'intro'" @click="activeTab = 'intro'">专辑介绍</button></nav>
        <Transition name="album-pane" mode="out-in">
        <div v-if="activeTab === 'chapters'" key="chapters" class="album-chapters" :aria-busy="chapterLoading">
          <div v-if="hasLockedChapters && !chapterLoading && !chapterError" class="album-unlock-strip">
            <AppIcon name="Lock" :size="17" />
            <p>{{ pricing?.payType === '0102' ? '部分声音需有效会员或余额购买后收听。' : isPerTrack ? '可单独购买喜欢的声音，试听内容仍可直接播放。' : '余额购买专辑后，可收听其中已公开的声音。' }}</p>
            <div class="album-unlock-links">
              <RouterLink v-if="pricing?.payType === '0102'" to="/membership">开通 VIP</RouterLink>
              <button v-if="isPerTrack" @click="focusChapters">选择声音购买</button>
              <button v-else-if="firstLockedChapter" @click="purchaseChapter(firstLockedChapter)">余额购买专辑</button>
            </div>
          </div>
          <p v-if="chapterError" class="error-panel" role="alert">{{ chapterError }} <button @click="loadChapters(requestedChapterPage)">重新加载</button></p>
          <div class="album-track-heading" aria-hidden="true"><span>#</span><span></span><span>声音</span><span>时长 / 权限</span></div>
          <ContentSkeleton v-if="chapterLoading" variant="rows" :count="6" label="正在读取章节" />
          <template v-else>
            <ContextMenu v-for="(chapter, index) in chapters" :key="chapter.id" :items="[{ label: '播放', disabled: chapter.locked || player.loading, run: () => playChapter(index) }, { label: '加入队列', disabled: chapter.locked, run: () => player.enqueue(album!, chapter) }, { label: '查看声音', run: () => { router.push(`/track/${chapter.id}`); } }]">
            <div class="album-track-row" :class="{ 'is-current': isCurrentChapter(chapter), 'is-playing': isCurrentChapter(chapter) && player.playing, 'is-locked': chapter.locked }">
              <button class="album-track-index" :disabled="chapter.accessState === 'UNAVAILABLE' || player.loading || Boolean(album.demo && !demoAudioUrl)" :aria-label="`${chapter.accessState === 'UNAVAILABLE' ? '暂不可用' : chapter.locked ? '解锁' : isCurrentChapter(chapter) && player.playing ? '暂停' : '播放'}：${chapter.title}`" @click="playChapter(index)">
                <span class="chapter-number">{{ String((chapterPage - 1) * chapterPageSize + index + 1).padStart(2, '0') }}</span>
                <PlayingIndicator v-if="isCurrentChapter(chapter) && player.playing && !chapter.locked" />
                <AppIcon :name="chapter.locked ? 'Lock' : isCurrentChapter(chapter) && player.playing ? 'Pause' : 'Play'" :size="16" />
              </button>
              <RouterLink class="album-track-cover" :to="`/track/${chapter.id}`" :aria-label="`查看声音：${chapter.title}`"><img v-if="album.cover && !coverFailed" :src="album.cover" alt="" width="40" height="40" loading="lazy" decoding="async" @error="failCover" /><AppIcon v-else name="AudioLines" :size="18" /></RouterLink>
              <div class="album-track-content">
                <RouterLink class="album-track-title" :to="`/track/${chapter.id}`">{{ chapter.title }}</RouterLink>
                <div class="album-track-labels"><AccessBadge v-if="!album.demo" :state="chapter.accessState" :label="chapter.accessLabel" :pay-type="pricing?.payType" :price-type="pricing?.priceType" /><small v-else>界面演示 · 非书籍正文</small><small v-if="chapter.isOpen === '0' || chapter.status && chapter.status !== '0501'">{{ chapter.isOpen === '0' ? '未公开' : '' }} {{ chapter.status && chapter.status !== '0501' ? '审核未通过' : '' }}</small></div>
              </div>
              <div class="album-track-tail"><span class="album-track-duration">{{ chapter.duration ? formatTime(chapter.duration) : '—' }}</span><AiPageHelpButton v-if="chapter.locked && !album.demo" label="收听条件" :topic="{ kind: 'access', title: chapter.title, state: chapter.accessState, label: chapter.accessLabel, albumId: album.id, trackId: chapter.id, priceType: pricing?.priceType }" /><button v-if="chapter.locked && chapter.accessState !== 'UNAVAILABLE'" class="album-row-unlock" :aria-label="`余额购买${isPerTrack ? chapter.title : '专辑'}`" @click="purchaseChapter(chapter)">{{ isPerTrack ? '购买本曲' : '购买专辑' }}</button></div>
            </div></ContextMenu>
            <p v-if="!chapters.length" class="empty-copy">暂时没有可播放的章节。</p>
          </template>
          <PaginationControls v-if="!album.demo" :page="chapterPage" :page-size="chapterPageSize" :total="chapterTotal" :disabled="chapterLoading || loading" label="个声音" @change="loadChapters" />
        </div>
        <div v-else key="intro" class="album-long-intro"><span class="eyebrow">专辑介绍</span><h2>关于《{{ album.title }}》</h2><p>{{ album.description || '创作者尚未补充专辑介绍。' }}</p><p v-if="album.demo">这些文字和章节仅用于演示内容平台的页面布局。</p></div>
        </Transition>
      </section>
      <aside class="album-info-card" aria-labelledby="album-info-title"><span class="eyebrow">专辑档案</span><h2 id="album-info-title">关于这张专辑</h2><p>{{ album.description || '创作者尚未补充专辑介绍。' }}</p><dl><div><dt>分类</dt><dd>{{ album.category || '暂无分类' }}</dd></div><div><dt>声音</dt><dd>{{ album.count ?? chapterTotal }} 个</dd></div><template v-if="pricing"><div><dt>收听方式</dt><dd>{{ pricingLabel }}</dd></div><div v-if="pricing.payType !== '0101'"><dt>{{ isPerTrack ? '单曲原价' : '专辑原价' }}</dt><dd>¥{{ priceText }}</dd></div></template></dl><RouterLink v-if="album.creatorId" class="album-creator-link" :to="`/creator/${album.creatorId}`"><AppIcon name="User" :size="16" />{{ album.creator }}<AppIcon name="ArrowRight" :size="15" /></RouterLink><p v-else class="album-info-footer">{{ album.demo ? '演示内容仅保存在本地。' : album.creator }}</p></aside>
    </div>
    <section v-if="related.length" class="content-section"><header class="section-heading"><h2>下一段旅程，从这里开始</h2><RouterLink to="/categories">更多好声音<AppIcon name="ArrowRight" :size="16" /></RouterLink></header><div class="album-grid related-grid"><AlbumCard v-for="item in related" :key="item.id" :album="item" compact /></div></section>
  </div>
</template>

<style scoped>
.album-page { min-width: 0; }
.album-hero-banner { position: relative; isolation: isolate; overflow: hidden; border-radius: var(--radius-panel); background: var(--input-bg); }
.album-hero-inner { position: relative; z-index: 1; display: flex; align-items: flex-end; gap: clamp(20px, 3cqi, 30px); min-height: clamp(248px, 28cqi, 276px); padding: clamp(20px, 2.4cqi, 24px); }
.album-hero-cover { position: relative; flex: 0 0 auto; width: clamp(144px, 20cqi, 228px); aspect-ratio: 1; overflow: hidden; border-radius: var(--radius-sm); background: var(--surface-elevated); }
.album-hero-cover > img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; opacity: 0; transition: opacity var(--motion-reveal) ease; }
.album-hero-cover > img.is-ready { opacity: 1; }
.album-hero-cover :deep(.content-skeleton) { margin: 0; width: 100%; height: 100%; }
.album-cover-fallback { display: flex; flex-direction: column; justify-content: center; align-items: center; gap: 18px; height: 100%; padding: 20px; text-align: center; color: var(--muted); }
.album-cover-fallback span { display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; overflow-wrap: anywhere; font-size: 13px; }
.album-hero-copy { flex: 1; min-width: 0; }
.album-hero-copy h1 { margin: 12px 0; font-size: var(--text-display); font-weight: 800; line-height: 1.12; letter-spacing: -.03em; overflow-wrap: anywhere; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.album-hero-description { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; max-width: 44em; margin: 14px 0; color: var(--muted); font-size: 14px; line-height: 1.7; }
.album-hero-facts, .album-hero-actions, .album-creator-link { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; }
.album-hero-facts { color: var(--muted); font-size: 12px; }
.album-creator-link { width: fit-content; max-width: 100%; color: var(--text); font-weight: 600; overflow-wrap: anywhere; }
.album-creator-link:hover, .album-track-title:hover { text-decoration: underline; text-underline-offset: 3px; }
.album-pricing-tag { padding: 4px 9px; border: 1px solid var(--border-default); border-radius: var(--radius-pill); color: var(--text); background: var(--input-bg); font-size: 11px; }
.album-hero-actions { margin-top: 24px; gap: 12px; }
.album-primary-action.primary-play { width: 56px; height: 56px; min-height: 56px; padding: 0; border-radius: 50%; flex-shrink: 0; }
.album-hero-actions .primary-button, .album-hero-actions .secondary-button { min-height: 44px; border-radius: var(--radius-pill); }
.album-share { flex-shrink: 0; border-radius: var(--radius-round); }
.album-pricing-summary { margin: 18px 0 0; color: var(--muted); font-size: 12px; line-height: 1.8; }
.album-stage-grid { display: grid; grid-template-columns: minmax(0, 1fr) 280px; gap: 28px; margin-top: 32px; align-items: start; }
.album-main { min-width: 0; scroll-margin-top: 90px; }
.album-main:focus { outline: none; }
.album-main:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.album-tabs { display: flex; gap: 24px; margin-bottom: 22px; border-bottom: 1px solid var(--border-subtle); }
.album-tabs button { display: flex; align-items: center; gap: 8px; padding: 0 0 14px; border: 0; border-bottom: 2px solid transparent; background: transparent; color: var(--muted); font-size: 14px; font-weight: 600; }
.album-tabs button:hover { color: var(--text); }
.album-tabs button.selected { border-bottom-color: var(--primary); color: var(--text); }
.album-tabs button span { padding: 2px 7px; border-radius: var(--radius-pill); background: var(--surface-elevated); font-size: 11px; color: var(--muted); }
.album-unlock-strip { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 22px; padding: 14px 16px; background: var(--surface-elevated); border-radius: var(--radius-md); }
.album-unlock-strip > svg { flex-shrink: 0; color: var(--muted); }
.album-unlock-strip p { flex: 1 1 210px; margin: 0; font-size: 12px; color: var(--muted); line-height: 1.7; }
.album-unlock-links { display: flex; flex-wrap: wrap; gap: 14px; }
.album-unlock-links a, .album-unlock-links button { padding: 0; border: 0; background: none; color: var(--text); font-size: 12px; font-weight: 600; }
.album-unlock-links a:hover, .album-unlock-links button:hover { color: var(--primary); }
.album-track-heading, .album-track-row { display: grid; grid-template-columns: 24px 40px minmax(0, 1fr) auto; gap: 16px; align-items: center; }
.album-track-heading { padding: 0 12px 12px; border-bottom: 1px solid var(--border-subtle); font-size: 11px; color: var(--muted); }
.album-track-heading > :last-child { text-align: right; }
.album-track-row { min-height: 56px; padding: 8px 16px; border-radius: 4px; transition: background-color var(--dur-fast) var(--ease-spotify); }
.album-track-row:hover, .album-track-row:focus-within { background: var(--surface-row-hover); }
.album-track-row.is-current { background: var(--surface-row-selected); }
.album-track-row.is-current .album-track-title, .album-track-row.is-current .album-track-index { color: var(--primary); }
.album-track-index { display: grid; place-items: center; min-width: 32px; min-height: 32px; padding: 0; border: 0; background: transparent; color: var(--muted); font-size: 12px; font-variant-numeric: tabular-nums; }
.album-track-index > * { grid-area: 1 / 1; }
.album-track-index > svg { opacity: 0; }
.album-track-row:hover .album-track-index > .chapter-number, .album-track-row:focus-within .album-track-index > .chapter-number, .album-track-row.is-current .album-track-index > .chapter-number { opacity: 0; }
.album-track-row:hover .album-track-index > svg, .album-track-row:focus-within .album-track-index > svg, .album-track-row.is-current .album-track-index > svg { opacity: 1; }
.album-track-row.is-playing:not(:hover):not(:focus-within) .album-track-index > svg { opacity: 0; }
.album-track-row:hover .playing-indicator, .album-track-row:focus-within .playing-indicator { opacity: 0; }
.album-track-cover { display: grid; place-items: center; width: 40px; height: 40px; border-radius: 4px; overflow: hidden; background: var(--surface-elevated); color: var(--muted); }
.album-track-cover img { width: 100%; height: 100%; object-fit: cover; }
.album-track-index:disabled { cursor: not-allowed; }
.album-track-content { min-width: 0; }
.album-track-title { display: block; width: fit-content; max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--text); font-size: 16px; font-weight: 600; line-height: 1.4; }
.album-track-row.is-locked .album-track-title { color: var(--muted); }
.album-track-labels { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-top: 3px; color: var(--muted); }
.album-track-labels small { font-size: 10px; }
.album-track-labels :deep(.access-badge) { border-color: transparent; padding: 2px 5px; border-radius: var(--radius-xs); font-size: 10px; }
.album-track-tail { display: flex; align-items: center; justify-content: flex-end; gap: 12px; }
.album-track-duration { flex-shrink: 0; color: var(--muted); font-size: 14px; font-variant-numeric: tabular-nums; white-space: nowrap; text-align: right; }
.album-row-unlock { padding: 5px 10px; border: 1px solid var(--border-default); border-radius: var(--radius-pill); background: transparent; color: var(--muted); font-size: 11px; white-space: nowrap; transition: color var(--motion-hover); }
.album-row-unlock:hover { color: var(--text); border-color: var(--border-interactive); }
.album-long-intro { padding: 12px 4px 28px; }
.album-long-intro h2 { margin: 12px 0 20px; font-size: 22px; overflow-wrap: anywhere; }
.album-long-intro p { max-width: 44em; color: var(--muted); font-size: 16px; line-height: 1.7; white-space: pre-wrap; overflow-wrap: anywhere; }
.album-info-card { position: sticky; top: 84px; min-width: 0; padding: 24px; background: var(--surface-elevated); border-radius: var(--radius-panel); }
.album-info-card h2 { margin: 12px 0; font-size: 19px; }
.album-info-card > p { color: var(--muted); font-size: 12px; line-height: 1.9; white-space: pre-wrap; overflow-wrap: anywhere; }
.album-info-card dl { display: grid; gap: 14px; margin: 22px 0; padding: 20px 0; border-block: 1px solid var(--border-subtle); font-size: 12px; }
.album-info-card dl > div { display: flex; justify-content: space-between; gap: 18px; }
.album-info-card dt { color: var(--muted); }
.album-info-card dd { margin: 0; text-align: right; overflow-wrap: anywhere; }
.album-info-card .album-creator-link { font-size: 12px; }
.album-info-footer { margin-bottom: 0; }
.album-pane-enter-active, .album-pane-leave-active { transition: opacity var(--motion-view) ease, transform var(--motion-view) ease; }
.album-pane-enter-from { opacity: 0; transform: translateY(5px); }
.album-pane-leave-to { opacity: 0; transform: translateY(-5px); }
.album-page :is(button, a):focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
@media (max-width: 1120px) {
  .album-stage-grid { grid-template-columns: minmax(0, 1fr); }
  .album-info-card { position: static; }
}
@media (max-width: 720px) {
  .album-hero-inner { flex-direction: column; align-items: flex-start; gap: 22px; padding: 22px 18px; }
  .album-hero-cover { width: 156px; }
  .album-hero-copy { width: 100%; }
  .album-hero-copy h1 { font-size: clamp(28px, 7vw, 40px); }
  .album-hero-actions { gap: 8px; }
  .album-hero-actions .primary-button, .album-hero-actions .secondary-button { padding-inline: 16px; font-size: 12px; }
  .album-stage-grid { gap: 24px; margin-top: 24px; }
  .album-track-row, .album-track-heading { grid-template-columns: 24px 32px minmax(0, 1fr) auto; gap: 8px; padding-inline: 4px; }
  .album-track-cover { width: 32px; height: 32px; }
  .album-track-title { font-size: 13px; }
  .album-track-tail { flex-direction: column; align-items: flex-end; gap: 8px; }
  .album-info-card { padding: 20px; }
}
@media (hover: none) {
  .album-track-index > .chapter-number { opacity: 0; }
  .album-track-index > svg { opacity: 1; }
}
@media (prefers-reduced-motion: reduce) {
  .album-pane-enter-active, .album-pane-leave-active, .album-hero-cover > img, .album-track-row, .album-row-unlock { transition: none; }
  .album-pane-enter-from, .album-pane-leave-to { transform: none; }
}
@container main-canvas (max-width:900px){.album-stage-grid{grid-template-columns:minmax(0,1fr);gap:24px}.album-info-card{position:static}}
@container main-canvas (max-width:600px){.album-hero-inner{align-items:flex-start;flex-direction:column;gap:20px}.album-hero-cover{width:144px}.album-track-heading,.album-track-row{grid-template-columns:24px 40px minmax(0,1fr) auto;gap:8px;padding-inline:8px}.album-track-tail{flex-direction:column;align-items:flex-end;gap:6px}.album-row-unlock{padding:5px 8px}.album-hero-actions{gap:10px}}
@media(min-width:721px){.album-track-row{padding-block:0}.album-track-index>*{transition:opacity var(--motion-fast) var(--ease-spotify)}}
@media(prefers-reduced-motion:reduce){.album-track-index>*{transition:none}}
</style>
