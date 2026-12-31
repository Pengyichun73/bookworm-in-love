<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import { useAuthStore } from '../stores/auth';
import { useStudyFocusStore } from '../stores/studyFocus';
import { useAlbumPalette } from '../composables/useAlbumPalette';
import { usePublishedTranscript } from '../composables/usePublishedTranscript';
import { hasModalOverlay, useOverlay } from '../composables/useOverlay';
import { useSwipeDismiss } from '../composables/useSwipeDismiss';
import { albumsService } from '../api';
import { creatorsApi } from '../api/creators';
import { isDemoMode } from '../config';
import { formatTime } from '../utils/storage';
import { resolveMediaUrl } from '../utils/media';
import AppIcon from './AppIcon.vue';
import SyncedLyrics from './SyncedLyrics.vue';
import PlayerSlider from './PlayerSlider.vue';
import MediaHeroBackdrop from './MediaHeroBackdrop.vue';
import type { ContentVisualFields } from '../api/albums/interfaces';
import { useVisualPreferencesStore } from '../stores/visualPreferences';

type VisualMode = 'cover' | 'artist' | 'lyrics';
const props = withDefaults(defineProps<{
  open: boolean;
  artistAvatarUrl?: string;
  artistIntro?: string;
  artistTrackKey?: string;
  initialMode?: VisualMode;
  returnFocusEl?: HTMLElement | null;
}>(), { initialMode: 'cover' });
const emit = defineEmits<{ close: [] }>();
const player = usePlayerStore();
const auth = useAuthStore();
const studyFocus = useStudyFocusStore();
const mode = ref<VisualMode>('cover');
const idle = ref(false);
const isFullscreen = ref(false);
const coverFailed = ref(false);
const artistFailed = ref(false);
const rootEl = ref<HTMLElement>();
const scrollEl = ref<HTMLElement>();
const scrollProgress = ref(0);
const seeking = ref(false);
const pointerHolding = ref(false);
const positionPreview = ref<number | null>(null);
const contextLoading = ref(false);
const contextError = ref('');
const permitted = ref(false);
const creatorPhoto = ref('');
const creatorIntro = ref('');
const trackVisual = ref<ContentVisualFields | null>(null);
const visual = useVisualPreferencesStore();
const reduced = computed(() => visual.effectiveReducedMotion);
let idleTimer: ReturnType<typeof setTimeout> | undefined;
let returnTimer: ReturnType<typeof setTimeout> | undefined;
let scrollFrame = 0;
let pointerOrigin: { x: number; y: number } | null = null;
let contextVersion = 0;
let controller: AbortController | undefined;
let disposed = false;
let ownsFullscreen = false;
let fullscreenTarget: HTMLElement | undefined;
let manualFullscreenExit = false;
let movingIdleFocus = false;

const overlay = useOverlay({ open: () => props.open, close: () => emit('close'), panel: () => rootEl.value, trigger: () => props.returnFocusEl?.isConnected ? props.returnFocusEl : document.querySelector<HTMLButtonElement>('.player-bar .transcript-toggle'), initialFocus: () => rootEl.value, modal: true, dismissOutside: false });
const swipe = useSwipeDismiss({ enabled: () => props.open && overlay.top.value && !studyFocus.panelOpen, onDismiss: () => emit('close'), scrollEl: () => scrollEl.value, handleSelector: '.imm-topbar, .imm-drag-handle' });
const trackKey = computed(() => String(player.chapter?.id || ''));
const trackId = computed(() => {
  const value = Number(trackKey.value);
  return !player.album?.demo && Number.isSafeInteger(value) && value > 0 ? value : 0;
});
const coverUrl = computed(() => resolveMediaUrl(player.chapter?.coverUrl || player.album?.cover || ''));
const suppliedArtistMatches = computed(() => !props.artistTrackKey || props.artistTrackKey === trackKey.value);
const artistPhoto = computed(() => resolveMediaUrl(creatorPhoto.value || (suppliedArtistMatches.value ? props.artistAvatarUrl || '' : '')));
const artistDescription = computed(() => creatorIntro.value || (suppliedArtistMatches.value ? props.artistIntro || '' : ''));
const palette = useAlbumPalette(() => props.open ? player.album?.id : undefined, () => props.open ? coverUrl.value : undefined,
  () => props.open ? player.chapter : undefined);
const subtitleTrackId = computed(() => props.open && permitted.value ? trackId.value : 0);
const { transcript, loading: transcriptLoading, error: transcriptError } = usePublishedTranscript(subtitleTrackId, () => auth.token);
const cues = computed(() => permitted.value && transcript.value?.trackId === trackId.value && transcript.value.available !== false ? transcript.value.cues || [] : []);
const nextChapter = computed(() => player.chapters[player.chapterIndex + 1] || null);
const nextAlbum = computed(() => player.queueEntries[player.chapterIndex + 1]?.album ?? player.album);
const displayPosition = computed(() => positionPreview.value ?? player.position);
const subtitleStatus = computed(() => contextLoading.value || transcriptLoading.value ? '正在核对字幕来源…' : contextError.value || transcriptError.value ? '字幕暂时没有抵达，可稍后重试或切回封面。' : !permitted.value && trackId.value ? '当前收听资格尚未确认，字幕暂不展示。' : '当前声音暂无已审核同步字幕');
const backdropStyle = computed(() => ({ ...overlay.style.value, ...(swipe.dragStyle.value || {}), '--imm-accent': palette.value.accent, '--imm-base': palette.value.base, '--imm-edge': palette.value.edge }));
const stageSinkStyle = computed(() => {
  if (idle.value || reduced.value || scrollProgress.value <= .001) return undefined;
  const progress = scrollProgress.value;
  return { transform: `scale(${1 - progress * .24}) translate3d(0,${progress * 26}px,0)`, opacity: 1 - progress * .72, filter: progress > .02 ? `blur(${progress * 6}px)` : 'none' };
});

async function loadContext() {
  const revision = ++contextVersion;
  controller?.abort(); controller = new AbortController();
  const request = controller;
  permitted.value = false; contextError.value = ''; creatorPhoto.value = ''; creatorIntro.value = ''; trackVisual.value = null;
  if (!props.open || !trackId.value || !player.album || isDemoMode) { contextLoading.value = false; return; }
  const id = trackId.value;
  const albumId = Number(player.album.id);
  const valid = () => !disposed && props.open && revision === contextVersion && !request.signal.aborted && id === trackId.value;
  contextLoading.value = true;
  const session = { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined };
  const permission = async () => {
    try {
      const detail = (await albumsService.getTrackDetail(id, { signal: request.signal, session })).data;
      if (valid() && detail.trackId === id) { permitted.value = detail.playable === true; trackVisual.value = detail; }
    } catch { if (valid()) contextError.value = '当前播放资格暂时无法核对。'; }
  };
  const albumContext = async () => {
    if (!Number.isSafeInteger(albumId) || albumId <= 0) return;
    try {
      const detail = (await albumsService.getAlbumDetail(albumId, { signal: request.signal, session })).data;
      if (!valid() || detail.albumInfo.id !== albumId) return;
      creatorPhoto.value = detail.announcer?.avatarUrl || '';
      if (detail.announcer?.id) {
        try {
          const profile = (await creatorsApi.profile(detail.announcer.id, request.signal)).data;
          if (valid() && profile.id === detail.announcer.id) { creatorPhoto.value = profile.avatarUrl || creatorPhoto.value; creatorIntro.value = profile.intro || ''; }
        } catch { }
      }
    } catch { }
  };
  await Promise.all([permission(), albumContext()]);
  if (valid()) contextLoading.value = false;
}
function clearIdleTimer() { clearTimeout(idleTimer); idleTimer = undefined; clearTimeout(returnTimer); returnTimer = undefined; }
function scheduleIdle() {
  if (movingIdleFocus) return;
  clearIdleTimer();
  if (idle.value && scrollEl.value) scrollEl.value.scrollTo({ top: scrollEl.value.scrollTop, behavior: 'instant' });
  idle.value = false;
  if (!props.open || !overlay.top.value || seeking.value || pointerHolding.value || document.hidden) return;
  idleTimer = setTimeout(() => {
    if (!props.open || !overlay.top.value || seeking.value || pointerHolding.value || document.hidden) return;
    const focused = document.activeElement;
    if (focused instanceof HTMLElement && rootEl.value?.contains(focused) && focused.closest('.imm-topbar, .imm-bottom-bar, .imm-info-cards')) {
      movingIdleFocus = true;
      try { rootEl.value.focus({ preventScroll: true }); } finally { movingIdleFocus = false; }
    }
    idle.value = true;
    returnTimer = setTimeout(() => {
      if (!props.open || !idle.value) return;
      scrollEl.value?.scrollTo({ top: 0, behavior: reduced.value ? 'instant' : 'smooth' });
    }, reduced.value ? 0 : 240);
  }, 2000);
}
function onScroll() {
  if (!props.open) return;
  cancelAnimationFrame(scrollFrame);
  scrollFrame = requestAnimationFrame(() => {
    scrollProgress.value = Math.max(0, Math.min(1, (scrollEl.value?.scrollTop || 0) / 360));
    if (props.open && !idle.value) scheduleIdle();
  });
}
function onPointerMove(event: PointerEvent) {
  if (!props.open) return;
  if (pointerOrigin && Math.hypot(event.clientX - pointerOrigin.x, event.clientY - pointerOrigin.y) < 8) return;
  pointerOrigin = { x: event.clientX, y: event.clientY }; scheduleIdle();
}
function pointerDown() { pointerHolding.value = true; scheduleIdle(); }
function pointerUp() { if (pointerHolding.value) { pointerHolding.value = false; scheduleIdle(); } }
function previewPosition(value: number | null) { positionPreview.value = value; seeking.value = value !== null; scheduleIdle(); }
function seek(value: number) { player.seek(value); scheduleIdle(); }
function setMode(next: VisualMode) { mode.value = next; scheduleIdle(); }
async function toggleBrowserFullscreen() {
  scheduleIdle();
  if (!props.open) return;
  try {
    if (document.fullscreenElement === rootEl.value) {
      manualFullscreenExit = true;
      await document.exitFullscreen();
    } else if (!document.fullscreenElement && rootEl.value?.requestFullscreen) {
      const target = rootEl.value;
      fullscreenTarget = target;
      await target.requestFullscreen();
      if ((!props.open || disposed) && document.fullscreenElement === target) await document.exitFullscreen();
    }
  } catch { manualFullscreenExit = false; }
}
function onFullscreenChange() {
  const previouslyOwned = ownsFullscreen;
  ownsFullscreen = Boolean(rootEl.value && document.fullscreenElement === rootEl.value);
  if (ownsFullscreen) fullscreenTarget = rootEl.value;
  isFullscreen.value = ownsFullscreen;
  if (previouslyOwned && !ownsFullscreen && props.open && !manualFullscreenExit) emit('close');
  if (!ownsFullscreen) manualFullscreenExit = false;
}
async function exitOwnedFullscreen() {
  const targetFullscreen = fullscreenTarget || rootEl.value;
  const owned = targetFullscreen && document.fullscreenElement === targetFullscreen;
  fullscreenTarget = undefined;
  ownsFullscreen = false; isFullscreen.value = false; manualFullscreenExit = false;
  if (!owned) return;
  try { await document.exitFullscreen(); } catch { }
  const target = props.returnFocusEl?.isConnected ? props.returnFocusEl : document.querySelector<HTMLButtonElement>('.player-bar .transcript-toggle');
  if (!props.open && !document.fullscreenElement && !hasModalOverlay() && target?.isConnected && target.getClientRects().length && !target.matches(':disabled')) target.focus({ preventScroll: true });
}
function visibility() { if (document.hidden) clearIdleTimer(); else scheduleIdle(); }
function releaseListeners() {
  document.removeEventListener('fullscreenchange', onFullscreenChange);
  document.removeEventListener('visibilitychange', visibility);
  window.removeEventListener('pointerup', pointerUp);
  window.removeEventListener('pointercancel', pointerUp);
  window.removeEventListener('blur', pointerUp);
}
watch(() => props.open, async visible => {
  clearIdleTimer(); idle.value = false; seeking.value = false; pointerHolding.value = false; positionPreview.value = null; pointerOrigin = null;
  releaseListeners();
  if (!visible) { void exitOwnedFullscreen(); cancelAnimationFrame(scrollFrame); return; }
  mode.value = props.initialMode; scrollProgress.value = 0;
  document.addEventListener('fullscreenchange', onFullscreenChange);
  document.addEventListener('visibilitychange', visibility);
  window.addEventListener('pointerup', pointerUp);
  window.addEventListener('pointercancel', pointerUp);
  window.addEventListener('blur', pointerUp);
  await nextTick();
  if (props.open) { if (scrollEl.value) scrollEl.value.scrollTop = 0; scheduleIdle(); }
}, { immediate: true });
watch([() => props.open, trackKey, () => player.album?.id, () => auth.sessionRevision], () => { void loadContext(); }, { immediate: true, flush: 'sync' });
watch([coverUrl, artistPhoto], () => { coverFailed.value = false; artistFailed.value = false; });
watch(trackKey, () => { positionPreview.value = null; seeking.value = false; if (!trackKey.value) emit('close'); else if (props.open) scheduleIdle(); });
watch(() => auth.sessionRevision, () => { if (props.open) emit('close'); });
watch(() => overlay.top.value, top => {
  if (top) scheduleIdle();
  else { clearIdleTimer(); idle.value = false; }
});
watch(reduced, () => { if (props.open) scheduleIdle(); });
onBeforeUnmount(() => { disposed = true; contextVersion++; controller?.abort(); clearIdleTimer(); cancelAnimationFrame(scrollFrame); releaseListeners(); void exitOwnedFullscreen(); });
</script>

<template>
  <Teleport to="body"><Transition name="imm-fade">
    <section v-if="open" ref="rootEl" class="imm-overlay" :class="{ 'is-idle': idle, 'is-dragging': swipe.dragging.value }" :style="backdropStyle" role="dialog" aria-modal="true" aria-label="当前播放全屏沉浸视图" tabindex="-1" @pointermove="onPointerMove" @pointerdown.capture="pointerDown" @click.capture="scheduleIdle" @keydown.capture="scheduleIdle" @focusin="scheduleIdle" @wheel.passive="scheduleIdle" v-on="swipe.handlers">
      <MediaHeroBackdrop class="imm-custom-background" :url="permitted ? trackVisual?.canvasUrl : null" :type="trackVisual?.canvasType" :poster="trackVisual?.canvasPosterUrl" :loop-mode="trackVisual?.canvasLoopMode" :pending="contextLoading && !trackVisual" :identity="trackKey" :album-id="player.album?.id" :cover="coverUrl" :theme-color="player.chapter?.themeColor" :sticky-color="player.chapter?.stickyColor" :active="open && player.playing && !player.loading" />
      <div class="imm-drag-handle" aria-hidden="true"><span></span></div>
      <header class="imm-topbar" :inert="idle"><span class="imm-source">{{ player.album?.title || '当前播放' }}</span><div class="imm-tools">
        <button type="button" class="imm-tool-btn" :class="{ active: mode === 'cover' }" :aria-pressed="mode === 'cover'" title="纯享封面" aria-label="纯享封面" @click.stop="setMode('cover')"><AppIcon name="Disc3" :size="16" /></button>
        <button type="button" class="imm-tool-btn" :class="{ active: mode === 'artist' }" :aria-pressed="mode === 'artist'" title="章节简介" aria-label="章节简介" @click.stop="setMode('artist')"><AppIcon name="User" :size="16" /></button>
        <button type="button" class="imm-tool-btn" :class="{ active: mode === 'lyrics' }" :aria-pressed="mode === 'lyrics'" title="沉浸歌词" aria-label="沉浸歌词" @click.stop="setMode('lyrics')"><AppIcon name="Mic" :size="16" /></button>
        <span class="imm-sep" aria-hidden="true"></span><button type="button" class="imm-tool-btn" :class="{ active: studyFocus.panelOpen || studyFocus.hasActiveTool }" :aria-pressed="studyFocus.panelOpen" title="精听与专注工具" aria-label="精听与专注工具" @click.stop="studyFocus.togglePanel(); scheduleIdle()"><AppIcon name="Sparkles" :size="16" /></button><button type="button" class="imm-tool-btn" :class="{ active: visual.values.ambientColorEnabled }" :aria-pressed="visual.values.ambientColorEnabled" title="切换背景氛围" aria-label="切换背景氛围" @click.stop="visual.toggle('ambientColorEnabled')"><AppIcon :name="visual.values.ambientColorEnabled ? 'Waves' : 'EyeOff'" :size="16" /></button><button type="button" class="imm-tool-btn" :title="isFullscreen ? '退出浏览器全屏' : '浏览器全屏'" :aria-label="isFullscreen ? '退出浏览器全屏' : '浏览器全屏'" @click.stop="toggleBrowserFullscreen"><AppIcon :name="isFullscreen ? 'Minimize2' : 'Maximize2'" :size="16" /></button><button type="button" class="imm-tool-btn" title="退出全屏视图（Esc）" aria-label="退出全屏视图" @click.stop="emit('close')"><AppIcon name="X" :size="18" /></button>
      </div></header>
      <div ref="scrollEl" class="imm-scroll" @scroll.passive="onScroll">
        <div class="imm-visual-anchor"><div class="imm-visual-stage" :style="stageSinkStyle">
          <div v-if="mode === 'cover'" class="imm-media-frame"><img v-if="coverUrl && !coverFailed" :src="coverUrl" :alt="player.album?.title || ''" decoding="async" @error="coverFailed = true" /><div v-else class="imm-media-fallback"><AppIcon name="AudioLines" :size="56" /><span>{{ player.album?.title || '恋上听书' }}</span></div></div>
          <div v-else-if="mode === 'artist'" class="imm-media-frame is-artist"><img v-if="artistPhoto && !artistFailed" :src="artistPhoto" :alt="player.album?.creator || '创作者'" decoding="async" @error="artistFailed = true" /><div v-else class="imm-media-fallback"><AppIcon name="User" :size="56" /><span>{{ player.album?.creator || '公开创作者' }}</span><small>暂无可展示的创作者照片</small></div></div>
          <div v-else class="imm-lyrics-wrap"><SyncedLyrics v-if="cues.length" :key="trackKey" variant="immersive" :cues="cues" :position="player.position" :connected="true" :seekable="permitted && player.duration > 0 && !player.loading" @seek="seek" /><div v-else class="imm-lyrics-empty" role="status"><AppIcon name="Mic" :size="28" /><p>{{ subtitleStatus }}</p><button v-if="contextError || transcriptError" type="button" class="imm-next-btn" @click="loadContext">重新读取</button></div></div>
        </div></div>
        <div class="imm-info-cards" :inert="idle">
          <article class="imm-card"><h3>关于创作者</h3><p class="imm-card-title">{{ player.album?.creator || '公开创作者' }}</p><p>{{ artistDescription || '创作者暂未补充公开简介。' }}</p></article>
          <article class="imm-card"><h3>提供者与来源</h3><dl class="imm-credits"><div><dt>平台创作者</dt><dd>{{ player.album?.creator || '—' }}</dd></div><div><dt>所属专辑</dt><dd>{{ player.album?.title || '—' }}</dd></div><div><dt>字幕状态</dt><dd>{{ cues.length ? '已审核同步字幕' : contextLoading || transcriptLoading ? '读取中' : '暂无可用同步字幕' }}</dd></div></dl><p v-if="transcript?.sourceName && cues.length">字幕来源：{{ transcript.sourceName }}</p></article>
          <article v-if="nextChapter" class="imm-card imm-card-wide"><h3>队列中的下一首</h3><div class="imm-next-row"><div><strong>{{ nextChapter.title }}</strong><small>{{ nextAlbum?.creator || nextAlbum?.title }} · {{ formatTime(nextChapter.duration || 0) }}</small></div><button type="button" class="imm-next-btn" :disabled="player.loading" @click.stop="player.skip(1); scheduleIdle()">切换播放</button></div></article>
        </div>
      </div>
      <div class="imm-idle-caption" aria-hidden="true"><strong>{{ player.chapter?.title || player.album?.title || '未在播放' }}</strong><span>{{ player.album?.creator || '' }}</span></div>
      <footer class="imm-bottom-bar" :inert="idle">
        <div class="imm-bar-meta"><img v-if="coverUrl && !coverFailed" class="imm-bar-thumb" :src="coverUrl" alt="" @error="coverFailed = true" /><span v-else class="imm-bar-thumb imm-bar-thumb-empty"><AppIcon name="AudioLines" :size="18" /></span><div class="imm-bar-copy"><RouterLink v-if="player.chapter" :to="`/track/${player.chapter.id}`" @click.stop="emit('close')"><strong>{{ player.chapter.title }}</strong></RouterLink><strong v-else>未在播放</strong><span>{{ player.album?.creator || player.album?.title || '' }}</span></div></div>
        <div class="imm-bar-center"><div class="imm-bar-controls"><button type="button" class="imm-tool-btn" aria-label="上一章" :disabled="!player.chapter || player.loading" @click.stop="player.skip(-1); scheduleIdle()"><AppIcon name="SkipBack" :size="18" /></button><button type="button" class="imm-play-btn" :disabled="!player.chapter || player.loading" :aria-label="player.playing ? '暂停' : '播放'" @click.stop="player.toggle(); scheduleIdle()"><AppIcon :name="player.loading ? 'LoaderCircle' : player.playing ? 'Pause' : 'Play'" :size="18" /></button><button type="button" class="imm-tool-btn" aria-label="下一章" :disabled="!player.chapter || player.loading" @click.stop="player.skip(1); scheduleIdle()"><AppIcon name="SkipForward" :size="18" /></button></div><div class="imm-timeline"><span>{{ formatTime(displayPosition) }}</span><PlayerSlider label="沉浸视图播放进度" :value="player.position" :max="player.duration" :disabled="!player.chapter || player.loading" :reset-key="trackKey" :format-value="formatTime" :read-live-value="player.readPosition" :live="player.playing" :range-start="studyFocus.pointA" :range-end="studyFocus.pointB" :range-active="studyFocus.abActive" @preview="previewPosition" @commit="seek" /><span>{{ formatTime(player.duration) }}</span></div></div>
        <div class="imm-bar-right"><span>静止 2 秒进入纯净视图 · Esc 退出</span></div>
      </footer>
    </section>
  </Transition></Teleport>
</template>

<style scoped>
.imm-overlay{position:fixed;inset:0;display:flex;flex-direction:column;overflow:hidden;isolation:isolate;color:#fff;background:radial-gradient(75% 65% at 50% 35%,var(--imm-accent,#16354d) 0%,var(--imm-base,#0d2133) 58%,#09121a 100%);font-size:calc(14px * var(--font-scale,1));line-height:var(--body-leading,1.65)}.imm-overlay:fullscreen{width:100%;height:100%}.imm-custom-background{z-index:0}.imm-fade-enter-active,.imm-fade-leave-active{transition:opacity 260ms var(--ease-spotify),transform 260ms var(--ease-spotify)}.imm-fade-enter-from,.imm-fade-leave-to{opacity:0;transform:scale(.985)}
.imm-overlay.is-dragging{transition:none!important}
.imm-drag-handle{display:none;position:absolute;top:6px;left:50%;transform:translateX(-50%);z-index:26;padding:4px 16px;touch-action:none}
.imm-drag-handle span{display:block;width:36px;height:4px;border-radius:999px;background:rgba(255,255,255,.45)}
.imm-topbar{position:absolute;top:0;left:0;right:0;height:60px;padding:0 24px;display:flex;align-items:center;justify-content:space-between;gap:16px;background:linear-gradient(180deg,rgba(0,0,0,.72),transparent);z-index:20;transform:translate3d(0,0,0);opacity:1;transition:transform 380ms cubic-bezier(.3,0,0,1),opacity 320ms ease;transition-delay:0ms}.imm-overlay.is-idle .imm-topbar{transform:translate3d(0,-100%,0);opacity:0;pointer-events:none;transition-delay:130ms}.imm-source{font-size:calc(14px * var(--font-scale,1));font-weight:700;color:#ffffffeb;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.imm-tools{display:flex;align-items:center;gap:6px;flex-shrink:0}.imm-tool-btn{position:relative;width:36px;height:36px;border-radius:50%;color:#ffffffb8;display:grid;place-items:center;transition:background-color 150ms,color 150ms,transform 150ms}.imm-mode-btn{width:auto;min-width:36px;padding-inline:8px;border-radius:10px;gap:5px;font-size:11px}.imm-mode-btn span{white-space:nowrap}.imm-tool-btn:hover{color:#fff;background:#ffffff1f}.imm-tool-btn:active{transform:scale(.95)}.imm-tool-btn.active{color:#fff}.imm-tool-btn.active::after{content:'';position:absolute;bottom:2px;left:50%;width:4px;height:4px;border-radius:50%;background:#fff;transform:translateX(-50%)}.imm-sep{width:1px;height:18px;background:#ffffff2e;margin:0 6px}
.imm-scroll{position:relative;z-index:1;flex:1;min-height:0;overflow-y:auto;overscroll-behavior:contain;padding:64px 24px 120px}.imm-visual-anchor{position:sticky;top:64px;min-height:calc(100dvh - 220px);display:flex;align-items:center;justify-content:center;z-index:1;pointer-events:none}.imm-visual-stage{pointer-events:auto;display:flex;align-items:center;justify-content:center;transform-origin:center;will-change:transform,opacity;transition:transform 480ms cubic-bezier(.22,1,.36,1),opacity 320ms ease,filter 320ms ease;transition-delay:0ms}.imm-overlay.is-idle .imm-visual-stage{transform:scale(1.18) translateY(18px)!important;transition-delay:260ms}.imm-media-frame{width:min(380px,70vw);aspect-ratio:1;border-radius:10px;overflow:hidden;background:var(--surface-elevated,#1f1f1f);border:1px solid #ffffff24;box-shadow:0 28px 72px #0009}.imm-media-frame.is-artist{width:min(460px,78vw);aspect-ratio:16/10}.imm-media-frame img{width:100%;height:100%;object-fit:cover;display:block}.imm-media-fallback{width:100%;height:100%;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:12px;padding:20px;color:#ffffffc7;text-align:center}.imm-media-fallback small{font-size:12px;color:var(--muted)}.imm-lyrics-wrap{width:min(720px,88vw);height:min(62dvh,520px)}.imm-lyrics-wrap :deep(.lyrics-reader){height:100%;--lyrics-base-font:clamp(26px,3.5vw,48px)}.imm-overlay.is-idle .imm-lyrics-wrap :deep(.lyrics-reader.is-immersive .lyrics-toolbar),.imm-overlay.is-idle .imm-lyrics-wrap :deep(.lyrics-reader.is-immersive .lyrics-follow){opacity:0;transform:translateY(-8px);pointer-events:none}.imm-lyrics-wrap :deep(.lyrics-reader.is-immersive .lyrics-toolbar),.imm-lyrics-wrap :deep(.lyrics-reader.is-immersive .lyrics-follow){transition:opacity 220ms ease,transform 220ms ease}.imm-lyrics-empty{height:100%;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:10px;padding:20px;color:#ffffffa6;font-size:calc(14px * var(--font-scale,1));text-align:center}
.imm-info-cards{position:relative;z-index:4;max-width:820px;margin:-34px auto 0;display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px;transform:translate3d(0,0,0);opacity:1;transition:transform 420ms cubic-bezier(.3,0,0,1),opacity 340ms ease;transition-delay:0ms}.imm-overlay.is-idle .imm-info-cards{transform:translate3d(0,130px,0);opacity:0;pointer-events:none;transition-delay:240ms}.imm-card{background:#141618;border:1px solid #ffffff17;border-radius:12px;padding:20px;display:flex;flex-direction:column;gap:10px;min-width:0}.imm-card-wide{grid-column:1/-1}.imm-card h3{font-size:calc(15px * var(--font-scale,1));font-weight:700;letter-spacing:var(--heading-tracking,-.02em)}.imm-card p{font-size:calc(13px * var(--font-scale,1));line-height:var(--body-leading,1.7);color:var(--text-secondary,#b3b3b3);white-space:pre-wrap;overflow-wrap:anywhere}.imm-card .imm-card-title{color:#fff;font-weight:700;font-size:calc(15px * var(--font-scale,1))}.imm-credits{display:grid;gap:10px}.imm-credits div{display:flex;justify-content:space-between;gap:12px;font-size:13px}.imm-credits dt{color:var(--text-secondary,#b3b3b3);flex-shrink:0}.imm-credits dd{margin:0;color:#fff;font-weight:600;overflow-wrap:anywhere;text-align:right}.imm-next-row{display:flex;align-items:center;justify-content:space-between;gap:12px}.imm-next-row>div{min-width:0}.imm-next-row strong{display:block;font-size:14px;overflow-wrap:anywhere}.imm-next-row small{display:block;font-size:12px;color:var(--text-secondary,#b3b3b3);margin-top:3px;font-variant-numeric:tabular-nums}.imm-next-btn{padding:6px 14px;border-radius:999px;border:1px solid #ffffff3d;font-size:12px;font-weight:600;flex-shrink:0}.imm-next-btn:hover{background:#ffffff1a;border-color:#fff}
.imm-idle-caption{position:absolute;left:32px;bottom:30px;z-index:15;max-width:calc(100% - 64px);opacity:0;transform:translate3d(0,14px,0);pointer-events:none;transition:opacity 360ms cubic-bezier(.3,0,0,1),transform 360ms cubic-bezier(.3,0,0,1);transition-delay:0ms}.imm-overlay.is-idle .imm-idle-caption{opacity:1;transform:translate3d(0,0,0);transition-delay:420ms}.imm-idle-caption strong{display:block;font-size:calc(20px * var(--font-scale,1));font-weight:800;letter-spacing:var(--heading-tracking,-.02em);text-shadow:0 2px 16px #000a;overflow-wrap:anywhere}.imm-idle-caption span{display:block;font-size:13.5px;color:#ffffffc7;margin-top:3px}
.imm-bottom-bar{position:absolute;left:0;right:0;bottom:0;min-height:78px;padding:8px 22px max(8px,env(safe-area-inset-bottom));background:#000;border-top:1px solid #ffffff14;display:grid;grid-template-columns:minmax(0,1fr) minmax(240px,1.2fr) minmax(0,1fr);align-items:center;gap:16px;z-index:25;transform:translate3d(0,0,0);opacity:1;transition:transform 360ms cubic-bezier(.3,0,0,1),opacity 300ms ease;transition-delay:0ms}.imm-overlay.is-idle .imm-bottom-bar{transform:translate3d(0,100%,0);opacity:0;pointer-events:none;transition-delay:0ms}.imm-bar-meta{display:flex;align-items:center;gap:12px;min-width:0}.imm-bar-thumb{width:44px;height:44px;border-radius:4px;object-fit:cover;flex-shrink:0}.imm-bar-thumb-empty{display:grid;place-items:center;background:#1f1f1f;color:var(--primary,#1ed760)}.imm-bar-copy{min-width:0}.imm-bar-copy a{display:block;color:inherit}.imm-bar-copy a:hover{text-decoration:underline}.imm-bar-copy strong,.imm-bar-copy span{display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.imm-bar-copy strong{font-size:13.5px}.imm-bar-copy span{font-size:12px;color:var(--text-secondary,#b3b3b3);margin-top:2px}.imm-bar-center{display:flex;flex-direction:column;align-items:center;gap:2px;min-width:0}.imm-bar-controls{display:flex;align-items:center;gap:12px}.imm-play-btn{width:34px;height:34px;border-radius:50%;background:#fff;color:#0b0d0c;display:grid;place-items:center}.imm-play-btn:active{transform:scale(.95)}.imm-timeline{width:100%;display:flex;align-items:center;gap:8px;font-size:12px;color:var(--text-secondary,#b3b3b3);font-variant-numeric:tabular-nums}.imm-timeline>span{flex-shrink:0}.imm-timeline :deep(.player-slider){flex:1;min-width:0}.imm-bar-right{display:flex;justify-content:flex-end;font-size:12px;color:var(--text-secondary,#b3b3b3)}.imm-overlay button:disabled{opacity:.4;cursor:not-allowed}.imm-overlay :is(button,input,[tabindex]):focus-visible{outline:2px solid var(--focus-ring,#fff);outline-offset:3px}
@media(max-width:720px){.imm-drag-handle{display:block}.imm-topbar{padding-inline:12px;gap:8px}.imm-source{font-size:12px}.imm-tools{gap:2px}.imm-tool-btn{width:36px;height:36px}.imm-mode-btn{width:auto;min-width:36px;padding-inline:8px;border-radius:10px;gap:5px;font-size:11px}.imm-mode-btn span{white-space:nowrap}.imm-sep{margin-inline:2px}.imm-scroll{padding-inline:16px;padding-bottom:160px}.imm-info-cards{grid-template-columns:1fr}.imm-bottom-bar{grid-template-columns:1fr;gap:6px;padding-inline:16px}.imm-bar-meta{display:flex;justify-content:center;text-align:center}.imm-bar-meta .imm-bar-thumb,.imm-bar-copy span{display:none}.imm-bar-copy{max-width:100%}.imm-bar-copy a{padding:6px 0}.imm-bar-right{display:none}.imm-bar-center{width:100%}.imm-idle-caption{left:20px;bottom:24px}.imm-media-frame{width:min(340px,70vw)}}
@media(prefers-reduced-motion:reduce){.imm-fade-enter-active,.imm-fade-leave-active,.imm-topbar,.imm-bottom-bar,.imm-info-cards,.imm-visual-stage,.imm-idle-caption,.imm-tool-btn,.imm-play-btn{transition:none!important;transition-delay:0ms!important}.imm-overlay.is-idle .imm-visual-stage{transform:none!important}.imm-tool-btn:active,.imm-play-btn:active{transform:none}.imm-visual-stage{will-change:auto}.imm-timeline :deep(*){transition:none!important}}
</style>
