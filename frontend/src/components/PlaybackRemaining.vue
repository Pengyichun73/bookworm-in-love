<script setup lang="ts">
import { computed } from 'vue';
import { usePlayerStore } from '../stores/player';
import { remainingListeningSeconds } from '../utils/playback';
import { formatTime } from '../utils/storage';
const props = defineProps<{ compact?: boolean; position?: number }>();
const player = usePlayerStore();
const remaining = computed(() => remainingListeningSeconds(player.duration, props.position ?? player.position, player.speed));
const label = computed(() => remaining.value === null ? '音频时长未就绪，剩余收听时间待确认' : `当前声音预计还需 ${formatTime(remaining.value)}，按 ${player.speed} 倍速计算`);
</script>

<template><span class="playback-remaining" :title="label" :aria-label="label">{{ remaining === null ? compact ? '—' : '剩余时间待确认' : compact ? `−${formatTime(remaining)}` : `本曲预计还需 ${formatTime(remaining)} · ${player.speed}×` }}</span></template>

<style scoped>
.playback-remaining{color:var(--muted);font-size:10px;font-variant-numeric:tabular-nums;line-height:1.4}
</style>
