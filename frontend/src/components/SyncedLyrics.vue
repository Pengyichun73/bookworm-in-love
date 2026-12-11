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

const props = withDefaults(defineProps<{ cues: TranscriptCue[]; position: number; connected: boolean; seekable: boolean; posterSource?: LyricsPosterSource; variant?: 'default' | 'immersive' }>(), { variant: 'default' });
const emit = defineEmits<{ seek: [seconds: number] }>();
const display = useLyricsDisplayStore();
const auth = useAuthStore();
const visual = useVisualPreferencesStore();
const posterOpen = ref(false);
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
  <div class="lyrics-reader" :class="{ 'is-immersive': props.variant === 'immersive' }" :style="displayStyle">
    <div class="lyrics-toolbar" role="group" aria-label="歌词显示设置"><label>字号<select v-model="display.size" aria-label="歌词字号"><option value="small">小</option><option value="normal">标准</option><option value="large">大</option></select></label><button type="button" :aria-pressed="display.alignment === 'left'" @click="display.alignment = display.alignment === 'left' ? 'center' : 'left'">{{ display.alignment === 'left' ? '左对齐' : '居中' }}</button><label><input v-model="display.showTimes" type="checkbox" />时间</label><button type="button" :aria-pressed="following" :disabled="!connected" @click="toggleFollowing">自动跟随</button><button v-if="posterAllowed" type="button" @click="posterOpen = true">片段海报</button></div>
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
.lyrics-reader.is-immersive{--lyrics-base-font:clamp(28px,3.6vw,46px)}.lyrics-reader.is-immersive .lyrics-toolbar,.lyrics-reader.is-immersive .lyrics-follow{background:rgba(18,18,18,.76);border:1px solid rgba(255,255,255,.16);border-radius:999px;backdrop-filter:blur(8px);color:rgba(255,255,255,.9);font-size:12px}.lyrics-reader.is-immersive .lyrics-toolbar{margin:0 10px 10px;padding:8px 12px;gap:8px}.lyrics-reader.is-immersive .lyrics-toolbar select,.lyrics-reader.is-immersive .lyrics-toolbar button{color:rgba(255,255,255,.9);background:rgba(0,0,0,.24);border-color:rgba(255,255,255,.16);font-size:12px;border-radius:999px}.lyrics-reader.is-immersive .lyrics-toolbar button:hover,.lyrics-reader.is-immersive .lyrics-toolbar button[aria-pressed=true]{color:#fff;border-color:#1ed760}.lyrics-reader.is-immersive .lyrics-lines{gap:34px;padding-inline:34px}.lyrics-reader.is-immersive .lyrics-lines button{color:rgba(255,255,255,.36);font-size:var(--lyrics-base-font);font-weight:800;line-height:1.45;letter-spacing:-.035em}.lyrics-reader.is-immersive .lyrics-lines button.passed{color:rgba(255,255,255,.62)}.lyrics-reader.is-immersive .lyrics-lines button.current{color:#fff;transform:scale(1.025)}.lyrics-reader.is-immersive .lyrics-follow{margin:10px 10px 0;padding:8px 14px;min-height:42px}.lyrics-reader.is-immersive .lyrics-follow button{color:#fff;font-size:12px}.lyrics-reader.is-immersive .lyrics-follow button:hover{color:#1ed760}.lyrics-reader.is-immersive .lyrics-viewport{mask-image:linear-gradient(180deg,transparent 0%,#000 14%,#000 86%,transparent 100%)}
@media(max-width:720px){.lyrics-reader{--lyrics-base-font:27px}.lyrics-lines{padding-inline:24px;gap:22px}.lyrics-follow{padding:12px 20px}}
@media(prefers-reduced-motion:reduce){.lyrics-lines button{transition:none;transform:none}}
</style>
