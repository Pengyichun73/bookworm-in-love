<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import { usePlaylistsStore } from '../stores/playlists';
import { useStudyFocusStore } from '../stores/studyFocus';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';
import TranscriptPanel from './TranscriptPanel.vue';
import SleepTimerControl from './SleepTimerControl.vue';
import PlayerSlider from './PlayerSlider.vue';
import SleepCountdown from './SleepCountdown.vue';
import PlaybackHelp from './PlaybackHelp.vue';
import SeekControls from './SeekControls.vue';
import MiniPlayer from './MiniPlayer.vue';
import ProgressSyncStatus from './ProgressSyncStatus.vue';
import PlaybackSpeedControl from './PlaybackSpeedControl.vue';
import PlaybackRemaining from './PlaybackRemaining.vue';
import ListeningBookmarks from './ListeningBookmarks.vue';
import PlaybackQueue from './PlaybackQueue.vue';
import { seekBackwardSeconds, seekForwardSeconds } from '../utils/playback';
import { useImageReveal } from '../composables/useImageReveal';
import { demoAudioUrl } from '../config';
import { useOverlay, useOverlayHostStyle } from '../composables/useOverlay';
import { useSwipeDismiss } from '../composables/useSwipeDismiss';
import { useAlbumPalette } from '../composables/useAlbumPalette';
import OverlayBackdrop from './OverlayBackdrop.vue';
import { useImmersiveNowPlaying } from '../composables/useImmersiveNowPlaying';
import { hasTranscriptSidebar, transcriptSidebarTab, usePlaybackPanels } from '../composables/useTranscriptSidebar';

const player = usePlayerStore();
const playlists = usePlaylistsStore();
const studyFocus = useStudyFocusStore();
const immersive = useImmersiveNowPlaying();
usePlaybackPanels(player, studyFocus, immersive.state);

function openNowPlaying(event: MouseEvent) {
  if (!player.chapter || !matchMedia('(max-width: 720px)').matches || event.button !== 0
    || event.ctrlKey || event.metaKey || event.altKey || event.shiftKey) return;
  event.preventDefault();
  void immersive.show({ trackKey: String(player.chapter.id), initialMode: 'cover' }, event.currentTarget as HTMLElement);
}

const playerRoot = ref<HTMLElement>();
const playerOverlayStyle = useOverlayHostStyle(() => playerRoot.value);
const { image, ready, failed, reveal, fail } = useImageReveal(() => player.album?.cover);
const playerPalette = useAlbumPalette(() => player.album?.id, () => player.chapter?.coverUrl || player.album?.cover, () => player.chapter ?? undefined);
const playerBarStyle = computed(() => ({
  ...playerOverlayStyle.value,
  '--player-ambient': hasTrack.value ? playerPalette.value.accent : 'transparent',
}));
const positionPreview = ref<number | null>(null);
const displayPosition = computed(() => positionPreview.value ?? player.position);
const timeLabel = ref<HTMLElement>();
let timeFrame = 0;
function paintTime() {
  if (!player.playing || document.hidden) return;
  if (positionPreview.value === null && timeLabel.value) {
    const text = formatTime(player.readPosition());
    if (timeLabel.value.textContent !== text) timeLabel.value.textContent = text;
  }
  timeFrame = requestAnimationFrame(paintTime);
}
function restartTime() { cancelAnimationFrame(timeFrame); paintTime(); }
watch(() => player.playing, restartTime);
onMounted(() => { restartTime(); document.addEventListener('visibilitychange', restartTime); });
onBeforeUnmount(() => { cancelAnimationFrame(timeFrame); document.removeEventListener('visibilitychange', restartTime); });
const identityKey = computed(() => `${player.album?.id ?? ''}:${player.chapter?.id ?? ''}`);
const hasTrack = computed(() => Boolean(player.album && player.chapter));
const isSaved = computed(() => Boolean(player.album && playlists.contains(player.album, player.chapter)));
const progressScale = computed(() => Number.isFinite(player.duration) && player.duration > 0 && Number.isFinite(displayPosition.value) ? Math.min(1, Math.max(0, displayPosition.value / player.duration)) : 0);
const formatVolume = (value: number) => `${Math.round(value * 100)}%`;
const queueClose = ref<HTMLButtonElement>();
const queuePanel = ref<HTMLElement>();
const queueBody = ref<HTMLElement>();
const queueOverlay = useOverlay({ open: () => player.queueOpen, close: () => { player.queueOpen = false; }, panel: () => queuePanel.value, initialFocus: () => queueClose.value, modal: 'mobile' });
const queueSwipe = useSwipeDismiss({ enabled: () => player.queueOpen && queueOverlay.top.value, onDismiss: () => { player.queueOpen = false; }, scrollEl: () => queueBody.value, handleSelector: '.queue-drag-handle, .queue-panel > header' });
watch(identityKey, () => { positionPreview.value = null; }, { flush: 'sync' });
watch(() => player.queueOpen, value => document.documentElement.classList.toggle('queue-panel-open', value), { immediate: true, flush: 'sync' });
onBeforeUnmount(() => document.documentElement.classList.remove('queue-panel-open'));
function returnToDetails(tab: 'listening' | 'manage') { transcriptSidebarTab.value = tab; player.queueOpen = false; }
</script>

<template>
  <footer ref="playerRoot" class="player-bar" :style="playerBarStyle" :class="{ 'has-track': hasTrack, 'is-playing': player.playing }" aria-label="音频播放器">
    <div class="playing-info">
      <Transition name="playing-swap"><div :key="identityKey" class="playing-identity">
        <RouterLink v-if="player.album && player.chapter" class="playing-cover" @click.capture="openNowPlaying" :to="`/track/${player.chapter.id}`" aria-label="查看当前声音详情"><img v-if="player.album.cover && !failed" ref="image" :key="player.album.cover" :src="player.album.cover" :alt="player.album.title" :class="{ 'is-ready': ready }" decoding="async" width="56" height="56" @load="reveal" @error="fail" /><AppIcon v-else name="BookOpen" :size="25" /></RouterLink>
        <span v-else class="playing-cover empty-cover"><AppIcon name="BookOpen" :size="25" /></span>
        <div class="playing-copy"><RouterLink v-if="player.chapter" class="playing-title-link" @click.capture="openNowPlaying" :to="`/track/${player.chapter.id}`"><strong>{{ player.chapter.title }}</strong></RouterLink><strong v-else>{{ player.restoring ? '正在找回上次的声音…' : '让好故事，在耳边发生。' }}</strong><span><RouterLink v-if="player.album" :to="`/album/${player.album.id}`">{{ player.album.title }}</RouterLink>{{ player.album ? ` · ${player.album.demo ? '演示音频' : player.album.creator || '查看专辑'}` : player.recoveryMessage || '选一本喜欢的书，开始你的声音旅程' }}</span><small v-if="player.restoredPending" class="player-restored" :title="player.recoveryMessage"><AppIcon name="History" :size="10" />已恢复 {{ formatTime(player.position) }} · 点击继续</small></div>
      </div></Transition>
      <button v-if="player.album" class="icon-button player-favorite" :class="{ active: isSaved }" :aria-label="isSaved ? '管理当前声音的收录书架' : '收录当前声音到书架'" :title="isSaved ? '已收录 · 点击管理书架' : '收录当前声音到书架'" @click="playlists.choose(player.album, player.chapter)"><AppIcon name="Heart" :size="19" /></button>
      <TranscriptPanel follow-playback trigger-label="详情" />
      <MiniPlayer />
      <RouterLink v-if="player.chapter" class="icon-button track-expand-link" :to="`/track/${player.chapter.id}`" aria-label="打开声音播放页" title="打开声音播放页"><AppIcon name="ArrowUpRight" :size="18" /></RouterLink>
    </div>
    <div class="player-center">
      <div class="player-actions">
        <button class="icon-button minor-control" :disabled="!player.duration || player.loading" :aria-label="`后退${seekBackwardSeconds}秒`" :title="`后退${seekBackwardSeconds}秒（←）`" @click="player.seekBy(-1)"><AppIcon name="RotateCcw" :size="17" /></button>
        <button class="icon-button" :disabled="!hasTrack || player.loading || player.queuePageLoading" aria-label="上一章" @click="player.skip(-1)"><AppIcon name="SkipBack" :size="19" /></button>
        <button class="main-play" :disabled="!hasTrack || player.loading" :aria-label="player.playing ? '暂停' : player.restoredPending ? '从保存的位置继续播放' : '播放'" :aria-pressed="player.playing" :aria-busy="player.loading" @click="player.toggle()"><AppIcon :name="player.loading ? 'LoaderCircle' : player.playing ? 'Pause' : 'Play'" :size="22" :class="{ spin: player.loading }" /></button>
        <button class="icon-button" :disabled="!hasTrack || player.loading || player.queuePageLoading" aria-label="下一章" @click="player.skip(1)"><AppIcon name="SkipForward" :size="19" /></button>
        <button class="icon-button minor-control" :disabled="!player.duration || player.loading" :aria-label="`前进${seekForwardSeconds}秒`" :title="`前进${seekForwardSeconds}秒（→）`" @click="player.seekBy(1)"><AppIcon name="RotateCw" :size="17" /></button>
      </div>
      <div class="timeline"><span ref="timeLabel" :class="{ 'is-scrubbing': positionPreview !== null }">{{ formatTime(displayPosition) }}</span><PlayerSlider label="播放进度" :value="player.position" :max="player.duration" :disabled="!player.duration" :reset-key="identityKey" :format-value="formatTime" :read-live-value="player.readPosition" :live="player.playing" :range-start="studyFocus.pointA" :range-end="studyFocus.pointB" :range-active="studyFocus.abActive" @preview="positionPreview = $event" @commit="player.seek" /><span class="timeline-total">{{ formatTime(player.duration) }}<PlaybackRemaining v-if="hasTrack" compact :position="displayPosition" /></span></div>
    </div>
    <div class="player-options">
      <SleepCountdown />
      <PlaybackHelp />
      <button type="button" class="icon-button player-focus-entry" :class="{ active: studyFocus.panelOpen || studyFocus.hasActiveTool }" :aria-label="studyFocus.panelOpen ? '收起精听与专注工具' : '打开精听与专注工具'" aria-controls="study-focus-panel" :aria-expanded="studyFocus.panelOpen" title="精听与专注（AB 复读 / 声景 / 速记）" @click="studyFocus.togglePanel()"><AppIcon name="Sparkles" :size="18" /><span>{{ studyFocus.pomodoroPhase !== 'idle' ? formatTime(studyFocus.pomodoroRemainingSeconds) : '精听' }}</span><i v-if="studyFocus.hasActiveTool" class="focus-active-dot" aria-hidden="true" /></button>
      <div class="option-chip" :class="{ 'is-active': player.speed !== 1 }"><PlaybackSpeedControl /></div>
      <div class="option-chip" :class="{ 'is-active': player.timerMinutes > 0 || player.timerAtChapterEnd }"><SleepTimerControl /></div>
      <button class="icon-button player-queue-entry" :class="{ active: player.queueOpen }" :aria-label="player.queueOpen ? '收起播放队列' : '点击打开播放队列'" aria-controls="playback-queue-panel" :aria-expanded="player.queueOpen" @click="player.queueOpen = !player.queueOpen"><AppIcon name="ListMusic" :size="20" /><span>队列</span></button>
      <div class="volume-control"><button class="icon-button" :aria-label="player.volume ? '静音' : '恢复音量'" @click="player.setVolume(player.volume ? 0 : 0.7)"><AppIcon :name="player.volume ? 'Volume2' : 'VolumeX'" :size="18" /></button><PlayerSlider label="音量" :value="player.volume" :max="1" :step="0.01" :format-value="formatVolume" commit-on-input @commit="player.setVolume" /></div>
    </div>
    <div class="mobile-play-control"><button type="button" class="icon-button mobile-focus-btn" :class="{ active: studyFocus.panelOpen || studyFocus.hasActiveTool }" aria-label="精听与专注工具" :aria-expanded="studyFocus.panelOpen" @click="studyFocus.togglePanel()"><AppIcon name="Sparkles" :size="18" /></button><button class="icon-button" :class="{ active: player.queueOpen }" :aria-label="player.queueOpen ? '关闭移动端播放队列' : '打开移动端播放队列'" :aria-controls="player.queueOpen ? 'playback-queue-panel' : undefined" :aria-expanded="player.queueOpen" @click="player.queueOpen = !player.queueOpen"><AppIcon name="ListMusic" :size="20" /></button><button class="main-play" :disabled="!hasTrack || player.loading" :aria-label="player.playing ? '暂停' : '播放'" @click="player.toggle()"><AppIcon :name="player.loading ? 'LoaderCircle' : player.playing ? 'Pause' : 'Play'" :size="19" :class="{ spin: player.loading }" /></button></div>
    <span v-if="hasTrack" class="mobile-progress-track" aria-hidden="true"><i :style="{ transform: `scaleX(${progressScale})` }" /></span>
  </footer>
  <Teleport to="body">
  <OverlayBackdrop :visible="player.queueOpen && queueOverlay.modal.value && queueOverlay.blocking.value" :layer="queueOverlay.layer.value" />
  <Transition name="queue-replace" :duration="320"><div v-if="player.queueOpen" class="queue-stage" :style="queueOverlay.style.value"><aside id="playback-queue-panel" ref="queuePanel" class="queue-panel" :class="{ 'is-dragging': queueSwipe.dragging.value }" :style="queueSwipe.dragStyle.value" role="dialog" :aria-modal="queueOverlay.modal.value || undefined" aria-label="当前播放列表" v-on="queueSwipe.handlers">
    <div class="queue-drag-handle" aria-hidden="true"><span></span></div>
    <header><div><span class="eyebrow">LISTENING QUEUE</span><h2>播放列表 <small v-if="player.chapters.length" class="queue-counter" aria-label="当前声音序号与已载入数量">{{ player.chapterIndex + 1 }} / {{ player.chapters.length }} 已载入</small></h2></div><button ref="queueClose" class="icon-button" aria-label="关闭播放列表" @click="player.queueOpen = false"><AppIcon name="X" /></button></header>
    <nav class="queue-tabs" aria-label="声音侧栏视图"><template v-if="hasTranscriptSidebar()"><button @click="returnToDetails('listening')">正在聆听</button><button @click="returnToDetails('manage')">字幕管理</button></template><button aria-pressed="true">队列</button></nav>
    <div class="queue-tools"><div class="option-chip" :class="{ 'is-active': player.speed !== 1 }"><PlaybackSpeedControl /></div><div class="option-chip" :class="{ 'is-active': player.timerMinutes > 0 || player.timerAtChapterEnd }"><SleepTimerControl /></div></div>
    <div ref="queueBody" class="queue-body"><PlaybackQueue /><details class="queue-secondary-tools"><summary>进度、书签与更多播放工具</summary><div class="queue-quick-tools"><SeekControls /><SleepCountdown /></div><p v-if="player.album?.demo" class="soft-note">{{ demoAudioUrl ? '演示音源仅用于播放器体验，并非书籍正文。' : '未配置演示音源，请选择真实音乐。' }}</p>
    <ProgressSyncStatus />
    <PlaybackRemaining v-if="hasTrack" />
    <ListeningBookmarks v-if="player.album && player.chapter" :album="player.album" :chapter="player.chapter" />
    </details>
    </div>
  </aside></div></Transition>
  </Teleport>
</template>

<style scoped>
.queue-stage{position:fixed;top:var(--listening-panel-top);right:8px;bottom:var(--listening-panel-bottom);width:var(--now-playing-width,368px);overflow:hidden;border-radius:var(--radius-panel);pointer-events:none}
.queue-stage>.queue-panel{position:absolute;inset:0;width:100%;height:100%;max-height:none;margin:0;min-height:0;border-color:var(--line-soft);border-radius:inherit;pointer-events:auto;box-shadow:none;transform:translate3d(0,0,0)}
.queue-replace-enter-active>.queue-panel,.queue-replace-leave-active>.queue-panel{transition:transform 320ms cubic-bezier(.4,0,.2,1);will-change:transform}
.queue-replace-enter-from>.queue-panel,.queue-replace-leave-to>.queue-panel{transform:translate3d(0,100%,0)}
.queue-replace-leave-active>.queue-panel{pointer-events:none}
@media(max-width:720px){.queue-stage{top:8px;left:8px;right:8px;bottom:calc(132px + env(safe-area-inset-bottom));width:auto}}
@media(prefers-reduced-motion:reduce){.queue-replace-enter-active>.queue-panel,.queue-replace-leave-active>.queue-panel{transition:none}}
.player-restored{display:flex;align-items:center;gap:4px;color:var(--primary);font-size:9px;line-height:1.5;margin-top:3px;font-variant-numeric:tabular-nums;animation:resume-arrive 200ms ease}.main-play:active:not(:disabled){transform:scale(.93)}@keyframes resume-arrive{from{opacity:0;transform:translateY(3px)}to{opacity:1;transform:none}}@media(prefers-reduced-motion:reduce){.player-restored{animation:none}.main-play:active:not(:disabled){transform:none}}@media(max-width:720px){.player-restored{font-size:8px;margin-top:1px}}
.timeline-total{display:flex;flex-direction:column;align-items:center;gap:1px;line-height:1.2}
.queue-quick-tools{display:flex;align-items:center;gap:12px;flex-wrap:wrap;margin-bottom:12px}
@media(max-width:1100px){.player-options>:deep(.playback-help){display:none}}
.playing-info{position:relative}.playing-identity{display:flex;align-items:center;gap:12px;min-width:0;flex:1}.playing-copy{min-width:0;flex:1}.playing-copy strong,.playing-copy>span{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.playing-copy>span{font-size:10px;color:var(--muted);margin-top:5px}.playing-cover{display:grid;place-items:center;aspect-ratio:1;background:var(--surface-elevated);color:var(--muted)}.playing-cover img{width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity var(--motion-hover) var(--ease-standard)}.playing-cover img.is-ready{opacity:1}
.playing-swap-enter-active{transition:opacity var(--motion-hover) var(--ease-standard),transform var(--motion-hover) var(--ease-standard)}.playing-swap-enter-from{opacity:0;transform:translate3d(0,4px,0)}.playing-swap-leave-active{position:absolute;pointer-events:none;opacity:0;transition:none}
.timeline{gap:10px}.timeline>span{min-width:40px;flex-shrink:0;text-align:center;font-variant-numeric:tabular-nums}.timeline :deep(.player-slider){flex:1}.volume-control{width:110px;flex-shrink:0}.volume-control :deep(.player-slider){flex:1}
.queue-tools{display:flex;align-items:center;gap:20px;border-bottom:1px solid var(--line);padding:8px 0 12px;margin-bottom:12px}
.playing-title-link:hover{text-decoration:underline}.track-expand-link{flex-shrink:0}
.player-favorite.active{color:var(--primary)}.player-favorite.active :deep(svg){fill:currentColor}.timeline>span.is-scrubbing{color:var(--text)}
.option-chip{position:relative;display:inline-flex;flex-shrink:0}.option-chip.is-active :deep(.player-menu-trigger){color:var(--primary)}.option-chip.is-active:after{content:'';position:absolute;bottom:0;left:50%;width:3px;height:3px;border-radius:50%;background:var(--primary);pointer-events:none}
.queue-counter{display:inline-block;font-size:10px;font-weight:500;color:var(--muted);font-variant-numeric:tabular-nums;white-space:nowrap}
.main-play{transition:transform var(--motion-press) var(--ease-press),background-color var(--motion-hover),opacity var(--motion-hover)}.main-play:hover:not(:disabled){transform:scale(1.04)}.main-play:active:not(:disabled){transform:scale(.95)}.player-actions .icon-button:active:not(:disabled),.mobile-play-control .icon-button:active:not(:disabled){transform:scale(.95)}.player-bar button:disabled{cursor:not-allowed;opacity:.4}
.mobile-progress-track{display:none}
@media(min-width:721px) and (max-width:1100px){.player-favorite,.track-expand-link{display:none}.volume-control{width:84px}}
@media(min-width:721px){.playing-copy strong{font-size:14px}.playing-copy>span{font-size:12px}}
@media(max-width:720px){.track-expand-link,.player-favorite{display:none}.playing-identity{gap:10px}.playing-copy strong{font-size:12px}.playing-copy>span{font-size:10px}.playing-info{gap:5px}}
@media(max-width:720px){.mobile-progress-track{display:block;position:absolute;left:12px;right:12px;bottom:0;height:2px;border-radius:2px;background:var(--border-default);overflow:hidden;pointer-events:none}.mobile-progress-track>i{display:block;width:100%;height:100%;background:var(--primary);transform-origin:left center;transition:transform var(--motion-hover) linear}}
@media(prefers-reduced-motion:reduce){.main-play,.queue-row,.mobile-progress-track>i{transition:none}.main-play:hover:not(:disabled),.main-play:active:not(:disabled),.player-actions .icon-button:active:not(:disabled),.mobile-play-control .icon-button:active:not(:disabled){transform:none}}
.player-queue-entry{display:flex;align-items:center;gap:5px;flex-shrink:0;white-space:nowrap}.player-queue-entry>span{display:inline-block;flex-shrink:0;white-space:nowrap;font-size:12px}.player-queue-entry.active{color:var(--primary)}.queue-secondary-tools{margin-top:24px;font-size:12px;color:var(--muted);line-height:1.7}.queue-secondary-tools>summary{cursor:pointer;margin-bottom:12px}.queue-tabs{display:flex;gap:8px}.queue-tabs button{border-radius:999px;padding:8px 12px;background:var(--surface-elevated);font-size:12px}.queue-tabs button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}
.player-bar.has-track::before{content:'';position:absolute;inset:0;pointer-events:none;background:radial-gradient(48% 120% at 14% 0%,color-mix(in srgb,var(--player-ambient,transparent) 24%,transparent),transparent 72%);opacity:.85;transition:opacity var(--motion-ambient) var(--ease-standard)}
.player-bar>*{position:relative;z-index:1}
.player-focus-entry{position:relative;display:inline-flex;align-items:center;gap:5px;flex-shrink:0;white-space:nowrap;padding:6px 8px;border-radius:var(--radius-pill)}
.player-focus-entry>span{font-size:12px;font-variant-numeric:tabular-nums}
.player-focus-entry.active,.mobile-focus-btn.active{color:var(--primary)}
.focus-active-dot{position:absolute;top:5px;right:4px;width:5px;height:5px;border-radius:50%;background:var(--primary)}
.queue-drag-handle{display:none;justify-content:center;padding:0 0 8px;touch-action:none}
.queue-drag-handle span{width:36px;height:4px;border-radius:999px;background:var(--border-strong)}
.queue-panel.is-dragging{transition:none!important}
@media(max-width:720px){.queue-drag-handle{display:flex}.playing-info{max-width:calc(100% - 128px)}}
@media(min-width:721px) and (max-width:1100px){.player-focus-entry>span{display:none}}
</style>
