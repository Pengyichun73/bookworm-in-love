<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import { formatTime } from '../utils/storage';
const player = usePlayerStore();
const now = ref(Date.now());
let tick: ReturnType<typeof setInterval> | undefined;
const remaining = computed(() => Math.max(0, Math.ceil((player.timerEndsAt - now.value) / 1000)));
function refresh() {
  clearInterval(tick);
  now.value = Date.now();
  if (player.timerEndsAt && !document.hidden) tick = setInterval(() => { now.value = Date.now(); }, 1000);
}
watch(() => player.timerEndsAt, refresh, { immediate: true });
onMounted(() => { document.addEventListener('visibilitychange', refresh); window.addEventListener('pageshow', refresh); });
onBeforeUnmount(() => { clearInterval(tick); document.removeEventListener('visibilitychange', refresh); window.removeEventListener('pageshow', refresh); });
</script>

<template><button v-if="player.timerEndsAt || player.timerAtChapterEnd" class="sleep-countdown" :aria-label="player.timerAtChapterEnd ? '本章结束暂停，点击取消' : `定时暂停剩余${formatTime(remaining)}，点击取消`" title="取消睡眠暂停" @click="player.setTimer(0)">{{ player.timerAtChapterEnd ? '本章结束暂停' : `定时 ${formatTime(remaining)}` }} ×</button></template>

<style scoped>
.sleep-countdown{padding:6px 10px;border-radius:16px;background:var(--surface-elevated);color:var(--primary);font-size:11px;white-space:nowrap;font-variant-numeric:tabular-nums}.sleep-countdown:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
