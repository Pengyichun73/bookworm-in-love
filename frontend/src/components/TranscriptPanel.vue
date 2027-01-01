<script setup lang="ts">
import { computed, defineAsyncComponent, onBeforeUnmount, ref, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { usePlaylistsStore } from '../stores/playlists';
import { useRouter } from 'vue-router';
import { albumsService } from '../api';
import type { TrackDetailInterface } from '../api/albums/interfaces';
import { transcriptsService, type TranscriptCue, type TranscriptRevision } from '../api/transcripts';
import { useStudyFocusStore } from '../stores/studyFocus';
import { assistantOpen, detailsSuspended, hasTranscriptSidebar, notifyTranscriptPublished, useTranscriptSidebar, transcriptSidebarTab } from '../composables/useTranscriptSidebar';
import { formatTime } from '../utils/storage';
import SyncedLyrics from './SyncedLyrics.vue';
import AppIcon from './AppIcon.vue';
import ListeningBackdrop from './ListeningBackdrop.vue';
import MediaHeroBackdrop from './MediaHeroBackdrop.vue';
import ContentSkeleton from './ContentSkeleton.vue';
import { useAppearanceStore, useListeningScene } from '../stores/appearance';
import { hasModalOverlay, useOverlay } from '../composables/useOverlay';
import { useNowPlayingResize } from '../composables/useNowPlayingResize';
import PlayerSlider from './PlayerSlider.vue';
import ContextMenu from './ContextMenu.vue';
import NowPlayingCreator from './NowPlayingCreator.vue';
import type { PublicCreator } from '../api/creators';
import { useImmersiveNowPlaying } from '../composables/useImmersiveNowPlaying';
import OverlayBackdrop from './OverlayBackdrop.vue';
import type { LyricsPosterSource } from '../utils/lyricsPoster';
import type { TranscriptEditorDraft } from './TranscriptEditor.vue';
const TranscriptEditor = defineAsyncComponent(() => import('./TranscriptEditor.vue'));

const player = usePlayerStore();
const auth = useAuthStore();
const library = useLibraryStore();
const shelves = usePlaylistsStore();
const router = useRouter();
const immersiveNowPlaying = useImmersiveNowPlaying();
const creatorProfile = ref<PublicCreator | null>(null);
function enterImmersive() {
  if (!connected.value || !player.chapter) return;
  player.queueOpen = false;
  const profile = creatorProfile.value?.id === player.album?.creatorId ? creatorProfile.value : null;
  void immersiveNowPlaying.show({ trackKey: String(player.chapter.id), artistAvatarUrl: profile?.avatarUrl || '', artistIntro: profile?.intro || '' }, triggerEl.value);
}
const props = withDefaults(defineProps<{ trackId?: number; trackTitle?: string; triggerLabel?: string; followPlayback?: boolean }>(), { triggerLabel: '词', followPlayback: false });
const emit = defineEmits<{ published: [] }>();
const { id: panelId, open } = useTranscriptSidebar();
const focus = useStudyFocusStore();
const visiblePanel = computed(() => open.value && !detailsSuspended.value);
const automaticOpen = ref(false);
const manuallyDismissed = ref(false);
const panelSize = useNowPlayingResize();
const tab = transcriptSidebarTab;
const lyricsCollapsed = ref(false);
const lyricsExpanded = ref(false);
const metadata = ref<TrackDetailInterface | null>(null);
const metadataLoading = ref(false);
const cues = ref<TranscriptCue[]>([]);
const revisions = ref<TranscriptRevision[]>([]);
const canReview = ref(false);
const busy = ref(false);
const loading = ref(false);
const managementLoading = ref(false);
const previewLoading = ref(false);
const error = ref('');
const managementError = ref('');
const notice = ref('');
const source = ref('');
const rights = ref(false);
const selected = ref<File | null>(null);
const sourceName = ref('');
const publishedRevision = ref<number>();
const reviewReason = ref('');
const editorOpen = ref(false);
const editorLoading = ref(false);
const editorDraft = ref<TranscriptEditorDraft | null>(null);
const editorRevisionId = ref<number | ''>('');
type ManagementSection = 'upload' | 'local' | 'versions';
const managementSection = ref<ManagementSection>('upload');
const withdrawTarget = ref<number | null>(null);
const overflowRevision = ref<number | null>(null);
const editorDurationMs = computed(() => Math.trunc(Number(metadata.value?.mediaDuration || 0) * 1000));
let editorVersion = 0;
let editorIdentity = '';
let editorController: AbortController | undefined;
const previewing = ref(false);
const coverFailed = ref(false);
const triggerEl = ref<HTMLButtonElement>();
const panelEl = ref<HTMLElement>();
const overlay = useOverlay({ open: () => visiblePanel.value, close, panel: () => panelEl.value, trigger: () => triggerEl.value, initialFocus: () => panelEl.value, modal: 'mobile', dismissOutside: false, autoFocus: () => !automaticOpen.value });
const fileEl = ref<HTMLInputElement>();
const trackId = computed(() => props.trackId ?? (player.album?.demo ? 0 : Number(player.chapter?.id || 0)));
const appearance = useAppearanceStore();
const scene = useListeningScene(() => props.trackId ?? player.chapter?.id ?? 'none');
const connected = computed(() => trackId.value > 0 && trackId.value === Number(player.chapter?.id));
const canvasVisual = computed(() => metadata.value?.trackId === trackId.value ? metadata.value : null);
const hasCanvas = computed(() => canvasVisual.value?.playable === true && Boolean(canvasVisual.value.canvasUrl));
const displayedPlayerTrack = computed(() => props.trackId === undefined || connected.value);
const title = computed(() => props.trackTitle || metadata.value?.trackTitle || (displayedPlayerTrack.value ? player.chapter?.title : '') || '还没有选择声音');
const albumId = computed(() => metadata.value?.albumId || (displayedPlayerTrack.value ? player.album?.id : undefined));
const albumTitle = computed(() => metadata.value?.albumTitle || (displayedPlayerTrack.value ? player.album?.title : '') || '');
const cover = computed(() => metadata.value?.coverUrl || metadata.value?.albumCoverUrl || (displayedPlayerTrack.value ? player.album?.cover : '') || '');
const creator = computed(() => String(player.album?.id) === String(albumId.value) ? player.album?.creator || '' : '');
const description = computed(() => metadata.value?.trackIntro || '');
const duration = computed(() => connected.value && player.duration ? player.duration : metadata.value?.mediaDuration || 0);
const posterSource = computed<LyricsPosterSource | undefined>(() => !previewing.value && metadata.value?.playable && publishedRevision.value
  ? { trackId: trackId.value, revisionId: publishedRevision.value, title: title.value, albumTitle: albumTitle.value, sourceName: sourceName.value, cover: coverFailed.value ? '' : cover.value } : undefined);
const pending = computed(() => revisions.value.filter(item => item.status === 'pending').length);
const queue = computed(() => connected.value ? player.chapters.slice(player.chapterIndex + 1, player.chapterIndex + 4) : []);
const labels: Record<string, string> = { pending: '待审核', approved: '已发布', rejected: '已驳回', superseded: '旧版本', withdrawn: '已撤回' };
const savedAlbum = computed(() => connected.value && player.album && shelves.contains(player.album));
const actions = computed(() => [
  { label: '打开完整声音页', disabled: !trackId.value, run: () => { void router.push(`/track/${trackId.value}`); close(); } },
  { label: '打开所属专辑', disabled: !albumId.value, run: () => { void router.push(`/album/${albumId.value}`); close(); } },
  { label: savedAlbum.value ? '管理收录书架' : '收录专辑到书架', disabled: !connected.value || !player.album, run: () => { if (connected.value) shelves.choose(player.album); } },
  { label: '复制声音链接', disabled: !trackId.value, run: share },
  { label: '打开当前播放队列', disabled: !connected.value, run: () => { player.queueOpen = true; } },
]);
async function share() {
  if (!trackId.value) return;
  try { await navigator.clipboard.writeText(new URL(`/track/${trackId.value}`, location.origin).href); library.notify('声音链接已复制，访问仍需通过站点验证。'); }
  catch { library.notify('链接暂时无法复制，可以打开声音页后复制地址。'); }
}
function togglePanel() {
  if (detailsSuspended.value) {
    player.queueOpen = false;
    focus.closePanel();
    assistantOpen.value = false;
    manuallyDismissed.value = false;
    automaticOpen.value = false;
    open.value = true;
    return;
  }
  manuallyDismissed.value = open.value;
  automaticOpen.value = false;
  open.value = !open.value;
}
let generation = 0;

function valid(request: number, id: number) { return request === generation && id === trackId.value && open.value; }

async function loadManagement(id: number, request: number) {
  managementLoading.value = true;
  managementError.value = '';
  try {
    const response = await transcriptsService.submissions(id);
    if (!valid(request, id)) return;
    revisions.value = response.data.records;
    canReview.value = response.data.canReview;
  } catch (failure) {
    if (valid(request, id)) managementError.value = failure instanceof Error ? failure.message : '审核记录暂时无法读取';
  } finally { if (valid(request, id)) managementLoading.value = false; }
}

async function load() {
  const request = ++generation;
  const id = trackId.value;
  cues.value = [];
  revisions.value = [];
  metadata.value = null;
  sourceName.value = '';
  publishedRevision.value = undefined;
  canReview.value = false;
  previewing.value = false;
  coverFailed.value = false;
  error.value = '';
  managementError.value = '';
  managementLoading.value = false;
  loading.value = id > 0;
  metadataLoading.value = id > 0;
  if (!id) return;
  void albumsService.getTrackDetail(id).then(response => { if (valid(request, id)) metadata.value = response.data; }).catch(() => {}).finally(() => { if (valid(request, id)) metadataLoading.value = false; });
  if (auth.isAuthenticated) void loadManagement(id, request);
  try {
    const published = await transcriptsService.published(id);
    if (!valid(request, id)) return;
    cues.value = published.data.cues;
    sourceName.value = published.data.sourceName || '';
    publishedRevision.value = published.data.available === false ? undefined : published.data.revisionId;
  } catch (failure) {
    if (valid(request, id)) error.value = failure instanceof Error ? failure.message : '字幕暂时无法读取';
  } finally { if (valid(request, id)) loading.value = false; }
}

watch([trackId, () => auth.token], () => {
  editorIdentity = ''; editorVersion++; editorController?.abort(); editorLoading.value = false; editorOpen.value = false; editorDraft.value = null; editorRevisionId.value = '';
  generation++;
  lyricsCollapsed.value = false;
  creatorProfile.value = null;
  lyricsExpanded.value = false;
  cues.value = [];
  revisions.value = [];
  metadata.value = null;
  selected.value = null;
  publishedRevision.value = undefined;
  rights.value = false;
  source.value = '';
  reviewReason.value = '';
  managementSection.value = 'upload';
  withdrawTarget.value = null;
  overflowRevision.value = null;
  notice.value = '';
  if (fileEl.value) fileEl.value.value = '';
  if (open.value) void load();
}, { flush: 'sync' });
watch(open, visible => {
  if (visible) { tab.value = 'listening'; void load(); }
  else { panelSize.cancel(); generation++; editorVersion++; editorController?.abort(); editorLoading.value = false; editorOpen.value = false; }
});
watch([() => player.restorationRevision, () => player.playStartRevision], ([restored, started]) => {
  if (!props.followPlayback || !trackId.value || !(restored || started) || !matchMedia('(min-width:1200px)').matches || hasModalOverlay()) return;
  if (detailsSuspended.value || manuallyDismissed.value || (!open.value && hasTranscriptSidebar()) || open.value && tab.value === 'manage') return;
  automaticOpen.value = true;
  open.value = true;
}, { immediate: true, flush: 'post' });
watch(() => auth.sessionRevision, () => { open.value = false; manuallyDismissed.value = false; });

async function editCopy(kind: 'empty' | 'published' | 'revision', revisionId?: number) {
  if (!auth.isAuthenticated || !trackId.value || busy.value || editorLoading.value || editorDurationMs.value <= 0) return;
  if (kind === 'revision' && !revisions.value.some(item => item.id === revisionId)) return;
  if (editorDraft.value && !window.confirm('替换当前本页字幕编辑副本？服务端版本不会改变。')) return;
  const id = trackId.value;
  const request = generation;
  const version = ++editorVersion;
  const operation = new AbortController(); editorController = operation; editorLoading.value = true; managementError.value = '';
  try {
    let draft: TranscriptEditorDraft = { cues: [], source: '' };
    if (kind !== 'empty') {
      const response = kind === 'revision' ? await transcriptsService.preview(revisionId!, operation.signal) : await transcriptsService.published(id, operation.signal);
      if (!valid(request, id) || version !== editorVersion) return;
      if (response.data.trackId !== id || !Array.isArray(response.data.cues) || kind === 'published' && response.data.available === false) throw new Error('当前没有可复制的字幕，或版本对应声音不一致。');
      draft = { cues: response.data.cues.map(cue => ({ ...cue })), source: response.data.sourceName || '' };
    }
    if (!valid(request, id) || version !== editorVersion) return;
    editorIdentity = `${id}:${auth.token}`; editorDraft.value = draft; editorOpen.value = true;
  } catch (failure) { if (valid(request, id) && version === editorVersion) managementError.value = failure instanceof Error ? failure.message : '字幕副本读取失败'; }
  finally { if (version === editorVersion) { editorLoading.value = false; editorController = undefined; } }
}

function editorSubmitted(revisionId: number) {
  notice.value = `编辑副本已提交为审核版本 #${revisionId}，尚未发布。`;
  void loadManagement(trackId.value, generation);
}

function saveEditorDraft(draft: TranscriptEditorDraft) {
  if (auth.isAuthenticated && editorIdentity === `${trackId.value}:${auth.token}`) editorDraft.value = draft;
}

onBeforeUnmount(() => { editorIdentity = ''; generation++; editorVersion++; editorController?.abort(); });

function close() { manuallyDismissed.value = true; open.value = false; }
function manage() { tab.value = 'manage'; managementSection.value = 'upload'; }
function setSelectedFile(file: File | undefined) {
  if (!file) return;
  if (!/\.(lrc|srt|vtt)$/i.test(file.name)) { managementError.value = '仅支持 LRC、SRT 或 VTT 文件。'; return; }
  if (file.size > 1024 * 1024) { managementError.value = '字幕文件不能超过 1 MB。'; return; }
  selected.value = file;
  managementError.value = '';
}
function selectFile(event: Event) { setSelectedFile((event.target as HTMLInputElement).files?.[0]); }
function dropFile(event: DragEvent) { setSelectedFile(event.dataTransfer?.files?.[0]); }
function clearSelectedFile() { selected.value = null; if (fileEl.value) fileEl.value.value = ''; }

async function submit() {
  const id = trackId.value;
  if (!id || !selected.value || busy.value || !rights.value || !source.value.trim()) return;
  const request = generation;
  busy.value = true;
  managementError.value = '';
  notice.value = '';
  try {
    if (selected.value.size > 1024 * 1024) throw new Error('字幕文件不能超过 1 MB');
    await transcriptsService.submit(id, selected.value, source.value.trim(), rights.value);
    if (valid(request, id)) {
      notice.value = '已提交审核。通过后，这里就能跟着声音显示文字。';
      rights.value = false;
      clearSelectedFile();
      await loadManagement(id, request);
    }
  } catch (failure) { if (valid(request, id)) managementError.value = failure instanceof Error ? failure.message : '提交失败，请重试'; }
  finally { busy.value = false; }
}

async function preview(id: number) {
  if (previewLoading.value || busy.value) return;
  const currentTrack = trackId.value;
  const request = generation;
  previewLoading.value = true;
  try {
    const response = await transcriptsService.preview(id);
    if (!valid(request, currentTrack)) return;
    cues.value = response.data.cues;
    sourceName.value = response.data.sourceName || '';
    previewing.value = true;
    tab.value = 'listening';
    error.value = '';
  } catch (failure) { if (valid(request, currentTrack)) managementError.value = failure instanceof Error ? failure.message : '预览失败'; }
  finally { previewLoading.value = false; }
}

async function review(id: number, decision: string) {
  if (busy.value || !reviewReason.value.trim()) return;
  const currentTrack = trackId.value;
  const request = generation;
  busy.value = true;
  managementError.value = '';
  try {
    await transcriptsService.review(id, decision, reviewReason.value.trim());
    notifyTranscriptPublished(currentTrack);
    if (!valid(request, currentTrack)) return;
    emit('published');
    notice.value = '审核状态已保存。';
    await load();
  } catch (failure) { if (valid(request, currentTrack)) managementError.value = failure instanceof Error ? failure.message : '审核失败'; }
  finally { busy.value = false; }
}
</script>

<template>
  <OverlayBackdrop :visible="visiblePanel && overlay.modal.value && overlay.blocking.value" :layer="overlay.layer.value" />
  <button ref="triggerEl" class="transcript-toggle" :class="{ active: visiblePanel }" :aria-expanded="visiblePanel" :aria-controls="panelId" :aria-label="visiblePanel ? '收起声音详情与字幕侧栏' : '展开声音详情与字幕侧栏'" @click="togglePanel"><AppIcon :name="followPlayback ? visiblePanel ? 'PanelRightClose' : 'PanelRightOpen' : 'Mic'" :size="15" /><span>{{ triggerLabel }}</span></button>
  <Teleport to="body"><Transition name="sidebar-edge"><button v-if="followPlayback && trackId && !hasTranscriptSidebar() && !detailsSuspended && !hasModalOverlay()" type="button" class="sidebar-edge-open" :aria-controls="panelId" :aria-expanded="false" aria-label="展开声音详情侧栏" title="展开声音详情" @click="togglePanel"><AppIcon name="ChevronLeft" :size="18" /></button></Transition></Teleport>
  <Teleport to="body">
    <Transition name="transcript-slide">
      <aside v-if="open" v-show="visiblePanel" :id="panelId" ref="panelEl" class="transcript-panel" :inert="!visiblePanel" :style="{ ...overlay.style.value, ...panelSize.style.value }" role="dialog" :aria-modal="overlay.modal.value || undefined" :aria-labelledby="`${panelId}-heading`" tabindex="-1">
        <div class="now-playing-resizer" role="separator" tabindex="0" aria-label="调整声音详情宽度，左右键调整，Home 恢复" aria-orientation="vertical" :aria-controls="panelId" :aria-valuenow="panelSize.width.value" :aria-valuemin="290" :aria-valuemax="440" @pointerdown="panelSize.resize" @keydown="panelSize.keyboard" @dblclick="panelSize.reset"></div>
        <header class="transcript-header"><div><span class="sidebar-eyebrow">{{ connected && player.restoredPending ? 'READY TO RESUME' : connected && player.playing ? 'NOW PLAYING' : 'YOUR LISTENING SPACE' }}</span><strong :id="`${panelId}-heading`">{{ tab === 'manage' ? '字幕管理' : '声音详情' }}</strong></div><ContextMenu :items="actions"><template #trigger="{ open: openMenu, expanded }"><button type="button" class="sidebar-icon" aria-label="更多声音操作" aria-haspopup="menu" :aria-expanded="expanded" title="声音操作" @click="openMenu"><AppIcon name="MoreHorizontal" :size="18" /></button></template></ContextMenu><RouterLink v-if="trackId" class="sidebar-icon" :to="`/track/${trackId}`" aria-label="打开完整声音页" title="打开声音详情" @click="close"><AppIcon name="ArrowUpRight" :size="18" /></RouterLink><button type="button" class="sidebar-icon" :disabled="!connected" title="展开“当前播放”视图" aria-label="展开当前播放全屏视图" @click="enterImmersive"><AppIcon name="Maximize2" :size="16" /></button><button class="sidebar-icon" aria-label="关闭声音详情侧栏" title="收起声音详情" @click="close"><AppIcon name="PanelRightClose" :size="18" /></button></header>
        <div class="transcript-tabs" role="group" aria-label="字幕面板内容"><button :aria-pressed="tab === 'listening'" @click="tab = 'listening'">正在聆听</button><button :aria-pressed="tab === 'manage'" :disabled="!trackId" @click="manage">字幕管理<span v-if="pending" class="transcript-count">{{ pending }}</span></button></div>
        <div class="transcript-scroll">
          <p v-if="notice" class="transcript-notice" role="status"><AppIcon name="Check" :size="15" />{{ notice }}</p>
          <template v-if="tab === 'listening'">
            <section class="now-playing-card">
              <div class="sidebar-cover" :class="{ 'has-canvas': hasCanvas }">
                <img v-if="cover && !coverFailed" :src="cover" :alt="title" decoding="async" width="420" height="420" @error="coverFailed = true" />
                <div v-else class="sidebar-cover-empty"><AppIcon name="AudioLines" :size="60" /><span>把声音留在这里</span></div>
                <MediaHeroBackdrop class="sidebar-canvas" :class="{ 'canvas-empty': !metadataLoading && !hasCanvas }" :url="hasCanvas ? canvasVisual?.canvasUrl : null" :type="canvasVisual?.canvasType" :poster="canvasVisual?.canvasPosterUrl" :loop-mode="canvasVisual?.canvasLoopMode" :pending="metadataLoading" :identity="trackId" :album-id="albumId" :cover="cover" :theme-color="canvasVisual?.themeColor" :sticky-color="canvasVisual?.stickyColor" :active="visiblePanel && connected && player.playing && !player.loading && tab === 'listening'" />
                <span v-if="connected && (player.playing || player.restoredPending)" class="sidebar-playing"><AppIcon :name="player.restoredPending ? 'History' : 'AudioLines'" :size="13" />{{ player.restoredPending ? '接着上次的位置' : '正在播放' }}</span>
              </div>
              <div class="sidebar-track-heading"><div><RouterLink v-if="trackId" :to="`/track/${trackId}`" @click="close"><h2>{{ title }}</h2></RouterLink><h2 v-else>{{ title }}</h2><p>{{ creator || albumTitle || '选一段喜欢的声音，慢慢听。' }}</p></div><button v-if="connected" class="sidebar-round-play" :disabled="player.loading" :aria-label="player.playing ? '暂停当前声音' : '继续播放当前声音'" @click="player.toggle"><AppIcon :name="player.loading ? 'LoaderCircle' : player.playing ? 'Pause' : 'Play'" :size="18" :class="{ spin: player.loading }" /></button></div>
              <div v-if="connected" class="sidebar-track-actions"><button type="button" :disabled="!player.album" @click="shelves.choose(player.album)"><AppIcon name="Heart" :size="14" />{{ savedAlbum ? '管理收录书架' : '收藏专辑' }}</button><button type="button" @click="share"><AppIcon name="ArrowUpRight" :size="14" />复制链接</button></div>
            </section>
            <section v-if="connected" class="sidebar-progress" aria-label="当前声音时间轴"><div><span>{{ player.restoredPending ? '已载入上次进度 · 尚未播放' : player.playing ? '正在聆听' : '已暂停' }}</span><strong>{{ formatTime(player.position) }} / {{ formatTime(player.duration) }}</strong></div><PlayerSlider label="详情侧栏播放进度" :value="player.position" :max="player.duration" :disabled="!player.duration || player.loading" :reset-key="trackId" :format-value="formatTime" :read-live-value="player.readPosition" :live="player.playing" @commit="player.seek" /><p v-if="player.restoredPending">点击播放时会重新核对收听权限。</p></section>
            <section class="sidebar-lyrics-card" :class="{ 'with-lyrics': cues.length, 'preview-card': previewing, 'lyrics-expanded': lyricsExpanded, 'lyrics-collapsed': lyricsCollapsed }"><header><h3><AppIcon name="Mic" :size="16" />{{ previewing ? '版本预览' : '歌词与字幕' }}</h3><div class="sidebar-lyrics-actions"><button class="sidebar-icon" :aria-expanded="!lyricsCollapsed" :aria-controls="`${panelId}-lyrics`" :aria-label="lyricsCollapsed ? '展开歌词卡片' : '收起歌词卡片'" :title="lyricsCollapsed ? '展开歌词卡片' : '收起歌词卡片'" @click="lyricsCollapsed = !lyricsCollapsed"><AppIcon name="ChevronDown" :size="17" :class="{ 'collapse-chevron': !lyricsCollapsed }" /></button><RouterLink v-if="trackId" class="sidebar-icon" :to="{ path: `/track/${trackId}`, query: { view: 'lyrics' } }" aria-label="在主区域打开已发布歌词" title="在主区域打开已发布歌词" @click="close"><AppIcon name="Maximize2" :size="15" /></RouterLink></div></header>
              <ListeningBackdrop :scene="scene" :cover="coverFailed ? '' : cover" :motion="appearance.motion" :active="open && connected && player.playing && !player.loading && !lyricsCollapsed && tab === 'listening'" lyrics />
              <div v-show="!lyricsCollapsed" :id="`${panelId}-lyrics`" class="sidebar-lyrics-content">
              <ContentSkeleton v-if="loading" variant="lyrics" label="正在寻找已发布字幕" />
              <div v-else-if="error" class="sidebar-lyrics-empty" role="alert"><span class="sidebar-empty-icon"><AppIcon name="RotateCw" :size="25" /></span><h4>文字暂时没能抵达</h4><p>{{ error }}</p><button class="sidebar-light-button" @click="load">重新读取</button></div>
              <template v-else-if="cues.length"><p v-if="previewing" class="sidebar-preview-note">仅供预览，此版本尚不代表当前已发布字幕。<button @click="load">返回已发布版本</button></p><SyncedLyrics variant="panel" :cues="cues" :position="connected ? player.position : 0" :connected="connected" :seekable="connected && player.duration > 0" :poster-source="posterSource" @seek="player.seek" /><footer class="sidebar-lyrics-footer"><span>{{ sourceName ? `来源：${sourceName}` : '跟随音频时间轴' }}</span><button :aria-expanded="lyricsExpanded" @click="lyricsExpanded = !lyricsExpanded">{{ lyricsExpanded ? '收起' : '展开歌词' }}<AppIcon :name="lyricsExpanded ? 'Minimize2' : 'Maximize2'" :size="12" /></button></footer></template>
              <div v-else class="sidebar-lyrics-empty"><span class="sidebar-empty-icon"><AppIcon name="Mic" :size="27" /></span><h4>{{ !trackId ? '先放一段喜欢的声音' : pending ? '字幕正在等候审核' : '这一段，先听声音' }}</h4><p>{{ !trackId ? '开始收听后，封面与字幕会在这里陪着你。' : pending ? '已有字幕提交，审核通过后即可跟随播放滚动。' : '还没有已发布的字幕。先让封面陪你听，也可以为这段声音补上文字。' }}</p><button v-if="trackId" class="sidebar-light-button" @click="manage"><AppIcon :name="pending ? 'ShieldCheck' : 'Plus'" :size="15" />{{ pending ? '查看审核记录' : '添加歌词与字幕' }}</button><RouterLink v-else class="sidebar-light-button" to="/" @click="close">发现好声音<AppIcon name="ArrowUpRight" :size="14" /></RouterLink><small v-if="trackId">LRC / SRT / VTT · 审核后展示</small></div>
              </div>
            </section>
            <NowPlayingCreator v-if="connected && player.album?.creatorId" :creator-id="player.album.creatorId" @profile="creatorProfile = $event" />
            <section v-if="albumTitle || duration || description" class="sidebar-about-card"><header><h3>关于这段声音</h3><AppIcon name="Headphones" :size="16" /></header><p v-if="description" class="sidebar-description">{{ description }}</p><dl><template v-if="creator"><dt>创作者</dt><dd>{{ creator }}</dd></template><template v-if="duration"><dt>时长</dt><dd>{{ formatTime(duration) }}</dd></template><template v-if="albumTitle"><dt>所属专辑</dt><dd><RouterLink :to="`/album/${albumId}`" @click="close">{{ albumTitle }}<AppIcon name="ArrowUpRight" :size="12" /></RouterLink></dd></template></dl></section>
            <section v-if="queue.length" class="sidebar-queue-card"><header><h3>接下来播放</h3><button @click="player.queueOpen = true">打开队列</button></header><RouterLink v-for="item in queue" :key="item.id" class="sidebar-queue-item" :to="`/track/${item.id}`" @click="close"><AppIcon name="AudioLines" :size="16" /><span>{{ item.title }}</span><small>{{ item.duration ? formatTime(item.duration) : '—' }}</small></RouterLink></section>
          </template>
          <template v-else>
            <div class="transcript-manage-context"><strong>{{ title }}</strong><span>提交时间轴字幕，审核通过后对有权限听众可见</span></div>
            <p v-if="managementError" class="transcript-error" role="alert">{{ managementError }}</p>
            <template v-if="auth.isAuthenticated && trackId">
              <div class="manage-subtabs" role="tablist"><button :class="{ active: managementSection === 'upload' }" role="tab" :aria-selected="managementSection === 'upload'" @click="managementSection = 'upload'">上传提交</button><button :class="{ active: managementSection === 'local' }" role="tab" :aria-selected="managementSection === 'local'" @click="managementSection = 'local'">本地制作</button><button :class="{ active: managementSection === 'versions' }" role="tab" :aria-selected="managementSection === 'versions'" @click="managementSection = 'versions'">版本与审核 <span>{{ revisions.length }}</span></button></div>
              <section v-if="managementSection === 'upload'" class="manage-card"><form class="transcript-form" @submit.prevent="submit"><label class="sidebar-file-drop" @dragover.prevent @drop.prevent="dropFile"><AppIcon name="Upload" :size="20" /><strong>{{ selected?.name || '拖拽或选择字幕文件' }}</strong><small>{{ selected ? `${(selected.size / 1024).toFixed(1)} KB · ` : '' }}.LRC / .SRT / .VTT · 最大 1 MB</small><button v-if="selected" type="button" class="file-remove" @click.stop="clearSelectedFile">移除</button><input ref="fileEl" type="file" accept=".lrc,.srt,.vtt" :disabled="busy" @change="selectFile" /></label><label class="sidebar-field">来源说明<input v-model="source" required maxlength="200" placeholder="填写字幕来源或制作说明" :disabled="busy" /></label><label class="sidebar-rights"><input v-model="rights" type="checkbox" required :disabled="busy" /><span>我确认有权提交并在本平台展示这些文字</span></label><p v-if="!selected || !rights || !source.trim()" class="submit-hint">请补充文件、来源说明并确认授权后提交</p><button class="sidebar-submit" :disabled="busy || !selected || !rights || !source.trim()"><AppIcon :name="busy ? 'LoaderCircle' : 'Upload'" :size="15" :class="{ spin: busy }" />{{ busy ? '正在处理…' : '提交审核' }}</button></form></section>
              <section v-else-if="managementSection === 'local'" class="manage-card"><p class="sidebar-muted">编辑本地时间轴副本：打点、偏移、片段试听及导出；仍需提交新版本审核。</p><div class="revision-actions"><button class="manage-secondary-button" :disabled="busy || editorLoading || editorDurationMs <= 0" @click="editCopy('empty')">新建字幕副本</button><button class="manage-secondary-button" :disabled="busy || editorLoading || editorDurationMs <= 0" @click="editCopy('published')">复制已发布字幕</button><button v-if="editorDraft" class="manage-secondary-button" :disabled="busy || editorLoading" @click="editorOpen = true">恢复本页副本</button></div><p v-if="editorLoading" class="sidebar-muted" role="status">正在读取字幕副本…</p><p v-if="editorDurationMs <= 0" class="sidebar-muted">声音详情或服务端时长尚未就绪，暂不能打开编辑器。</p><div v-if="revisions.length" class="local-revision-copy"><label class="sidebar-field">复制可访问的审核版本<select v-model="editorRevisionId" :disabled="busy || editorLoading"><option value="">选择版本</option><option v-for="item in revisions" :key="item.id" :value="item.id">#{{ item.id }} · {{ labels[item.status] }}</option></select></label><button class="manage-secondary-button" :disabled="busy || editorLoading || !editorRevisionId || editorDurationMs <= 0" @click="editCopy('revision', Number(editorRevisionId))">打开版本的编辑副本</button></div></section>
              <section v-else class="manage-card"><label v-if="canReview" class="sidebar-field review-reason-field">审核说明<textarea v-model="reviewReason" rows="2" maxlength="500" placeholder="记录音频版本、时间轴与文本核对结论" :disabled="busy" /></label><p v-if="managementLoading" class="sidebar-muted" role="status">正在读取审核记录…</p><button v-else-if="managementError" class="sidebar-secondary" @click="loadManagement(trackId, generation)">重试读取审核记录</button><p v-else-if="!revisions.length" class="sidebar-muted">还没有字幕提交。上传后，可在这里查看审核进度。</p><article v-for="revision in revisions" :key="revision.id" class="transcript-revision"><header><div><strong>#{{ revision.id }}</strong><small class="revision-format">{{ revision.format.toUpperCase() }}</small></div><span class="revision-status" :class="revision.status">{{ labels[revision.status] }}</span></header><p>{{ revision.source_name }}</p><small v-if="revision.review_reason" class="revision-reason">{{ revision.review_reason }}</small><div class="revision-actions"><button class="manage-secondary-button" :disabled="busy || previewLoading" @click="preview(revision.id)"><AppIcon name="Eye" :size="13" />预览</button><span class="more-menu-wrap"><button class="more-btn" :aria-expanded="overflowRevision === revision.id" aria-label="版本操作" @click="overflowRevision = overflowRevision === revision.id ? null : revision.id"><AppIcon name="MoreHorizontal" :size="16" /></button><span v-if="overflowRevision === revision.id" class="more-popover"><button v-if="canReview && revision.status === 'pending'" class="more-item" :disabled="busy || !reviewReason.trim()" @click="review(revision.id, 'approved'); overflowRevision = null">通过</button><button v-if="canReview && revision.status === 'pending'" class="more-item" :disabled="busy || !reviewReason.trim()" @click="review(revision.id, 'rejected'); overflowRevision = null">驳回</button><button v-if="canReview && revision.status === 'approved'" class="more-item danger" :disabled="busy || !reviewReason.trim()" @click="withdrawTarget = revision.id; overflowRevision = null">撤回发布</button><span class="more-item" title="当前服务未提供删除接口">删除（暂不可用）</span></span></span></div><div v-if="withdrawTarget === revision.id" class="inline-confirm-bar"><span>确认撤回该已发布版本？</span><span><button class="btn-compact" @click="withdrawTarget = null">取消</button><button class="btn-danger-solid" :disabled="busy" @click="review(revision.id, 'withdrawn'); withdrawTarget = null">确认撤回</button></span></div></article></section>
            </template>
            <div v-else class="sidebar-sign-in"><AppIcon name="Lock" :size="22" /><p>登录后即可提交字幕，并查看自己的审核记录。</p><RouterLink class="sidebar-light-button" to="/login" @click="close">登录账号<AppIcon name="ArrowUpRight" :size="14" /></RouterLink></div>
          </template>
        </div>
        <TranscriptEditor v-if="editorOpen && editorDraft && auth.isAuthenticated" :track-id="trackId" :title="title" :duration-ms="editorDurationMs" :can-submit="metadata?.playable === true" :draft="editorDraft" @close="editorOpen = false" @change="saveEditorDraft" @submitted="editorSubmitted" />
      </aside>
    </Transition>
  </Teleport>
</template>

<style scoped>
.sidebar-cover.has-canvas{aspect-ratio:9/16}.sidebar-canvas{transition:opacity 550ms ease}.sidebar-canvas.canvas-empty{opacity:0}.sidebar-playing{z-index:1}@media(prefers-reduced-motion:reduce){.sidebar-canvas{transition:none}}
.sidebar-edge-open{position:fixed;inset-block:var(--listening-panel-top) var(--listening-panel-bottom);right:8px;margin-block:auto;width:30px;height:112px;z-index:58;display:grid;place-items:center;isolation:isolate;border:0;border-radius:50% 0 0 50%;background:linear-gradient(270deg,rgba(255,255,255,.12),rgba(255,255,255,.035) 55%,transparent);color:rgba(255,255,255,.65);cursor:pointer;transition:color 180ms ease,transform 220ms var(--ease-spotify)}
.sidebar-edge-open::before{content:'';position:absolute;inset:-18px -2px -18px -24px;z-index:-1;pointer-events:none;border-radius:50% 0 0 50%;background:radial-gradient(ellipse at 100% 50%,rgba(255,255,255,.3),rgba(255,255,255,.07) 35%,transparent 70%);transform-origin:right center;animation:sidebar-edge-wave 3.6s ease-in-out infinite}
.sidebar-edge-open:hover,.sidebar-edge-open:focus-visible{color:#fff;transform:translateX(-3px)}
.sidebar-edge-open:hover::before,.sidebar-edge-open:focus-visible::before{animation-duration:2.2s}
.sidebar-edge-open:active{transform:translateX(-5px) scale(.96)}
.sidebar-edge-open:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.sidebar-edge-enter-active,.sidebar-edge-leave-active{transition:opacity 200ms ease,transform 200ms var(--ease-spotify)}
.sidebar-edge-enter-from,.sidebar-edge-leave-to{opacity:0;transform:translateX(12px)}
@keyframes sidebar-edge-wave{0%,100%{opacity:.3;transform:translateX(0) scale(.7,.85)}50%{opacity:.85;transform:translateX(-5px) scale(1,1.06)}}
@media(max-width:720px){.sidebar-edge-open{display:none}}
@media(prefers-reduced-motion:reduce){.sidebar-edge-open,.sidebar-edge-enter-active,.sidebar-edge-leave-active{transition:none}.sidebar-edge-open::before{animation:none;opacity:.5;transform:none}.sidebar-edge-open:hover,.sidebar-edge-open:active,.sidebar-edge-open:focus-visible{transform:none}}
.now-playing-resizer{position:absolute;inset:0 auto 0 0;width:6px;cursor:col-resize;touch-action:none;z-index:3}.now-playing-resizer:hover,.now-playing-resizer:focus-visible{background:var(--primary);outline:none}.sidebar-icon:active,.sidebar-round-play:active{transform:scale(.91)}.sidebar-round-play:disabled{opacity:.5}.sidebar-track-actions{display:flex;align-items:center;gap:8px;padding:0 0 18px}.sidebar-track-actions button{display:flex;align-items:center;gap:5px;padding:7px 10px;border:1px solid var(--line);border-radius:20px;color:var(--muted);font-size:10px;min-height:32px}.sidebar-track-actions button[aria-pressed=true]{color:var(--primary);border-color:var(--accent-line)}.sidebar-progress{margin-bottom:18px;padding:14px 12px 10px;border:1px solid var(--line);border-radius:9px;background:var(--surface)}.sidebar-progress>div:first-child{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:7px;font-size:9px;color:var(--muted)}.sidebar-progress strong{color:var(--text);font-size:10px;font-weight:550;font-variant-numeric:tabular-nums;white-space:nowrap}.sidebar-progress p{font-size:9px;color:var(--muted);margin-top:4px;line-height:1.7}@media(max-width:1199px){.now-playing-resizer{display:none}}
.transcript-editor-entry{padding:0 2px 22px}.transcript-editor-entry button{min-height:34px;padding:5px 8px;border:1px solid var(--line);border-radius:8px}
.transcript-editor-entry select{min-height:36px;border:1px solid var(--line);border-radius:6px;background:var(--input-bg);color:var(--text);font:inherit;padding:7px}.transcript-editor-entry select:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.sidebar-lyrics-card{position:relative;isolation:isolate;color:#fff}.sidebar-lyrics-card>header,.sidebar-lyrics-content{position:relative;z-index:1}.sidebar-lyrics-card.preview-card{outline:1px solid #d6aa5a80}.sidebar-lyrics-card .sidebar-icon{color:#ffffffb8}.sidebar-lyrics-card .sidebar-icon:hover{background:#ffffff14}
.sidebar-lyrics-actions{display:flex;align-items:center;gap:3px}.collapse-chevron{transform:rotate(180deg)}.sidebar-lyrics-card.lyrics-collapsed>header{padding-bottom:17px}.sidebar-lyrics-card.lyrics-expanded :deep(.lyrics-reader){height:510px}.sidebar-lyrics-footer>button{display:flex;align-items:center;gap:5px;white-space:nowrap;color:#fff;font-size:11px}.transcript-panel .sidebar-lyrics-card:not(.preview-card){background:var(--lyrics-bg)}
.transcript-toggle{display:inline-flex;align-items:center;justify-content:center;gap:5px;border:1px solid var(--line);border-radius:18px;padding:5px 9px;color:var(--muted);font-size:11px;white-space:nowrap}.transcript-toggle:hover,.transcript-toggle.active{color:var(--primary);border-color:var(--accent-line);background:var(--accent-soft)}
.transcript-panel{position:fixed;top:74px;right:8px;bottom:calc(var(--player) + 8px);width:350px;z-index:125;display:flex;flex-direction:column;overflow:hidden;border:1px solid var(--line-soft);border-radius:var(--radius-panel);background:var(--surface-overlay);color:var(--text);box-shadow:var(--shadow-overlay);outline:none}.transcript-header{display:flex;align-items:center;gap:9px;padding:19px 17px 14px;flex-shrink:0}.transcript-header>div{flex:1;min-width:0}.sidebar-eyebrow{display:block;font-size:8px;letter-spacing:.12em;color:var(--muted);margin-bottom:7px}.transcript-header strong{font-size:14px}.sidebar-icon{display:grid;place-items:center;width:28px;height:28px;color:var(--muted);border-radius:50%}.sidebar-icon:hover{color:var(--text);background:var(--surface-hover)}
.transcript-tabs{display:flex;gap:7px;padding:0 16px 16px;flex-shrink:0}.transcript-tabs>button{display:flex;gap:6px;align-items:center;padding:7px 13px;border-radius:18px;background:var(--surface);color:var(--muted);font-size:11px}.transcript-tabs>button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text);font-weight:650}.transcript-count{display:grid;place-items:center;min-width:17px;height:17px;border-radius:50%;font-size:9px;background:var(--primary);color:var(--on-primary)}.transcript-scroll{flex:1;min-height:0;overflow-y:auto;overscroll-behavior:contain;scrollbar-width:thin;scrollbar-color:var(--line) transparent;padding:0 16px 20px}
.sidebar-cover{position:relative;aspect-ratio:1;border-radius:8px;overflow:hidden;background:var(--surface)}.sidebar-cover>img{width:100%;height:100%;object-fit:cover}.sidebar-cover-empty{height:100%;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:22px;color:#ffffff73;background:linear-gradient(145deg,#344c3e,#19271f)}.sidebar-cover-empty>span{font-size:12px;letter-spacing:.12em}.sidebar-playing{position:absolute;bottom:12px;left:12px;display:flex;align-items:center;gap:5px;padding:6px 9px;border-radius:20px;background:var(--surface-overlay);color:var(--primary);font-size:10px}.sidebar-track-heading{display:flex;gap:12px;align-items:center;padding:16px 1px 20px}.sidebar-track-heading>div{min-width:0;flex:1}.sidebar-track-heading h2{font-size:20px;letter-spacing:-.04em;line-height:1.4;overflow-wrap:anywhere}.sidebar-track-heading a:hover{text-decoration:underline}.sidebar-track-heading p{margin-top:7px;font-size:12px;color:var(--muted);line-height:1.6}.sidebar-round-play{display:grid;place-items:center;background:var(--primary);color:var(--on-primary);border-radius:50%;width:36px;height:36px;flex-shrink:0}
.sidebar-lyrics-card{border-radius:10px;background:linear-gradient(145deg,#254d39,#1a3025);overflow:hidden;margin-bottom:16px}.sidebar-lyrics-card>header,.sidebar-about-card>header,.sidebar-queue-card>header,.sidebar-review-section>header{display:flex;align-items:center;justify-content:space-between;gap:10px;padding:17px 18px 0}.sidebar-lyrics-card h3,.sidebar-about-card h3,.sidebar-queue-card h3,.sidebar-review-section h3{display:flex;align-items:center;gap:7px;font-size:13px;letter-spacing:-.01em}.sidebar-pill{font-size:9px;color:#ffffffbf;padding:4px 7px;border:1px solid #ffffff30;border-radius:20px;white-space:nowrap}.sidebar-lyrics-empty{display:flex;flex-direction:column;align-items:flex-start;padding:27px 20px 21px}.sidebar-empty-icon{display:grid;place-items:center;width:47px;height:47px;border-radius:14px;border:1px solid #ffffff25;color:#ffffffe0;background:#ffffff0d}.sidebar-lyrics-empty h4{font-size:22px;font-weight:750;letter-spacing:-.04em;line-height:1.4;margin:19px 0 10px;color:#fff}.sidebar-lyrics-empty>p{font-size:12px;line-height:1.9;color:#ffffffb5;overflow-wrap:anywhere}.sidebar-lyrics-empty>small{display:block;font-size:9px;color:#ffffff86;margin-top:12px}.sidebar-light-button{display:inline-flex;align-items:center;justify-content:center;gap:7px;margin-top:20px;padding:10px 15px;border-radius:22px;background:#fff;color:#15271d;font-size:11px;font-weight:650}.sidebar-light-button:hover{background:#eee;transform:translateY(-1px)}
.sidebar-lyrics-card :deep(.lyrics-reader){height:320px;--lyrics-base-font:23px}.sidebar-lyrics-card :deep(.lyrics-lines){padding-inline:20px;gap:19px}.sidebar-lyrics-card :deep(.lyrics-follow){padding:10px 16px;font-size:9px;min-height:42px}.sidebar-lyrics-footer{display:flex;gap:10px;align-items:center;justify-content:space-between;padding:0 18px 17px;font-size:9px;color:var(--text-secondary)}.sidebar-lyrics-footer>span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.sidebar-lyrics-footer a{display:flex;align-items:center;gap:3px;white-space:nowrap;color:var(--text-primary)}.sidebar-preview-note{padding:14px 18px 0;font-size:10px;color:var(--text-secondary);line-height:1.8}.sidebar-preview-note button{display:block;text-decoration:underline;margin-top:4px}.preview-card{background:var(--surface-elevated)}
.sidebar-about-card,.sidebar-queue-card{border-radius:10px;background:var(--surface);margin-bottom:16px;padding-bottom:18px}.sidebar-about-card>header>svg{color:var(--muted)}.sidebar-description{margin:14px 18px 0;white-space:pre-wrap;overflow-wrap:anywhere;font-size:11px;line-height:1.9;color:var(--muted);max-height:170px;overflow-y:auto}.sidebar-about-card dl{margin:16px 18px 0;display:grid;grid-template-columns:55px minmax(0,1fr);gap:12px;font-size:11px;line-height:1.7}.sidebar-about-card dt{color:var(--muted)}.sidebar-about-card dd{margin:0;overflow-wrap:anywhere}.sidebar-about-card dd>a:hover{text-decoration:underline}.sidebar-about-card dd>a>svg{display:inline;vertical-align:middle;margin-left:5px}.sidebar-queue-card>header{margin-bottom:14px}.sidebar-queue-card header>button{font-size:9px;color:var(--muted)}.sidebar-queue-item{display:flex;align-items:center;gap:10px;padding:10px 18px;font-size:11px}.sidebar-queue-item>svg{color:var(--muted);flex-shrink:0}.sidebar-queue-item>span{flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.sidebar-queue-item>small{font-size:9px;color:var(--muted)}.sidebar-queue-item:hover{background:var(--hover)}
.transcript-notice{display:flex;align-items:flex-start;gap:7px;padding:12px;border-radius:8px;background:var(--success-bg);color:var(--success-text);font-size:11px;line-height:1.8;margin-bottom:14px}.transcript-notice>svg{flex-shrink:0;margin-top:2px}.sidebar-manage-intro{padding:20px 8px 24px}.sidebar-manage-intro h2{font-size:24px;letter-spacing:-.04em;margin:20px 0 10px}.sidebar-manage-intro p{color:var(--muted);font-size:11px;line-height:1.9;overflow-wrap:anywhere}.transcript-form{display:grid;gap:18px;padding:0 2px 24px}.sidebar-file-drop{position:relative;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:11px;border:1px dashed var(--line);border-radius:10px;min-height:145px;padding:20px;background:var(--surface);cursor:pointer}.sidebar-file-drop:hover{border-color:var(--primary)}.sidebar-file-drop>svg{color:var(--primary)}.sidebar-file-drop>strong{font-size:12px;max-width:100%;overflow-wrap:anywhere;text-align:center}.sidebar-file-drop>small{font-size:10px;color:var(--muted)}.sidebar-file-drop input{position:absolute;inset:0;width:100%;height:100%;opacity:0;cursor:pointer}.sidebar-file-drop:focus-within{outline:2px solid var(--focus-ring);outline-offset:3px}.sidebar-field{display:grid;gap:8px;font-size:11px;line-height:1.7}.sidebar-field>input,.sidebar-field>textarea{width:100%;padding:10px 11px;border:1px solid var(--line);border-radius:7px;background:var(--input-bg);color:var(--text);font:inherit;font-size:11px}.sidebar-field>textarea{resize:vertical;min-height:70px}.sidebar-rights{display:flex;align-items:flex-start;gap:9px;font-size:10px;color:var(--muted);line-height:1.8}.sidebar-rights>input{accent-color:var(--primary);margin-top:3px;flex-shrink:0}.sidebar-submit{display:flex;align-items:center;justify-content:center;gap:7px;border-radius:22px;padding:12px;background:var(--primary);color:var(--on-primary);font-size:12px;font-weight:650}.sidebar-submit:disabled{opacity:.4;cursor:default}.sidebar-review-section{border-top:1px solid var(--line);padding-top:19px}.sidebar-review-section>header{padding:0 0 18px}.sidebar-review-section>header>span{font-size:10px;color:var(--muted)}.sidebar-review-section>.sidebar-field{margin:16px 0}.sidebar-muted{font-size:11px;color:var(--muted);line-height:1.9}.transcript-revision{border:1px solid var(--line);background:var(--surface);border-radius:9px;padding:14px;margin-top:12px}.transcript-revision>header{display:flex;align-items:center;justify-content:space-between;gap:9px}.transcript-revision strong{font-size:12px}.transcript-revision strong>small{font-size:9px;font-weight:400;color:var(--muted);margin-left:4px}.revision-status{padding:4px 7px;border-radius:12px;background:var(--raised);font-size:9px;color:var(--muted)}.revision-status.pending{background:var(--warning-bg);color:var(--warning)}.revision-status.approved{background:var(--success-bg);color:var(--success-text)}.transcript-revision>p{font-size:11px;color:var(--muted);line-height:1.8;margin-top:12px;overflow-wrap:anywhere}.revision-reason{display:block;font-size:10px;color:var(--muted);margin-top:7px;line-height:1.8}.revision-actions{display:flex;flex-wrap:wrap;gap:14px;margin-top:13px}.revision-actions>button{display:flex;align-items:center;gap:4px;font-size:10px;color:var(--muted)}.revision-actions>button.approve{color:var(--primary)}.revision-actions>button:disabled{opacity:.4;cursor:default}.sidebar-secondary{font-size:11px;color:var(--primary);padding:8px 0}.transcript-error{font-size:11px;line-height:1.8;overflow-wrap:anywhere;color:var(--danger);padding:12px;border-radius:8px;background:var(--danger-bg);margin-bottom:16px}.sidebar-sign-in{padding:30px 14px;text-align:center;border:1px solid var(--line);border-radius:10px;background:var(--surface)}.sidebar-sign-in>svg{color:var(--muted)}.sidebar-sign-in>p{font-size:12px;color:var(--muted);line-height:1.8;margin-top:16px}.transcript-panel button:focus-visible,.transcript-panel a:focus-visible,.transcript-toggle:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.transcript-manage-context{display:flex;align-items:baseline;justify-content:space-between;gap:10px;padding:8px 2px 14px;border-bottom:1px solid var(--line)}.transcript-manage-context strong{min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:13px}.transcript-manage-context span{flex-shrink:0;color:var(--muted);font-size:9px}.manage-subtabs{display:flex;gap:4px;padding:12px 0 14px;border-bottom:1px solid var(--line)}.manage-subtabs button{flex:1;padding:7px 4px;border-radius:7px;color:var(--muted);font-size:10px}.manage-subtabs button.active{background:var(--raised);color:var(--text);font-weight:650}.manage-subtabs span{font-variant-numeric:tabular-nums}.manage-card{padding:16px 0 4px}.manage-card .transcript-form{padding:0 2px 4px}.manage-secondary-button{display:inline-flex;align-items:center;justify-content:center;gap:5px;min-height:30px;padding:5px 10px;border:1px solid var(--line);border-radius:8px;color:var(--text);font-size:10px}.manage-secondary-button:hover{background:var(--raised);border-color:var(--text-secondary)}.file-remove{position:relative;z-index:1;padding:4px 9px;border:1px solid var(--line);border-radius:999px;color:var(--muted);font-size:10px}.file-remove:hover{color:var(--text);background:var(--raised)}.submit-hint{color:var(--muted);font-size:10px;line-height:1.6}.local-revision-copy{display:grid;gap:9px;margin-top:18px;padding-top:16px;border-top:1px solid var(--line)}.review-reason-field{margin-bottom:16px}.revision-format{margin-left:7px;padding:3px 6px;border-radius:5px;background:var(--raised);color:var(--muted);font-size:9px;font-weight:500}.transcript-revision .revision-actions{justify-content:space-between;align-items:center;gap:8px}.transcript-revision .more-menu-wrap{margin-left:auto}.transcript-revision .more-popover{top:auto;bottom:calc(100% + 5px)}
.transcript-slide-enter-active,.transcript-slide-leave-active{transition:transform var(--motion-panel) var(--ease-out-expo),opacity var(--motion-panel) var(--ease-out-expo);will-change:transform,opacity}.transcript-slide-enter-from,.transcript-slide-leave-to{transform:translate3d(20px,0,0);opacity:0}.transcript-slide-leave-active{pointer-events:none}
@media(min-width:721px){.transcript-panel{top:var(--listening-panel-top);bottom:var(--listening-panel-bottom);width:var(--now-playing-width,368px)}}
@media(max-width:720px){.transcript-panel{top:72px;left:8px;right:8px;bottom:calc(var(--player) + 72px);width:auto}.transcript-header{padding:15px 16px 13px}.sidebar-cover{max-width:340px;margin:0 auto}.sidebar-track-heading h2{font-size:20px}}
@media(prefers-reduced-motion:reduce){.transcript-slide-enter-active,.transcript-slide-leave-active{transition:none}.sidebar-light-button:hover{transform:none}}
</style>

<style>
@media(min-width:1200px){html:is(.transcript-sidebar-open,.queue-panel-open){--right-offset:calc(var(--now-playing-width,368px) + 10px)}html:is(.transcript-sidebar-open,.queue-panel-open) .app-shell>.main-content{right:calc(var(--now-playing-width,368px) + 16px)}.now-playing-resizing .app-shell>.main-content,.now-playing-resizing .ai-panel,.now-playing-resizing .ai-fab{transition:none}}
.now-playing-resizer{width:8px;background:transparent}.now-playing-resizer::after{content:'';position:absolute;top:0;bottom:0;left:3px;width:2px;background:transparent}.now-playing-resizer:hover,.now-playing-resizer:focus-visible{background:transparent}.now-playing-resizer:hover::after,.now-playing-resizer:focus-visible::after,.now-playing-resizing .now-playing-resizer::after{background:rgba(255,255,255,.32)}
.now-playing-resizing,.now-playing-resizing *{cursor:col-resize!important;user-select:none!important}
</style>
