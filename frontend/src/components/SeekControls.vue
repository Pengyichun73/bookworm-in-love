<script setup lang="ts">
import { usePlayerStore } from '../stores/player';
import AppIcon from './AppIcon.vue';
import { seekBackwardSeconds, seekForwardSeconds } from '../utils/playback';
withDefaults(defineProps<{ enabled?: boolean }>(), { enabled: true });
const player = usePlayerStore();
</script>

<template>
  <div class="seek-controls" aria-label="快速定位">
    <button v-for="direction in [-1, 1]" :key="direction" :disabled="!enabled || !player.duration || player.loading" :aria-label="direction < 0 ? `后退${seekBackwardSeconds}秒` : `前进${seekForwardSeconds}秒`" :title="direction < 0 ? `后退${seekBackwardSeconds}秒（←）` : `前进${seekForwardSeconds}秒（→）`" @click="player.seekBy(direction)"><AppIcon :name="direction < 0 ? 'RotateCcw' : 'RotateCw'" :size="18" /><span>{{ direction < 0 ? seekBackwardSeconds : seekForwardSeconds }}</span></button>
  </div>
</template>

<style scoped>
.seek-controls{display:inline-flex;gap:8px}.seek-controls button{display:flex;align-items:center;justify-content:center;gap:4px;min-width:44px;min-height:36px;border-radius:18px;color:var(--text);background:var(--surface-elevated);font-variant-numeric:tabular-nums}.seek-controls button:disabled{opacity:.4;cursor:not-allowed}.seek-controls button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.seek-controls span{font-size:10px}
</style>
