<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import type { TranscriptCue } from '../api/transcripts';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ cues: TranscriptCue[]; position: number; connected: boolean; seekable: boolean }>();
const emit = defineEmits<{ seek: [seconds: number] }>();
const viewport = ref<HTMLElement>();
const following = ref(true);
const active = computed(() => {
  if (!props.connected) return -1;
  const now = props.position * 1000;
  return props.cues.findIndex(cue => cue.startMs <= now && now < cue.endMs);
});
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
let resumeTimer: ReturnType<typeof setTimeout> | undefined;
let resizeObserver: ResizeObserver | undefined;

function scrollCurrent() {
  void nextTick(() => {
    if (!following.value || !props.connected || !viewport.value) return;
    const line = viewport.value.querySelector<HTMLElement>(`[data-line="${active.value}"]`);
    if (line) viewport.value.scrollTo({ top: line.offsetTop - viewport.value.clientHeight / 2 + line.clientHeight / 2, behavior: reducedMotion ? 'instant' : 'smooth' });
  });
}

function follow() { clearTimeout(resumeTimer); following.value = true; scrollCurrent(); }
function browse() {
  following.value = false;
  clearTimeout(resumeTimer);
  resumeTimer = setTimeout(follow, 7000);
}
function seek(cue: TranscriptCue) { if (props.seekable) { follow(); emit('seek', cue.startMs / 1000); } }
function isActive(cue: TranscriptCue) { const now = props.position * 1000; return props.connected && cue.startMs <= now && now < cue.endMs; }
watch(active, scrollCurrent);
watch(() => props.cues, () => { following.value = true; scrollCurrent(); });
onMounted(() => {
  resizeObserver = new ResizeObserver(scrollCurrent);
  if (viewport.value) resizeObserver.observe(viewport.value);
});
onBeforeUnmount(() => { clearTimeout(resumeTimer); resizeObserver?.disconnect(); });
</script>

<template>
  <div class="lyrics-reader">
    <div ref="viewport" class="lyrics-viewport" tabindex="0" aria-label="滚动歌词与字幕" @wheel.passive="browse" @touchstart.passive="browse" @keydown="['ArrowDown', 'ArrowUp', 'PageDown', 'PageUp', 'Home', 'End'].includes($event.key) && browse()">
      <div class="lyrics-lines"><button v-for="(cue, index) in cues" :key="`${index}-${cue.startMs}`" :data-line="index" :class="{ current: isActive(cue), passed: connected && position * 1000 >= cue.endMs }" :aria-current="isActive(cue) ? 'true' : undefined" :disabled="!seekable" :title="seekable ? '跳转到这一句' : '播放当前声音后可定位'" @click="seek(cue)">{{ cue.text }}</button></div>
    </div>
    <div class="lyrics-follow"><span>{{ !connected ? '播放此声音后，字幕将随进度滚动' : !seekable ? '正在等待音频就绪' : '点击一句，跳转到对应位置' }}</span><button v-if="!following && connected" @click="follow"><AppIcon name="AudioLines" :size="13" />跟随播放</button></div>
  </div>
</template>

<style scoped>
.lyrics-reader{display:flex;flex-direction:column;min-height:0;height:100%}.lyrics-viewport{position:relative;flex:1;min-height:0;overflow-y:auto;overscroll-behavior:contain;scrollbar-width:thin;scrollbar-color:#ffffff30 transparent;mask-image:linear-gradient(transparent,#000 10%,#000 88%,transparent)}
.lyrics-lines{padding:clamp(60px,18vh,160px) 28px;display:grid;gap:24px}.lyrics-lines button{display:block;width:100%;text-align:left;color:#ffffff62;font-size:clamp(23px,2.8vw,39px);font-weight:750;line-height:1.55;letter-spacing:-.035em;white-space:pre-wrap;overflow-wrap:anywhere;transition:color .24s,transform .24s;transform-origin:left center}.lyrics-lines button.passed{color:#ffffff9c}.lyrics-lines button.current{color:#fff;transform:scale(1.025)}.lyrics-lines button:not(:disabled):hover{color:#fff;text-decoration:underline;text-decoration-thickness:1px;text-underline-offset:8px}.lyrics-lines button:disabled{cursor:default;opacity:1}.lyrics-lines button:focus-visible{outline:2px solid var(--primary);outline-offset:7px}.lyrics-follow{display:flex;justify-content:space-between;gap:10px;align-items:center;padding:14px 26px;color:#ffffffad;font-size:10px;min-height:48px}.lyrics-follow button{display:flex;gap:5px;align-items:center;color:#fff;white-space:nowrap}
@media(max-width:720px){.lyrics-lines{padding:100px 24px;gap:22px}.lyrics-lines button{font-size:27px}.lyrics-follow{padding:12px 20px}}
@media(prefers-reduced-motion:reduce){.lyrics-lines button{transition:none;transform:none}}
</style>
