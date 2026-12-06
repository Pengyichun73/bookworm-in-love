<script setup lang="ts">
import { usePlayerStore } from '../stores/player';
import { playbackSpeeds } from '../utils/playback';
import PlayerMenu from './PlayerMenu.vue';
const player = usePlayerStore();
</script>

<template>
  <div class="playback-speed-control">
    <PlayerMenu :label="player.hasAlbumSpeed ? '当前专辑倍速' : '浏览器默认倍速'" :current="player.speed" :choices="playbackSpeeds.map(value => ({ value, label: `${value}×` }))" @select="player.setSpeed">
      {{ player.speed }}×<span v-if="player.hasAlbumSpeed" class="album-speed-mark" aria-hidden="true">专辑</span>
      <template #footer>
        <button role="menuitemcheckbox" :aria-checked="player.hasAlbumSpeed" :disabled="!player.album" @click="player.rememberAlbumSpeed(!player.hasAlbumSpeed)">{{ player.hasAlbumSpeed ? '取消专辑覆盖，恢复默认' : '记住当前专辑倍速' }}</button>
        <p>默认 {{ player.defaultSpeed }}× · 仅此浏览器保存</p>
      </template>
    </PlayerMenu>
  </div>
</template>

<style scoped>
.playback-speed-control :deep(.player-menu-panel){max-height:calc(100dvh - 140px);overflow-y:auto;overscroll-behavior:contain}
.playback-speed-control{display:inline-flex;min-width:0}.album-speed-mark{font-size:9px;color:var(--primary)}.playback-speed-control p{padding:8px 12px;color:var(--muted);font-size:10px;line-height:1.6}.playback-speed-control :deep([role=menuitemcheckbox]){border-top:1px solid var(--line);font-size:11px}.playback-speed-control :deep([role=menuitemcheckbox]:disabled){opacity:.4;cursor:not-allowed}
</style>
