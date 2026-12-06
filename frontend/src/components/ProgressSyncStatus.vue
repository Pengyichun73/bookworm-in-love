<script setup lang="ts">
import { computed } from 'vue';
import { usePlayerStore } from '../stores/player';
const player = usePlayerStore();
const label = computed(() => {
  if (player.localProgressStatus === 'memory-only') return '本机存储不可用，本机进度暂留在内存中';
  if (player.cloudProgressStatus === 'error') return '云端同步失败，可重试';
  if (player.cloudProgressStatus === 'syncing') return '正在同步收听进度…';
  if (player.cloudProgressStatus === 'pending') return '收听进度等待同步';
  if (player.cloudProgressStatus === 'synced') return '最近一笔进度已同步到云端';
  return player.localProgressStatus === 'saved' ? '进度仅保存在当前浏览器' : '播放后自动保存收听进度';
});
</script>

<template><div class="progress-sync-status"><span role="status" aria-live="polite">{{ label }}</span><button v-if="player.cloudProgressStatus === 'error' || player.localProgressStatus === 'memory-only'" :disabled="player.progressSyncBusy" @click="player.retryProgressSync()">重试保存</button><small v-if="player.pendingProgressCount > 0">{{ player.pendingProgressCount }} 段声音待同步</small><small v-if="player.recoveryMessage">{{ player.recoveryMessage }}</small></div></template>

<style scoped>
.progress-sync-status{display:flex;align-items:center;gap:10px;flex-wrap:wrap;padding:10px 0;color:var(--muted);font-size:11px;line-height:1.7}.progress-sync-status button{color:var(--primary);padding:5px 8px;border-radius:14px}.progress-sync-status button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.progress-sync-status button:disabled{opacity:.4}.progress-sync-status small{font-size:10px;font-variant-numeric:tabular-nums}
</style>
