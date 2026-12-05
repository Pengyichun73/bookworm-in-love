<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import type { TranscriptCue } from '../api/transcripts';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ cues: TranscriptCue[]; position: number; connected: boolean; seekable: boolean }>();
const emit = defineEmits<{ seek: [seconds: number] }>();
const viewport = ref<HTMLElement>();
const following = ref(true);
const positionMs = computed(() => props.position * 1000);
const active = computed(() => {
  if (!props.connected) return -1;
  const now = positionMs.value;
  return props.cues.findIndex(cue => cue.startMs <= now && now < cue.endMs);
});
const motionPreference = window.matchMedia('(prefers-reduced-motion: reduce)');
const reducedMotion = ref(motionPreference.matches);
let resumeTimer: ReturnType<typeof setTimeout> | undefined;
let resizeObserver: ResizeObserver | undefined;
let scrollFrame = 0;

function scrollCurrent() {
  void nextTick(() => {
    cancelAnimationFrame(scrollFrame);
    if (!following.value || !props.connected || document.hidden || !viewport.value) return;
    scrollFrame = requestAnimationFrame(() => {
      if (!following.value || !props.connected || !viewport.value) return;
      const line = viewport.value.querySelector<HTMLElement>(`[data-line="${active.value}"]`);
      if (!line || !viewport.value.clientHeight) return;
      const top = line.offsetTop - viewport.value.clientHeight / 2 + line.clientHeight / 2;
      if (Math.abs(viewport.value.scrollTop - top) > 1) viewport.value.scrollTo({ top, behavior: reducedMotion.value ? 'instant' : 'smooth' });
    });
  });
}

function updateLayout() {
  if (!viewport.value?.clientHeight) return;
  viewport.value.style.setProperty('--lyrics-vertical-inset', `${viewport.value.clientHeight / 2}px`);
  scrollCurrent();
}

function follow() { clearTimeout(resumeTimer); following.value = true; scrollCurrent(); }
function browse() {
  cancelAnimationFrame(scrollFrame);
  if (viewport.value) viewport.value.scrollTo({ top: viewport.value.scrollTop, behavior: 'instant' });
  following.value = false;
  clearTimeout(resumeTimer);
  resumeTimer = setTimeout(follow, 7000);
}
function seek(cue: TranscriptCue) { if (props.seekable) { follow(); emit('seek', cue.startMs / 1000); } }
function isActive(cue: TranscriptCue) { return props.connected && cue.startMs <= positionMs.value && positionMs.value < cue.endMs; }
function motionChanged(event: MediaQueryListEvent) { reducedMotion.value = event.matches; scrollCurrent(); }
function visibilityChanged() { if (document.hidden) cancelAnimationFrame(scrollFrame); else scrollCurrent(); }
watch([active, () => props.connected], scrollCurrent);
watch(() => props.cues, () => { following.value = true; scrollCurrent(); });
onMounted(() => {
  resizeObserver = new ResizeObserver(updateLayout);
  if (viewport.value) resizeObserver.observe(viewport.value);
  motionPreference.addEventListener('change', motionChanged);
  document.addEventListener('visibilitychange', visibilityChanged);
  updateLayout();
});
onBeforeUnmount(() => {
  clearTimeout(resumeTimer);
  cancelAnimationFrame(scrollFrame);
  resizeObserver?.disconnect();
  motionPreference.removeEventListener('change', motionChanged);
  document.removeEventListener('visibilitychange', visibilityChanged);
});
</script>

<template>
  <div class="lyrics-reader">
    <div ref="viewport" class="lyrics-viewport" tabindex="0" aria-label="滚动歌词与字幕" @wheel.passive="browse" @touchstart.passive="browse" @keydown="['ArrowDown', 'ArrowUp', 'PageDown', 'PageUp', 'Home', 'End'].includes($event.key) && browse()">
      <div class="lyrics-lines"><button v-for="(cue, index) in cues" :key="`${index}-${cue.startMs}`" v-memo="[cue.text, cue.startMs, cue.endMs, connected, seekable, isActive(cue), connected && positionMs >= cue.endMs]" :data-line="index" :class="{ current: isActive(cue), passed: connected && positionMs >= cue.endMs }" :aria-current="isActive(cue) ? 'true' : undefined" :disabled="!seekable" :title="seekable ? '跳转到这一句' : '播放当前声音后可定位'" @click="seek(cue)">{{ cue.text }}</button></div>
    </div>
    <div class="lyrics-follow"><span>{{ !connected ? '播放此声音后，字幕将随进度滚动' : !seekable ? '正在等待音频就绪' : '点击一句，跳转到对应位置' }}</span><button v-if="!following && connected" @click="follow"><AppIcon name="AudioLines" :size="13" />跟随播放</button></div>
  </div>
</template>

<style scoped>
.lyrics-reader{display:flex;flex-direction:column;min-height:0;height:100%}.lyrics-viewport{position:relative;flex:1;min-height:0;overflow-y:auto;overflow-x:hidden;overscroll-behavior:contain;scrollbar-width:thin;scrollbar-gutter:stable both-edges;scrollbar-color:#ffffff30 transparent;mask-image:linear-gradient(transparent,#000 10%,#000 88%,transparent)}
.lyrics-lines{padding:var(--lyrics-vertical-inset,160px) 28px;display:grid;gap:24px}.lyrics-lines button{display:block;width:100%;text-align:center;color:var(--text-tertiary);font-size:clamp(23px,2.8vw,39px);font-weight:750;line-height:1.65;letter-spacing:-.035em;white-space:pre-wrap;overflow-wrap:anywhere;transition:color var(--motion-hover) var(--ease-standard),transform var(--motion-panel) var(--ease-out-expo);transform-origin:center center}.lyrics-lines button.passed{color:var(--text-secondary)}.lyrics-lines button.current{color:var(--text-primary);transform:scale(1.025)}.lyrics-lines button:not(:disabled):hover{color:var(--text-primary);text-decoration:underline;text-decoration-thickness:1px;text-underline-offset:8px}.lyrics-lines button:disabled{cursor:default;opacity:1}.lyrics-lines button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:7px}.lyrics-follow{display:flex;justify-content:space-between;gap:10px;align-items:center;padding:14px 26px;color:var(--text-secondary);font-size:10px;min-height:48px}.lyrics-follow button{display:flex;gap:5px;align-items:center;color:var(--text-primary);white-space:nowrap}
@media(max-width:720px){.lyrics-lines{padding-inline:24px;gap:22px}.lyrics-lines button{font-size:27px}.lyrics-follow{padding:12px 20px}}
@media(prefers-reduced-motion:reduce){.lyrics-lines button{transition:none;transform:none}}
</style>
