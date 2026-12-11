<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import type { TranscriptCue } from '../api/transcripts';
import AppIcon from './AppIcon.vue';
import { useLyricsDisplayStore } from '../stores/lyricsDisplay';
import { useAuthStore } from '../stores/auth';
import { formatTime } from '../utils/storage';
import type { LyricsPosterSource } from '../utils/lyricsPoster';
import LyricsPosterDialog from './LyricsPosterDialog.vue';
import { useVisualPreferencesStore } from '../stores/visualPreferences';

const props = withDefaults(defineProps<{ cues: TranscriptCue[]; position: number; connected: boolean; seekable: boolean; posterSource?: LyricsPosterSource; variant?: 'panel' | 'detail' | 'immersive' }>(), { variant: 'detail' });
const emit = defineEmits<{ seek: [seconds: number] }>();
const display = useLyricsDisplayStore();
const auth = useAuthStore();
const visual = useVisualPreferencesStore();
const posterOpen = ref(false);
const controlsOpen = ref(false);
const posterAllowed = computed(() => Boolean(props.posterSource && Number.isSafeInteger(props.posterSource.trackId) && props.posterSource.trackId > 0 && Number.isSafeInteger(props.posterSource.revisionId) && props.posterSource.revisionId > 0 && props.cues.length));
const displayStyle = computed(() => ({ '--lyrics-font-scale': display.size === 'small' ? .85 : display.size === 'large' ? 1.15 : 1, '--lyrics-text-align': display.alignment }));
const viewport = ref<HTMLElement>();
const following = ref(true);
const manuallyPaused = ref(false);
const positionMs = computed(() => props.position * 1000);
const maximumEnds = computed(() => {
  let maximum = -Infinity;
  return props.cues.map(cue => { maximum = Math.max(maximum, cue.endMs); return maximum; });
});
const active = computed(() => {
  if (!props.connected) return -1;
  const now = positionMs.value;
  let lower = 0;
  let upper = maximumEnds.value.length - 1;
  let candidate = props.cues.length;
  while (lower <= upper) {
    const middle = Math.floor((lower + upper) / 2);
    if (maximumEnds.value[middle]! > now) { candidate = middle; upper = middle - 1; }
    else lower = middle + 1;
  }
  return candidate < props.cues.length && props.cues[candidate]!.startMs <= now ? candidate : -1;
});
const motionPreference = window.matchMedia('(prefers-reduced-motion: reduce)');
const reducedMotion = ref(motionPreference.matches);
let resumeTimer: ReturnType<typeof setTimeout> | undefined;
let resizeObserver: ResizeObserver | undefined;
let scrollFrame = 0;
let wheelTimer: ReturnType<typeof setTimeout> | undefined;
let touchOrigin: number | undefined;
let touching = false;
let disposed = false;

function scrollCurrent() {
  void nextTick(() => {
    cancelAnimationFrame(scrollFrame);
    if (disposed || !following.value || touching || !props.connected || document.hidden || !viewport.value) return;
    scrollFrame = requestAnimationFrame(() => {
      if (disposed || !following.value || touching || document.hidden || !props.connected || !viewport.value) return;
      const line = viewport.value.querySelector<HTMLElement>(`[data-line="${active.value}"]`);
      if (!line || !viewport.value.clientHeight) return;
      const top = line.offsetTop - viewport.value.clientHeight / 2 + line.clientHeight / 2;
      if (Math.abs(viewport.value.scrollTop - top) > 1) viewport.value.scrollTo({ top, behavior: reducedMotion.value || visual.effectiveReducedMotion ? 'instant' : 'smooth' });
    });
  });
}

function updateLayout() {
  if (!viewport.value?.clientHeight) return;
  viewport.value.style.setProperty('--lyrics-vertical-inset', `${viewport.value.clientHeight / 2}px`);
  scrollCurrent();
}

function follow() { clearTimeout(resumeTimer); clearTimeout(wheelTimer); manuallyPaused.value = false; following.value = true; scrollCurrent(); }
function toggleFollowing() {
  if (!following.value) { follow(); return; }
  manuallyPaused.value = true;
  browse();
}
function browse() {
  cancelAnimationFrame(scrollFrame);
  if (viewport.value) viewport.value.scrollTo({ top: viewport.value.scrollTop, behavior: 'instant' });
  following.value = false;
  clearTimeout(resumeTimer);
  if (!touching && !manuallyPaused.value) resumeTimer = setTimeout(follow, 3000);
}
function wheel() { browse(); clearTimeout(wheelTimer); wheelTimer = setTimeout(browse, 150); }
function touchStart(event: TouchEvent) { touching = true; touchOrigin = event.touches[0]?.clientY; clearTimeout(resumeTimer); clearTimeout(wheelTimer); cancelAnimationFrame(scrollFrame); }
function touchMove(event: TouchEvent) { if (touchOrigin !== undefined && Math.abs((event.touches[0]?.clientY ?? touchOrigin) - touchOrigin) >= 10) browse(); }
function touchEnd() { touching = false; touchOrigin = undefined; if (!following.value) browse(); else scrollCurrent(); }
function seek(cue: TranscriptCue) { if (props.seekable) { follow(); emit('seek', cue.startMs / 1000); } }
function selectSize(size: 'small' | 'normal' | 'large') { display.size = size; }
function isActive(cue: TranscriptCue) { return props.connected && cue.startMs <= positionMs.value && positionMs.value < cue.endMs; }
function motionChanged(event: MediaQueryListEvent) { reducedMotion.value = event.matches; scrollCurrent(); }
function visibilityChanged() { if (document.hidden) cancelAnimationFrame(scrollFrame); else scrollCurrent(); }
watch([active, () => props.connected], scrollCurrent);
watch(() => visual.effectiveReducedMotion, scrollCurrent);
watch(() => props.cues, () => { touching = false; touchOrigin = undefined; follow(); });
watch([() => display.size, () => display.alignment, () => display.showTimes], () => { void nextTick(updateLayout); });
watch([() => auth.sessionRevision, () => auth.token, () => props.posterSource, () => props.cues], () => { posterOpen.value = false; }, { flush: 'sync' });
onMounted(() => {
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(updateLayout);
    if (viewport.value) resizeObserver.observe(viewport.value);
  } else window.addEventListener('resize', updateLayout);
  motionPreference.addEventListener('change', motionChanged);
  document.addEventListener('visibilitychange', visibilityChanged);
  updateLayout();
});
onBeforeUnmount(() => {
  disposed = true;
  clearTimeout(resumeTimer);
  clearTimeout(wheelTimer);
  cancelAnimationFrame(scrollFrame);
  resizeObserver?.disconnect();
  window.removeEventListener('resize', updateLayout);
  motionPreference.removeEventListener('change', motionChanged);
  document.removeEventListener('visibilitychange', visibilityChanged);
});
</script>

<template>
  <div class="lyrics-reader" :class="{ 'is-panel': props.variant === 'panel', 'is-detail': props.variant === 'detail', 'is-immersive': props.variant === 'immersive' }" :style="displayStyle">
    <div v-if="props.variant === 'panel'" class="lyrics-toolbar lyrics-toolbar-panel" role="group" aria-label="歌词显示设置"><button type="button" class="lyrics-settings-trigger" :aria-expanded="controlsOpen" aria-label="打开歌词显示设置" @click="controlsOpen = !controlsOpen"><AppIcon name="SlidersHorizontal" :size="15" /></button><div v-if="controlsOpen" class="lyrics-controls-popover"><div class="lyrics-size-switch" role="group" aria-label="歌词字号"><button v-for="size in ['small', 'normal', 'large'] as const" :key="size" type="button" :aria-pressed="display.size === size" @click="selectSize(size)">{{ size === 'small' ? '小' : size === 'normal' ? '标准' : '大' }}</button></div><button type="button" :aria-pressed="display.alignment === 'left'" @click="display.alignment = display.alignment === 'left' ? 'center' : 'left'">{{ display.alignment === 'left' ? '左对齐' : '居中' }}</button><button type="button" :aria-pressed="display.showTimes" @click="display.showTimes = !display.showTimes">时间</button><button type="button" :aria-pressed="following" :disabled="!connected" @click="toggleFollowing">自动跟随</button><button v-if="posterAllowed" type="button" @click="posterOpen = true">片段海报</button></div></div>
    <div v-else class="lyrics-toolbar" role="group" aria-label="歌词显示设置"><div class="lyrics-size-switch" role="group" aria-label="歌词字号"><button v-for="size in ['small', 'normal', 'large'] as const" :key="size" type="button" :aria-pressed="display.size === size" @click="selectSize(size)">{{ size === 'small' ? '小' : size === 'normal' ? '标准' : '大' }}</button></div><button type="button" :aria-pressed="display.alignment === 'left'" @click="display.alignment = display.alignment === 'left' ? 'center' : 'left'">{{ display.alignment === 'left' ? '左对齐' : '居中' }}</button><button type="button" :aria-pressed="display.showTimes" @click="display.showTimes = !display.showTimes">时间</button><button type="button" :aria-pressed="following" :disabled="!connected" @click="toggleFollowing">自动跟随</button><button v-if="posterAllowed" type="button" @click="posterOpen = true">片段海报</button></div>
    <p v-if="display.storageError" class="lyrics-display-note" role="status">显示设置已应用，但浏览器无法保存偏好。</p>
    <div ref="viewport" class="lyrics-viewport" tabindex="0" aria-label="滚动歌词与字幕" @wheel.passive="wheel" @touchstart.passive="touchStart" @touchmove.passive="touchMove" @touchend.passive="touchEnd" @touchcancel.passive="touchEnd" @keydown="['ArrowDown', 'ArrowUp', 'PageDown', 'PageUp', 'Home', 'End'].includes($event.key) && browse()">
      <div class="lyrics-lines"><button v-for="(cue, index) in cues" :key="`${index}-${cue.startMs}`" v-memo="[cue.text, cue.startMs, cue.endMs, connected, seekable, display.showTimes, isActive(cue), connected && positionMs >= cue.endMs]" :data-line="index" :class="{ current: isActive(cue), passed: connected && positionMs >= cue.endMs }" :aria-current="isActive(cue) ? 'true' : undefined" :disabled="!seekable" :title="seekable ? '跳转到这一句' : '播放当前声音后可定位'" @click="seek(cue)"><span v-if="display.showTimes" class="lyrics-timestamp">{{ formatTime(cue.startMs / 1000) }}</span><span>{{ cue.text }}</span></button></div>
    </div>
    <div class="lyrics-follow"><span>{{ !connected ? '播放此声音后，字幕将随进度滚动' : !seekable ? '正在等待音频就绪' : '点击一句，跳转到对应位置' }}</span><button v-if="!following && connected" @click="follow"><AppIcon name="AudioLines" :size="13" />回到当前句</button></div>
  </div>
  <LyricsPosterDialog v-if="posterOpen && posterAllowed && posterSource" :source="posterSource" :cues="cues" :position="position" @close="posterOpen = false" />
</template>

<style scoped>
.lyrics-reader{display:flex;flex-direction:column;min-height:0;height:100%}.lyrics-viewport{position:relative;flex:1;min-height:0;overflow-y:auto;overflow-x:hidden;overscroll-behavior:contain;scrollbar-width:thin;scrollbar-gutter:stable both-edges;scrollbar-color:#ffffff30 transparent;mask-image:linear-gradient(transparent 0%,#000 11%,#000 89%,transparent 100%)}
.lyrics-lines{padding:var(--lyrics-vertical-inset,160px) 28px;display:grid;gap:24px}.lyrics-lines button{display:block;width:100%;text-align:var(--lyrics-text-align,center);color:var(--text-tertiary);font-size:calc(var(--lyrics-base-font,clamp(23px,2.8vw,39px)) * var(--lyrics-font-scale,1));font-weight:750;line-height:1.65;letter-spacing:-.035em;white-space:pre-wrap;overflow-wrap:anywhere;transition:color var(--motion-hover) var(--ease-standard),transform var(--motion-panel) var(--ease-out-expo);transform-origin:var(--lyrics-text-align,center) center}.lyrics-lines button.passed{color:var(--text-secondary)}.lyrics-lines button.current{color:var(--text-primary);transform:scale(1.025)}.lyrics-lines button:not(:disabled):hover{color:var(--text-primary);text-decoration:underline;text-decoration-thickness:1px;text-underline-offset:8px}.lyrics-lines button:disabled{cursor:default;opacity:1}.lyrics-lines button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:7px}.lyrics-follow{display:flex;justify-content:space-between;gap:10px;align-items:center;padding:14px 26px;color:var(--text-secondary);font-size:10px;min-height:48px}.lyrics-follow button{display:flex;gap:5px;align-items:center;color:var(--text-primary);white-space:nowrap}
.lyrics-toolbar{display:flex;align-items:center;flex-wrap:wrap;gap:8px;padding:10px 18px;flex-shrink:0;color:var(--text-secondary);font-size:10px;background:rgba(18,18,18,.82);border:1px solid rgba(255,255,255,.14);border-radius:12px}.lyrics-toolbar label{display:flex;align-items:center;gap:5px}.lyrics-toolbar select,.lyrics-toolbar button{background:var(--surface-overlay);color:var(--text-primary);border:1px solid var(--line);border-radius:12px;padding:5px 8px;min-height:30px;font:inherit}.lyrics-toolbar button[aria-pressed=true]{border-color:var(--text-secondary)}.lyrics-toolbar button:disabled{opacity:.4}.lyrics-toolbar :is(button,input,select):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.lyrics-timestamp{display:block;font-size:11px;font-weight:500;color:var(--text-secondary);font-variant-numeric:tabular-nums;letter-spacing:normal}.lyrics-display-note{font-size:10px;color:var(--muted);padding:0 18px}.lyrics-toolbar input{accent-color:var(--primary)}
.lyrics-reader.is-immersive{--lyrics-base-font:clamp(22px,2.5vw,34px);position:relative}.lyrics-reader.is-immersive .lyrics-toolbar{align-self:center;width:fit-content;margin:0 auto 8px;padding:4px 8px;gap:4px;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.09);border-radius:999px;backdrop-filter:blur(12px);color:rgba(255,255,255,.75);font-size:12px;opacity:.72;transition:opacity 180ms ease,background-color 180ms ease}.lyrics-reader.is-immersive .lyrics-toolbar:hover,.lyrics-reader.is-immersive .lyrics-toolbar:focus-within{opacity:1;background:rgba(255,255,255,.1)}.lyrics-reader.is-immersive .lyrics-toolbar select,.lyrics-reader.is-immersive .lyrics-toolbar button{background:transparent;border:0;border-radius:999px;padding:4px 10px;min-height:28px;font:inherit;font-size:12px;color:rgba(255,255,255,.75);transition:background-color 150ms ease,color 150ms ease}.lyrics-reader.is-immersive .lyrics-toolbar button:hover,.lyrics-reader.is-immersive .lyrics-toolbar button[aria-pressed=true]{background:rgba(255,255,255,.14);color:#fff}.lyrics-reader.is-immersive .lyrics-toolbar button[aria-pressed=true]:hover{color:#1ed760}.lyrics-reader.is-immersive .lyrics-toolbar label{color:rgba(255,255,255,.75);font-size:12px}.lyrics-reader.is-immersive .lyrics-lines{gap:24px;padding-inline:24px}.lyrics-reader.is-immersive .lyrics-lines button{color:rgba(255,255,255,.28);font-size:calc(var(--lyrics-base-font) * var(--lyrics-font-scale,1));font-weight:700;line-height:1.5;letter-spacing:-.035em}.lyrics-reader.is-immersive .lyrics-lines button.passed{color:rgba(255,255,255,.52)}.lyrics-reader.is-immersive .lyrics-lines button.current{color:#fff;font-weight:800;transform:scale(1.03);text-shadow:0 2px 18px rgba(0,0,0,.35)}.lyrics-reader.is-immersive .lyrics-lines button:not(:disabled):hover{color:rgba(255,255,255,.88);text-decoration:none}.lyrics-reader.is-immersive .lyrics-follow{position:absolute;left:50%;bottom:10px;transform:translateX(-50%);margin:0;padding:0;min-height:0;background:transparent;border:0;backdrop-filter:none;pointer-events:none;z-index:4}.lyrics-reader.is-immersive .lyrics-follow>span{display:none}.lyrics-reader.is-immersive .lyrics-follow button{pointer-events:auto;padding:7px 14px;border:1px solid rgba(255,255,255,.18);border-radius:999px;background:rgba(20,20,20,.72);backdrop-filter:blur(12px);color:#fff;font-size:12px;font-weight:600;transition:background-color 150ms ease,color 150ms ease}.lyrics-reader.is-immersive .lyrics-follow button:hover{color:#1ed760}.lyrics-reader.is-immersive .lyrics-viewport{scrollbar-width:none;scrollbar-gutter:auto;mask-image:linear-gradient(180deg,transparent 0%,#000 16%,#000 84%,transparent 100%)}.lyrics-reader.is-immersive .lyrics-viewport::-webkit-scrollbar{display:none}
 .lyrics-reader.is-panel{--lyrics-base-font:18px}.lyrics-reader.is-panel .lyrics-toolbar-panel{position:relative;align-self:flex-end;width:auto;margin:0;padding:5px 8px;background:transparent;border:0;border-radius:0}.lyrics-reader.is-panel .lyrics-settings-trigger{display:grid;place-items:center;min-height:28px;padding:5px;color:var(--text-secondary);background:transparent;border:0;border-radius:50%}.lyrics-reader.is-panel .lyrics-settings-trigger:hover,.lyrics-reader.is-panel .lyrics-settings-trigger[aria-expanded=true]{background:var(--raised);color:var(--text-primary)}.lyrics-controls-popover{position:absolute;right:0;top:calc(100% + 5px);z-index:5;display:flex;flex-wrap:wrap;align-items:center;gap:4px;min-width:190px;padding:7px;background:var(--surface-overlay);border:1px solid var(--line);border-radius:9px;box-shadow:var(--shadow-overlay)}.lyrics-controls-popover button,.lyrics-size-switch button{min-height:27px;padding:4px 8px;border:0;border-radius:999px;background:transparent;color:var(--text-secondary);font:inherit;font-size:10px}.lyrics-controls-popover button:hover,.lyrics-controls-popover button[aria-pressed=true],.lyrics-size-switch button[aria-pressed=true]{background:var(--raised);color:var(--text-primary)}.lyrics-size-switch{display:flex;gap:2px;padding:2px;border-radius:999px;background:var(--surface)}.lyrics-reader.is-panel .lyrics-lines{gap:16px;padding-inline:16px}.lyrics-reader.is-panel .lyrics-lines button{font-size:calc(18px * var(--lyrics-font-scale,1));line-height:1.55}.lyrics-reader.is-panel .lyrics-viewport,.lyrics-reader.is-detail .lyrics-viewport{scrollbar-width:none;scrollbar-gutter:auto}.lyrics-reader.is-panel .lyrics-viewport::-webkit-scrollbar,.lyrics-reader.is-detail .lyrics-viewport::-webkit-scrollbar{display:none}.lyrics-reader.is-panel .lyrics-follow,.lyrics-reader.is-detail .lyrics-follow{position:absolute;left:50%;bottom:8px;transform:translateX(-50%);margin:0;padding:0;min-height:0;pointer-events:none;z-index:4}.lyrics-reader.is-panel .lyrics-follow>span,.lyrics-reader.is-detail .lyrics-follow>span{display:none}.lyrics-reader.is-panel .lyrics-follow button,.lyrics-reader.is-detail .lyrics-follow button{pointer-events:auto;padding:7px 13px;border:1px solid var(--line);border-radius:999px;background:var(--surface-overlay);color:var(--text-primary);font-size:10px;box-shadow:0 8px 24px #0004}.lyrics-reader.is-panel .lyrics-follow button:hover,.lyrics-reader.is-detail .lyrics-follow button:hover{color:var(--primary)}.lyrics-reader.is-detail{--lyrics-base-font:clamp(20px,2.1vw,28px)}.lyrics-reader.is-detail .lyrics-toolbar{justify-content:space-between;background:transparent;border:0;border-bottom:1px solid rgba(255,255,255,.08);border-radius:0;padding:8px 20px}.lyrics-reader.is-detail .lyrics-toolbar>button,.lyrics-reader.is-detail .lyrics-size-switch button{background:transparent;border:0;border-radius:999px;color:var(--text-secondary);padding:4px 9px;min-height:28px}.lyrics-reader.is-detail .lyrics-toolbar>button:hover,.lyrics-reader.is-detail .lyrics-toolbar>button[aria-pressed=true],.lyrics-reader.is-detail .lyrics-size-switch button[aria-pressed=true]{background:var(--raised);color:var(--text-primary)}.lyrics-reader.is-detail .lyrics-lines{gap:20px;padding-inline:32px}.lyrics-reader.is-detail .lyrics-lines button{font-size:calc(var(--lyrics-base-font) * var(--lyrics-font-scale,1));line-height:1.6;color:rgba(255,255,255,.32)}.lyrics-reader.is-detail .lyrics-lines button.passed{color:rgba(255,255,255,.56)}.lyrics-reader.is-detail .lyrics-lines button.current{color:#fff;font-weight:800}.lyrics-reader.is-detail .lyrics-lines button:not(:disabled):hover{text-decoration:none;color:rgba(255,255,255,.88)}
@media(max-width:720px){.lyrics-reader{--lyrics-base-font:27px}.lyrics-lines{padding-inline:24px;gap:22px}.lyrics-follow{padding:12px 20px}}
@media(prefers-reduced-motion:reduce){.lyrics-lines button{transition:none;transform:none}}
</style>
