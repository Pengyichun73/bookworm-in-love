<script setup lang="ts">
import { contentVisual } from '../utils/contentVisual';
import ContentUnavailable from '../components/ContentUnavailable.vue';
import AiPageHelpButton from '../components/ai/AiPageHelpButton.vue';
import { useSupportPage } from '../composables/usePageSupport';
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { albumsService } from '../api';
import type { TrackDetailInterface } from '../api/albums/interfaces';
import { demoAlbums, demoChapters, type ListeningAlbum, type ListeningChapter } from '../data/catalog';
import { isDemoMode } from '../config';
import { usePlayerStore } from '../stores/player';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { usePlaylistsStore } from '../stores/playlists';
import { usePublishedTranscript } from '../composables/usePublishedTranscript';
import { useAlbumPalette } from '../composables/useAlbumPalette';
import { formatTime } from '../utils/storage';
import { isThemeColor } from '../utils/coverTheme';
import AppIcon from '../components/AppIcon.vue';
import AccessBadge from '../components/AccessBadge.vue';
import SyncedLyrics from '../components/SyncedLyrics.vue';
import TranscriptPanel from '../components/TranscriptPanel.vue';
import ListeningBackdrop from '../components/ListeningBackdrop.vue';
import MediaHeroBackdrop from '../components/MediaHeroBackdrop.vue';
import ListeningArtwork from '../components/ListeningArtwork.vue';
import ListeningSpectrum from '../components/ListeningSpectrum.vue';
import AlbumHeroBackdrop from '../components/AlbumHeroBackdrop.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import SeekControls from '../components/SeekControls.vue';
import ProgressSyncStatus from '../components/ProgressSyncStatus.vue';
import PlaybackSpeedControl from '../components/PlaybackSpeedControl.vue';
import PlaybackRemaining from '../components/PlaybackRemaining.vue';
import SleepTimerControl from '../components/SleepTimerControl.vue';
import SleepCountdown from '../components/SleepCountdown.vue';
import ListeningBookmarks from '../components/ListeningBookmarks.vue';
import ListeningResume from '../components/ListeningResume.vue';
import DetailStickyBar from '../components/DetailStickyBar.vue';
import { useSubscriptionsStore } from '../stores/subscriptions';
import { listeningScenes, useAppearanceStore, useListeningScene } from '../stores/appearance';
import { useImmersiveNowPlaying } from '../composables/useImmersiveNowPlaying';
import type { LyricsPosterSource } from '../utils/lyricsPoster';

const route = useRoute();
const router = useRouter();
const player = usePlayerStore();
const auth = useAuthStore();
const library = useLibraryStore();
const playlists = usePlaylistsStore();
const subscriptions = useSubscriptionsStore();
async function subscribeAlbum() {
  if (!album.value || album.value.demo) return;
  if (!auth.isAuthenticated) { library.loginOpen = true; return; }
  try { await subscriptions.toggle(Number(album.value.id)); }
  catch (failure) { library.notify(failure instanceof Error ? failure.message : '订阅更新失败'); }
}
async function copyEmbed() {
  try {
    const url = new URL(`/embed/track/${encodeURIComponent(String(route.params.id))}`, location.origin);
    await navigator.clipboard.writeText(`<iframe src="${url.href}" width="360" height="180" title="恋上听书声音卡片" loading="lazy"></iframe>`);
    library.notify('只读嵌入代码已复制；访问仍需通过站点 Access 验证。');
  } catch { library.notify('复制失败，请稍后重试。'); }
}
const appearance = useAppearanceStore();
const scene = useListeningScene(() => String(route.params.id));
const sceneName = computed(() => listeningScenes.find(item => item.id === scene.value)?.name);
const detail = ref<TrackDetailInterface | null>(null);
useSupportPage(() => detail.value && ({ path: `/track/${detail.value.trackId}`, title: detail.value.trackTitle }));
const album = ref<ListeningAlbum | null>(null);
const chapter = ref<ListeningChapter | null>(null);
const loading = ref(false);
const starting = ref(false);
const error = ref('');
const coverFailed = ref(false);
const albumTracks = ref<(ListeningChapter & { orderNum?: number })[]>([]);
const tracksError = ref('');
const preference = ref<'cover' | 'lyrics' | null>(null);
const immersiveNowPlaying = useImmersiveNowPlaying();
const creatorAvatar = ref('');
let version = 0;
let operation: AbortController | undefined;
let loadedSession = -1;
const current = computed(() => Boolean(chapter.value && String(player.chapter?.id) === String(chapter.value.id)));
const stageVisual = computed(() => detail.value || (current.value ? player.chapter : null));
const stagePlaybackActive = computed(() => current.value && player.playing && !player.loading && !immersiveNowPlaying.state.open);
const relatedTracks = computed(() => albumTracks.value.filter(item => String(item.id) !== String(chapter.value?.id)).slice(0, 6));
const subtitleTrackId = computed(() => detail.value?.playable ? detail.value.trackId : 0);
const { transcript, loading: lyricsLoading, error: lyricsError, reload: reloadLyrics } = usePublishedTranscript(subtitleTrackId, () => auth.token);
const hasLyrics = computed(() => Boolean(transcript.value?.available !== false && transcript.value?.cues.length));
const view = computed(() => preference.value || (hasLyrics.value ? 'lyrics' : 'cover'));
const cover = computed(() => detail.value?.coverUrl || chapter.value?.coverUrl || album.value?.cover || '');
const paletteCover = computed(() => {
  const visual = stageVisual.value;
  if (detail.value || (isThemeColor(visual?.themeColor) && isThemeColor(visual?.stickyColor))) return cover.value;
  return undefined;
});
const trackPalette = useAlbumPalette(() => chapter.value?.id, () => paletteCover.value, () => stageVisual.value || undefined);
const posterSource = computed<LyricsPosterSource | undefined>(() => detail.value?.playable && transcript.value?.available !== false && transcript.value?.revisionId
  ? { trackId: detail.value.trackId, revisionId: transcript.value.revisionId, title: detail.value.trackTitle, albumTitle: detail.value.albumTitle, sourceName: transcript.value.sourceName, cover: coverFailed.value ? '' : cover.value } : undefined);
const status = computed(() => album.value?.demo ? '演示音频 · 无正式字幕' : !detail.value?.playable ? '解锁后可查看字幕' : lyricsLoading.value ? '正在读取字幕' : lyricsError.value ? '字幕暂时无法读取' : hasLyrics.value ? '已审核字幕' : '暂无已审核字幕');
const duration = computed(() => current.value && player.duration ? player.duration : chapter.value?.duration || 0);
const seekable = computed(() => current.value && player.duration > 0);
const purchasePath = computed(() => ({ path: '/checkout', query: { albumId: detail.value?.albumId, itemType: detail.value?.priceType === '0201' ? '1002' : '1001', itemId: detail.value?.priceType === '0201' ? detail.value.trackId : detail.value?.albumId } }));
const createdDate = computed(() => {
  if (!detail.value?.createTime) return '';
  const date = new Date(detail.value.createTime);
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleDateString('zh-CN');
});

async function load() {
  const request = ++version;
  operation?.abort();
  operation = new AbortController();
  const { signal } = operation;
  const id = String(route.params.id);
  detail.value = null;
  const retainStage = loadedSession === auth.sessionRevision && String(player.chapter?.id) === id && String(chapter.value?.id) === id;
  if (!retainStage) { album.value = null; chapter.value = null; }
  coverFailed.value = false;
  creatorAvatar.value = '';
  error.value = '';
  albumTracks.value = [];
  tracksError.value = '';
  loading.value = true;
  for (const candidate of demoAlbums) {
    const match = demoChapters(candidate).find(item => String(item.id) === id);
    if (match) { album.value = candidate; chapter.value = match; albumTracks.value = demoChapters(candidate).slice(0, 7).map((item, i) => ({ ...item, orderNum: i + 1 })); loading.value = false; return; }
  }
  if (isDemoMode || !/^\d+$/.test(id) || !Number.isSafeInteger(Number(id)) || Number(id) < 1) {
    error.value = '这段声音不存在或当前内容服务尚未连接。'; loading.value = false; return;
  }
  try {
    const response = await albumsService.getTrackDetail(Number(id), { signal });
    if (request !== version) return;
    const value = response.data;
    if (value.trackId !== Number(id)) throw new Error('返回的声音与当前页面不一致，请重新加载。');
    detail.value = value;
    album.value = { id: value.albumId, title: value.albumTitle, cover: value.albumCoverUrl || '', description: value.albumIntro || '', creator: '', category: '', count: 0, demo: false, payType: value.payType, priceType: value.priceType || undefined };
    chapter.value = { ...contentVisual(value), coverUrl: value.coverUrl || value.albumCoverUrl, id: value.trackId, title: value.trackTitle, duration: value.mediaDuration || 0, locked: !value.playable, accessState: value.accessState, accessLabel: value.accessLabel };
    loadedSession = auth.sessionRevision;
    void loadAlbum(value.albumId, request, signal);
    void loadAlbumTracks(value.albumId, request);
    if (auth.isAuthenticated) void subscriptions.load(value.albumId).catch(() => {});
  } catch (failure) { if (request === version) error.value = failure instanceof Error ? failure.message : '声音资料暂时无法加载'; }
  finally { if (request === version) loading.value = false; }
}

async function loadAlbum(id: number, request: number, signal: AbortSignal) {
  try {
    const response = await albumsService.getAlbumDetail(id, { signal });
    if (request !== version || !album.value) return;
    album.value.cover = response.data.albumInfo.coverUrl || album.value.cover;
    album.value.creator = response.data.announcer?.nickname || '';
    album.value.creatorId = response.data.announcer?.id;
    creatorAvatar.value = response.data.announcer?.avatarUrl || '';
    album.value.category = response.data.baseCategoryView?.category1Name || '';
    album.value.count = response.data.albumInfo.includeTrackCount;
  } catch { }
}

async function loadAlbumTracks(id: number, request = version) {
  tracksError.value = '';
  try {
    const response = await albumsService.getAlbumTrackList({ albumId: id, page: 1, limit: 7 }, operation?.signal);
    if (request !== version) return;
    albumTracks.value = response.data.records.map(track => ({
      id: track.trackId, title: track.trackTitle, orderNum: track.orderNum, duration: track.mediaDuration,
      locked: track.playable === undefined ? track.isShowPaidMark : !track.playable,
      accessLabel: track.accessLabel, accessState: track.accessState,
    }));
  } catch (failure) { if (request === version) tracksError.value = failure instanceof Error ? failure.message : '同专辑声音暂时无法加载'; }
}

async function playRelated(chapterId: number | string) {
  if (!album.value) return;
  const available = relatedTracks.value.filter(item => !item.locked);
  const index = available.findIndex(item => item.id === chapterId);
  if (index >= 0) await player.playAlbum(album.value, available, index);
}

async function play() {
  if (!album.value || !chapter.value || chapter.value.locked || starting.value) return;
  starting.value = true;
  try {
    if (current.value) await player.toggle();
    else {
      const queued = player.queueEntries.find(entry => String(entry.chapter.id) === String(chapter.value?.id) && String((entry.album ?? player.album)?.id) === String(album.value!.id));
      if (queued) await player.playQueueEntry(queued.entryId);
      else if (album.value.demo) await player.playAlbum(album.value, demoChapters(album.value), demoChapters(album.value).findIndex(item => item.id === chapter.value?.id));
      else await player.playAlbum(album.value, [chapter.value]);
    }
  } finally { starting.value = false; }
}

async function share() {
  try { await navigator.clipboard.writeText(location.href); library.notify('声音链接已复制'); }
  catch { library.notify('复制失败，请复制浏览器地址栏中的链接。'); }
}

function selectView(mode: 'cover' | 'lyrics') {
  preference.value = mode;
  void router.replace({ query: { ...route.query, view: mode } });
}
function selectScene(event: Event) {
  const selected = listeningScenes.find(item => item.id === (event.target as HTMLSelectElement).value);
  if (selected) appearance.select(selected.id);
}
function toggleSceneMode() {
  if (appearance.mode === 'random') appearance.select(scene.value);
  else appearance.mode = 'random';
}

function enterImmersive(event: MouseEvent) {
  if (!current.value || !player.chapter) return;
  player.queueOpen = false;
  void immersiveNowPlaying.show({ trackKey: String(player.chapter.id), artistAvatarUrl: creatorAvatar.value, initialMode: view.value }, event.currentTarget as HTMLElement);
}

watch([() => route.params.id, () => auth.token], () => { void load(); }, { immediate: true });
onBeforeUnmount(() => { version++; operation?.abort(); });
watch([() => route.params.id, () => route.query.view], () => { preference.value = route.query.view === 'lyrics' || route.query.view === 'cover' ? route.query.view : null; }, { immediate: true });
watch(() => player.chapter?.id, (next, previous) => {
  if (next && previous && route.name === 'track-detail' && String(route.params.id) === String(previous)) void router.replace({ name: 'track-detail', params: { id: String(next) }, query: route.query });
});
</script>

<template>
  <ContentSkeleton v-if="loading && !chapter" variant="track" label="正在打开声音详情" />
  <ContentUnavailable v-else-if="error" title="这段声音暂不可用" :message="error" retryable @retry="load" />
  <div v-else-if="album && chapter" class="track-page" :aria-busy="loading" :inert="loading">
    <nav class="track-breadcrumb" aria-label="面包屑"><RouterLink :to="`/album/${album.id}`"><AppIcon name="ArrowLeft" :size="15" />{{ album.title }}</RouterLink><span>声音详情</span></nav>
    <header class="track-heading">
      <AlbumHeroBackdrop :album-id="album.id" :cover="paletteCover" :theme-color="stageVisual?.themeColor" :sticky-color="stageVisual?.stickyColor" />
      <div class="track-hero-art"><img v-if="cover && !coverFailed" fetchpriority="high" :src="cover" :alt="chapter.title" @error="coverFailed = true" /><AppIcon v-else name="AudioLines" :size="64" /></div><div class="track-hero-copy"><span class="track-kind">{{ album.demo ? '演示音频' : '音频' }}</span><h1>{{ chapter.title }}</h1><p><strong v-if="album.creator">{{ album.creator }}<span class="track-dot">·</span></strong><RouterLink :to="`/album/${album.id}`">{{ album.title }}</RouterLink><span class="track-dot">·</span>{{ duration ? formatTime(duration) : '时长暂缺' }}<span class="track-dot">·</span>{{ album.demo ? '演示音频' : detail?.accessLabel || '正在更新收听条件' }}</p></div>
    </header>
    <div class="track-primary-toolbar"><button class="track-main-play" :disabled="starting || chapter.locked" :aria-label="current && player.playing ? '暂停当前声音' : '播放当前声音'" @click="play"><AppIcon :name="starting || current && player.loading ? 'LoaderCircle' : current && player.playing ? 'Pause' : 'Play'" :size="25" :class="{ spin: starting || current && player.loading }" /></button><button class="icon-button track-save-album" :aria-label="playlists.contains(album, chapter) ? '管理当前声音的收录书架' : '收录当前声音到书架'" :title="playlists.contains(album, chapter) ? '已收录 · 点击管理' : '收录当前声音到书架'" @click="playlists.choose(album, chapter)"><AppIcon :name="playlists.contains(album, chapter) ? 'Check' : 'Plus'" :size="25" /></button><button class="icon-button" aria-label="复制声音链接" title="复制声音链接" @click="share"><AppIcon name="MoreHorizontal" :size="25" /></button><span class="track-toolbar-status"><AppIcon v-if="current && player.playing" name="AudioLines" :size="15" />{{ current && player.playing ? '正在播放' : current ? '已暂停' : '声音详情' }}</span></div>
    <div class="track-creator-access"><AccessBadge v-if="detail" :state="detail.accessState" :label="detail.accessLabel" :pay-type="detail.payType" :price-type="detail.priceType || undefined" /><RouterLink v-if="album.creatorId" class="text-link" :to="`/creator/${album.creatorId}`"><AppIcon name="User" :size="14" />{{ album.creator }} 的主页</RouterLink></div>
    <DetailStickyBar :title="chapter.title" :sticky-color="trackPalette.stickyColor" :playing="current && player.playing" :disabled="starting || chapter.locked" @play="play" />
    <div class="track-listening-tools">
      <SeekControls :enabled="current" />
      <PlaybackSpeedControl v-if="current" />
      <PlaybackRemaining v-if="current" />
      <SleepTimerControl v-if="current" /><SleepCountdown v-if="current" />
      <button v-if="!album.demo" class="text-link" :disabled="subscriptions.pending[String(album.id)]" :aria-pressed="Boolean(subscriptions.values[String(album.id)])" @click="subscribeAlbum">{{ subscriptions.values[String(album.id)] ? '已订阅专辑' : '订阅专辑' }}</button>
      <button class="text-link" @click="copyEmbed">复制嵌入卡片</button>
    </div>
    <ProgressSyncStatus v-if="current" />
    <ListeningResume :album="album" :chapter="chapter" />
    <ListeningBookmarks :album="album" :chapter="chapter" />
    <div class="track-layout">
      <section class="track-stage" :class="{ 'show-lyrics': view === 'lyrics' && hasLyrics }" aria-label="声音封面与字幕" tabindex="-1">
        <ListeningBackdrop v-if="!stageVisual?.canvasUrl" :scene="scene" :cover="coverFailed ? '' : cover" :motion="appearance.motion" :active="stagePlaybackActive" :lyrics="view === 'lyrics' && hasLyrics" />
        <MediaHeroBackdrop class="track-canvas-backdrop" :url="detail?.playable ? stageVisual?.canvasUrl : null" :type="stageVisual?.canvasType" :poster="stageVisual?.canvasPosterUrl" :loop-mode="stageVisual?.canvasLoopMode" :pending="loading" :identity="chapter.id" :album-id="album.id" :cover="paletteCover" :theme-color="stageVisual?.themeColor" :sticky-color="stageVisual?.stickyColor" :active="stagePlaybackActive" :class="{ 'canvas-empty': !loading && !stageVisual?.canvasUrl }" />
        <header class="stage-toolbar"><span class="track-subtitle-state"><AppIcon :name="hasLyrics ? 'Mic' : 'AudioLines'" :size="14" />{{ status }}</span><div class="stage-view-actions"><div class="track-view-switch" role="group" aria-label="显示模式"><button :aria-pressed="view === 'cover'" @click="selectView('cover')">封面</button><button :aria-pressed="view === 'lyrics'" @click="selectView('lyrics')">歌词</button></div><button type="button" class="stage-immersive-toggle" :disabled="!current" aria-label="展开当前播放全屏视图" :title="current ? '展开当前播放视图' : '请先播放当前声音，再展开沉浸视图'" @click="enterImmersive"><AppIcon name="Maximize2" :size="18" /></button></div></header>
        <ContentSkeleton v-if="view === 'lyrics' && lyricsLoading" class="stage-lyrics-skeleton" variant="lyrics" label="正在读取已发布字幕" />
        <SyncedLyrics v-else-if="view === 'lyrics' && hasLyrics" variant="detail" :cues="transcript!.cues" :position="current ? player.position : 0" :connected="current" :seekable="seekable" :poster-source="posterSource" @seek="player.seek" />
        <div v-else class="track-cover-stage">
          <ListeningArtwork class="track-large-cover" :scene="scene" :cover="coverFailed ? '' : cover" :title="chapter.title" :active="current && player.playing && !player.loading" :motion="appearance.motion" @error="coverFailed = true" />
          <div class="cover-caption"><span v-if="current && player.playing" class="track-playing-label"><AppIcon name="AudioLines" :size="15" />正在播放</span><h2>{{ chapter.title }}</h2><p>{{ album.creator || album.title }}</p></div>
          <p v-if="lyricsLoading" class="stage-note" role="status">正在读取已发布字幕…</p>
          <div v-else-if="lyricsError" class="stage-note" role="alert"><p>{{ lyricsError }}</p><button @click="reloadLyrics">重新读取字幕</button></div>
          <p v-else-if="view === 'lyrics' && !hasLyrics" class="stage-note">{{ detail && !detail.playable ? '字幕沿用声音的收听权限，请先解锁。' : '暂无已审核字幕，先让封面陪你听。' }}</p>
          <button v-else-if="hasLyrics" class="stage-lyrics-link" @click="selectView('lyrics')">打开滚动歌词<AppIcon name="ArrowUpRight" :size="14" /></button>
        </div>
        <footer class="stage-atmosphere"><span><i aria-hidden="true"></i>{{ sceneName }}<small>{{ appearance.mode === 'random' ? '随机氛围' : '固定氛围' }}</small></span><RouterLink to="/settings#listening-appearance"><AppIcon name="Settings" :size="13" />背景设置</RouterLink><div class="stage-scene-tools"><select :value="scene" aria-label="收听场景（选择后固定使用）" @change="selectScene"><option v-for="item in listeningScenes" :key="item.id" :value="item.id">{{ item.name }}</option></select><button type="button" :aria-pressed="appearance.mode === 'random'" :aria-label="appearance.mode === 'random' ? '关闭随机，固定当前场景' : '启用随机场景'" @click="toggleSceneMode"><AppIcon name="RotateCw" :size="13" />随机</button><small>动态随当前播放</small></div></footer>
        <ListeningSpectrum :track-id="chapter.id" />
      </section>
      <aside class="track-information">
        <AiPageHelpButton v-if="detail && chapter.locked" label="为什么这段声音不能听？" :topic="{ kind: 'access', title: detail.trackTitle, state: detail.accessState, label: detail.accessLabel, trackId: detail.trackId, albumId: detail.albumId, priceType: detail.priceType }" />
        <section v-if="chapter.locked" class="track-action-card"><span class="eyebrow">收听权限</span><p class="track-access-copy">{{ detail?.accessLabel }}</p><div class="track-unlock"><RouterLink v-if="!auth.isAuthenticated" to="/login">登录账号</RouterLink><RouterLink v-if="detail?.payType === '0102'" to="/membership">查看会员权益</RouterLink><RouterLink :to="purchasePath">查看余额购买</RouterLink></div></section>
        <section class="track-about-card"><h2>关于这段声音</h2><p class="track-description">{{ detail?.trackIntro || (album.demo ? '此声音仅用于播放器体验，不是书籍正文。' : '暂未填写声音简介。') }}</p><dl><template v-if="album.creator"><dt>创作者</dt><dd>{{ album.creator }}</dd></template><dt>时长</dt><dd>{{ duration ? formatTime(duration) : '暂缺' }}</dd><template v-if="album.category"><dt>分类</dt><dd>{{ album.category }}</dd></template><template v-if="createdDate"><dt>收录时间</dt><dd>{{ createdDate }}</dd></template><dt>字幕</dt><dd>{{ status }}</dd></dl><p v-if="transcript?.sourceName" class="track-transcript-source">字幕来源：{{ transcript.sourceName }}</p><TranscriptPanel v-if="detail?.playable" :track-id="detail.trackId" :track-title="chapter.title" trigger-label="字幕与审核" /></section>
        <RouterLink class="track-album-card" :to="`/album/${album.id}`"><img v-if="album.cover" :src="album.cover" alt="" /><span><small>所属专辑</small><strong>{{ album.title }}</strong><small v-if="album.count">{{ album.count }} 个声音</small></span><AppIcon name="ChevronRight" :size="16" /></RouterLink>
        <div v-if="current && player.chapters.length > 1" class="track-queue-actions"><span>当前队列 · {{ player.chapters.length }} 个声音</span><button @click="player.queueOpen = true">查看队列<AppIcon name="ListMusic" :size="15" /></button></div>
      </aside>
    </div>
    <section v-if="relatedTracks.length || tracksError" class="track-related"><header><div><h2>来自同一专辑</h2><p>{{ album.title }}</p></div><RouterLink :to="`/album/${album.id}`">查看完整目录<AppIcon name="ArrowRight" :size="14" /></RouterLink></header><p v-if="tracksError" class="error-panel" role="alert">{{ tracksError }} <button @click="loadAlbumTracks(Number(album.id))">重新加载</button></p><template v-else><div class="track-list-head"><span>#</span><span>标题</span><span>专辑</span><AppIcon name="Clock" :size="15" /></div><div v-for="item in relatedTracks" :key="item.id" class="track-list-row" :class="{ selected: String(player.chapter?.id) === String(item.id) }"><button class="track-list-play" :disabled="item.locked" :aria-label="`播放${item.title}`" @click="playRelated(item.id)"><span>{{ item.orderNum ?? '—' }}</span><AppIcon :name="item.locked ? 'Lock' : String(player.chapter?.id) === String(item.id) && player.playing ? 'AudioLines' : 'Play'" :size="16" /></button><RouterLink class="track-list-title" :to="`/track/${item.id}`"><strong>{{ item.title }}</strong><small>{{ item.accessLabel || (album.demo ? '演示声音' : album.creator) }}</small></RouterLink><RouterLink class="track-list-album" :to="`/album/${album.id}`">{{ album.title }}</RouterLink><span class="track-list-duration">{{ item.duration ? formatTime(item.duration) : '—' }}</span></div></template></section>
  </div>
</template>

<style scoped>
.track-canvas-backdrop{transition:opacity 550ms ease}.track-canvas-backdrop.canvas-empty{opacity:0}@media(prefers-reduced-motion:reduce){.track-canvas-backdrop{transition:none}}
.track-listening-tools{display:flex;align-items:center;gap:16px;flex-wrap:wrap;margin-bottom:18px}
.stage-lyrics-skeleton{position:relative;z-index:1;flex:1;min-height:0}
.track-creator-access{display:flex;align-items:center;gap:16px;margin-bottom:18px;flex-wrap:wrap;font-size:12px}
.track-heading{position:relative;isolation:isolate;overflow:hidden;color:#fff}.track-hero-art,.track-hero-copy{position:relative;z-index:1}
.track-page{max-width:1440px;margin:0 auto}.track-breadcrumb{display:flex;align-items:center;justify-content:space-between;gap:20px;color:var(--muted);font-size:11px;margin-bottom:30px}.track-breadcrumb a{display:flex;align-items:center;gap:8px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.track-breadcrumb a:hover{color:var(--text)}.track-breadcrumb>span{white-space:nowrap;color:var(--subdued)}
.track-heading{display:flex;align-items:flex-end;gap:25px;padding:32px 28px;border-radius:15px 15px 0 0;background:#14161a;min-height:270px}.track-hero-art{width:192px;height:192px;flex-shrink:0;display:grid;place-items:center;color:#ffffff9a;background:#ffffff0b;border-radius:5px;overflow:hidden;box-shadow:0 15px 32px #0005}.track-hero-art img{width:100%;height:100%;object-fit:cover}.track-hero-copy{min-width:0}.track-kind{font-size:12px;font-weight:600}.track-heading h1{font-size:clamp(28px,4.6vw,72px);letter-spacing:-.055em;font-weight:800;line-height:1.08;margin:14px 0 20px;overflow-wrap:anywhere}.track-heading p{font-size:12px;color:#ffffffb8;line-height:1.9}.track-heading p strong{font-weight:650;color:#fff}.track-heading p>a:hover{text-decoration:underline}.track-dot{margin:0 8px;color:#ffffff80}.track-primary-toolbar{display:flex;align-items:center;gap:23px;padding:24px 4px;margin-bottom:6px;background:transparent}.track-save-album{width:29px;height:29px;border:2px solid var(--muted);border-radius:50%;color:var(--muted)}.track-save-album:hover{color:var(--text);border-color:var(--text)}.track-toolbar-status{margin-left:auto;display:flex;gap:7px;align-items:center;color:var(--muted);font-size:11px}.track-layout{display:grid;grid-template-columns:minmax(0,1fr) 290px;gap:22px;align-items:start}
.track-stage{height:650px;max-height:calc(100dvh - 220px);min-height:430px;border:1px solid var(--line);border-radius:18px;overflow:hidden;position:relative;isolation:isolate;display:flex;flex-direction:column;background:#0e1014;color:#fff}.track-stage>.stage-toolbar,.track-stage>.track-cover-stage,.track-stage>.stage-atmosphere,.track-stage>:deep(.lyrics-reader){position:relative;z-index:1}.stage-toolbar{padding:20px 24px;display:flex;align-items:center;justify-content:space-between;gap:14px;flex-shrink:0;border-bottom:1px solid #ffffff0c}.track-subtitle-state{display:flex;align-items:center;gap:7px;color:#ffffffb0;font-size:10px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.track-view-switch{display:flex;border:1px solid #ffffff22;border-radius:20px;padding:3px;gap:3px}.track-view-switch button{padding:5px 12px;border-radius:16px;font-size:10px;color:#ffffff9c}.track-view-switch button[aria-pressed=true]{background:#fff;color:#111;font-weight:700}
.stage-atmosphere{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:center;gap:10px 12px;padding:12px 24px;border-top:1px solid #ffffff12;color:#ffffffb8;font-size:10px;flex-shrink:0}.stage-atmosphere>span,.stage-atmosphere>a{display:flex;align-items:center;gap:7px}.stage-atmosphere i{width:5px;height:5px;border-radius:50%;background:#ffffffa6;box-shadow:0 0 9px #ffffff40}.stage-atmosphere small{font-size:9px;color:#ffffff80;padding-left:3px}.stage-atmosphere>a{padding:4px 0;color:#ffffffbf}.stage-atmosphere>a:hover{color:#fff}.stage-atmosphere :is(a,button,select):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.stage-scene-tools{grid-column:1/-1;display:flex;align-items:center;gap:8px;min-width:0}.stage-scene-tools select{flex:1;min-width:0;max-width:240px;background:var(--surface-overlay);color:var(--text);border:1px solid var(--line);border-radius:16px;padding:6px 9px;font:inherit;min-height:32px}.stage-scene-tools option{background:var(--surface-overlay);color:var(--text)}.stage-scene-tools button{display:flex;align-items:center;gap:5px;flex-shrink:0;min-height:32px;padding:6px 10px;border:1px solid var(--line);border-radius:16px;color:var(--text)}.stage-scene-tools button[aria-pressed=true]{background:var(--text);color:var(--bg)}.stage-scene-tools small{white-space:nowrap}.stage-atmosphere>span{min-width:0;flex-wrap:wrap}
.track-stage :deep(.lyrics-reader){flex:1;min-height:0}.track-cover-stage{flex:1;min-height:0;overflow-y:auto;display:flex;flex-direction:column;align-items:center;justify-content:safe center;gap:22px;padding:26px 32px}.track-large-cover{width:min(100%,350px);aspect-ratio:1;flex-shrink:0;min-height:0;max-height:350px;border-radius:8px;overflow:hidden;box-shadow:0 22px 50px #0006}.cover-caption{text-align:center;max-width:100%}.cover-caption h2{font-size:19px;letter-spacing:-.025em;line-height:1.5;margin-bottom:6px;overflow-wrap:anywhere}.cover-caption p{font-size:12px;color:#ffffffa6}.track-playing-label{display:inline-flex;align-items:center;gap:5px;color:var(--primary);font-size:10px;margin-bottom:8px}.stage-note{color:#ffffffb0;text-align:center;font-size:11px;line-height:1.8;overflow-wrap:anywhere}.stage-note button,.stage-lyrics-link{display:inline-flex;align-items:center;gap:5px;color:#fff;font-size:11px;padding:8px 12px;border:1px solid #ffffff35;border-radius:20px;margin-top:6px}
.track-information{display:grid;gap:16px}.track-action-card,.track-about-card{background:var(--surface);padding:22px;border:1px solid var(--line-soft);border-radius:14px}.track-action-card>.eyebrow{font-size:10px;color:var(--muted)}.track-play-action{display:flex;align-items:center;gap:15px;margin-top:16px}.track-main-play{display:grid;place-items:center;background:var(--primary);color:var(--on-primary);width:54px;height:54px;flex-shrink:0;border-radius:50%;transition:transform .18s}.track-main-play:hover:not(:disabled){transform:scale(1.05)}.track-main-play:disabled{background:var(--raised);color:var(--muted);cursor:default}.track-play-action strong{font-size:13px;line-height:1.5}.track-play-action small{display:block;font-size:10px;color:var(--muted);margin-top:6px;line-height:1.6}.track-unlock{display:flex;flex-wrap:wrap;gap:12px;font-size:11px;color:var(--primary);margin-top:16px}
.track-about-card h2{font-size:15px;margin-bottom:16px}.track-description{font-size:12px;line-height:1.9;white-space:pre-wrap;color:var(--muted);overflow-wrap:anywhere;max-height:230px;overflow-y:auto}.track-about-card dl{display:grid;grid-template-columns:64px 1fr;gap:12px 14px;font-size:11px;border-top:1px solid var(--line);margin-top:20px;padding-top:20px;line-height:1.6}.track-about-card dt{color:var(--muted)}.track-about-card dd{margin:0;overflow-wrap:anywhere}.track-transcript-source{font-size:10px;color:var(--muted);margin:16px 0;overflow-wrap:anywhere}.track-about-card :deep(.transcript-toggle){font-size:11px;margin-top:16px;padding:7px 12px;border-radius:18px}.track-album-card{display:flex;gap:12px;align-items:center;padding:14px;border:1px solid var(--line);border-radius:12px;min-width:0}.track-album-card>img{width:54px;height:54px;object-fit:cover;border-radius:5px}.track-album-card>span{min-width:0;flex:1}.track-album-card strong{display:block;font-size:12px;line-height:1.6;margin:3px 0;overflow-wrap:anywhere}.track-album-card small{font-size:10px;color:var(--muted)}.track-album-card:hover{background:var(--surface)}.track-queue-actions{display:flex;align-items:center;justify-content:space-between;gap:10px;font-size:10px;color:var(--muted);padding:4px}.track-queue-actions button{display:flex;align-items:center;gap:5px;color:var(--text)}
.track-page button:focus-visible,.track-page a:focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
.track-access-copy{font-size:13px;line-height:1.8;margin-top:12px}.track-related{margin-top:36px}.track-related>header{display:flex;align-items:center;justify-content:space-between;gap:20px;margin-bottom:22px}.track-related h2{font-size:22px;letter-spacing:-.03em}.track-related header p{font-size:12px;color:var(--muted);margin-top:6px}.track-related header>a{display:flex;gap:6px;align-items:center;font-size:11px;color:var(--muted)}.track-list-head,.track-list-row{display:grid;grid-template-columns:28px minmax(0,1.4fr) minmax(0,1fr) 45px;gap:16px;align-items:center;padding:12px 16px;font-size:12px}.track-list-head{border-bottom:1px solid var(--line);color:var(--muted);font-size:10px;margin-bottom:6px}.track-list-head>svg{justify-self:end}.track-list-row{border-radius:5px;min-height:64px}.track-list-row:hover{background:var(--raised)}.track-list-row.selected .track-list-title strong{color:var(--primary)}.track-list-play{position:relative;display:grid;place-items:center;min-height:30px;color:var(--muted)}.track-list-play svg{display:none}.track-list-row:hover .track-list-play span,.track-list-play:focus-visible span{display:none}.track-list-row:hover .track-list-play svg,.track-list-play:focus-visible svg{display:block}.track-list-title{min-width:0}.track-list-title strong{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:13px}.track-list-title small{display:block;color:var(--muted);font-size:11px;margin-top:5px}.track-list-title:hover strong,.track-list-album:hover{text-decoration:underline}.track-list-album{color:var(--muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-size:11px}.track-list-duration{color:var(--muted);font-variant-numeric:tabular-nums;justify-self:end;font-size:11px}
@media(max-width:1050px){.track-layout{grid-template-columns:minmax(0,1fr) 250px;gap:16px}.track-action-card,.track-about-card{padding:17px}.track-cover-stage{padding:24px}.track-heading h1{font-size:42px}.track-hero-art{width:155px;height:155px}.track-heading{min-height:240px;padding:26px 22px}}
@media(max-width:800px){.track-layout{grid-template-columns:1fr}.track-stage{height:590px;max-height:none;min-height:0}.track-information{grid-template-columns:1fr 1fr}.track-action-card{grid-column:1/-1}.track-about-card{grid-row:span 2}.track-breadcrumb{margin-bottom:22px}.track-heading h1{font-size:29px}.track-heading{margin-bottom:22px}.track-cover-stage{padding:24px}.track-large-cover{width:min(100%,320px)}.stage-toolbar{padding:16px 20px}}
@media(max-width:480px){.track-stage{height:560px;border-radius:13px}.track-information{grid-template-columns:1fr}.track-about-card{grid-row:auto}.track-heading{flex-direction:column;align-items:stretch;padding:26px 20px;gap:22px}.track-hero-art{align-self:center;width:176px;height:176px}.track-heading h1{font-size:30px;margin-bottom:14px}.track-heading p{font-size:11px}.track-primary-toolbar{padding:20px 0;gap:20px}.track-large-cover{max-height:280px;width:min(100%,280px)}.cover-caption h2{font-size:17px}.track-cover-stage{gap:20px}.stage-toolbar{gap:8px;padding:14px}.track-subtitle-state{font-size:9px}.track-view-switch button{padding:5px 10px}.track-list-head,.track-list-row{grid-template-columns:24px minmax(0,1fr) 42px;padding:12px 4px;gap:10px}.track-list-head>span:nth-child(3),.track-list-album{display:none}.track-related h2{font-size:19px}}
.stage-view-actions{display:flex;align-items:center;gap:12px;flex-shrink:0}.stage-immersive-toggle{display:flex;align-items:center;justify-content:center;gap:7px;min-width:32px;min-height:32px;color:#ffffffb3;border-radius:50%;font-size:12px}.stage-immersive-toggle:hover:not(:disabled){color:#fff;background:#ffffff12}.stage-immersive-toggle:disabled{opacity:.4;cursor:not-allowed}.stage-immersive-toggle:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
@media(max-width:720px){.stage-view-actions{gap:6px}}
@media(prefers-reduced-motion:reduce){.track-main-play{transition:none}}
@media(min-width:721px){.track-heading{min-height:clamp(248px,28cqi,276px);padding:clamp(20px,2.4cqi,28px);border-radius:var(--radius-panel) var(--radius-panel) 0 0}.track-heading h1{font-size:var(--text-display);letter-spacing:-.03em;line-height:1.12;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}.track-hero-art{width:clamp(128px,20cqi,192px);height:auto;aspect-ratio:1;box-shadow:none}.track-stage{border-radius:var(--radius-panel)}.track-main-play{width:56px;height:56px}.track-list-row{min-height:56px}.track-list-title strong{font-size:16px;line-height:1.5}}
@container main-canvas (max-width:800px){.track-layout{grid-template-columns:minmax(0,1fr)}.track-information{display:grid;grid-template-columns:repeat(2,minmax(0,1fr))}.track-action-card{grid-column:1/-1}.stage-toolbar{flex-wrap:wrap;gap:12px}.track-stage{max-height:none}}
@container main-canvas (max-width:560px){.track-information{grid-template-columns:minmax(0,1fr)}.track-heading{align-items:flex-start;flex-direction:column}.track-list-head,.track-list-row{grid-template-columns:24px minmax(0,1fr) 48px;padding-inline:4px;gap:10px}.track-list-head>span:nth-child(3),.track-list-album{display:none}.stage-atmosphere{grid-template-columns:minmax(0,1fr)}.stage-atmosphere>a{justify-self:start}}
</style>
