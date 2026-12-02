<script setup lang="ts">
import { usePlayerStore } from '../stores/player';
import { useLibraryStore } from '../stores/library';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';

const player = usePlayerStore();
const library = useLibraryStore();
</script>

<template>
  <footer class="player-bar" aria-label="音频播放器">
    <div class="playing-info">
      <RouterLink v-if="player.album" class="playing-cover" :to="`/album/${player.album.id}`"><img :src="player.album.cover" :alt="player.album.title" /></RouterLink>
      <span v-else class="playing-cover empty-cover"><AppIcon name="BookOpen" :size="25" /></span>
      <div><strong>{{ player.chapter?.title || '让好故事，在耳边发生。' }}</strong><span>{{ player.album ? `${player.album.title} · ${player.album.demo ? '演示音频' : player.album.creator}` : '选一本喜欢的书，开始你的声音旅程' }}</span></div>
      <button v-if="player.album" class="icon-button player-favorite" aria-label="收藏当前专辑" @click="library.toggleSaved(player.album)"><AppIcon name="Heart" :size="19" /></button>
    </div>
    <div class="player-center">
      <div class="player-actions">
        <button class="icon-button minor-control" aria-label="后退15秒" @click="player.seek(player.position - 15)"><AppIcon name="RotateCcw" :size="17" /></button>
        <button class="icon-button" aria-label="上一章" @click="player.skip(-1)"><AppIcon name="SkipBack" :size="19" /></button>
        <button class="main-play" :aria-label="player.playing ? '暂停' : '播放'" @click="player.toggle()"><AppIcon :name="player.loading ? 'LoaderCircle' : player.playing ? 'Pause' : 'Play'" :size="22" :class="{ spin: player.loading }" /></button>
        <button class="icon-button" aria-label="下一章" @click="player.skip(1)"><AppIcon name="SkipForward" :size="19" /></button>
        <button class="icon-button minor-control" aria-label="前进30秒" @click="player.seek(player.position + 30)"><AppIcon name="RotateCw" :size="17" /></button>
      </div>
      <div class="timeline"><span>{{ formatTime(player.position) }}</span><input aria-label="播放进度" type="range" min="0" :max="player.duration || 1" :value="player.position" :disabled="!player.duration" :style="{ '--progress': `${player.duration ? player.position / player.duration * 100 : 0}%` }" @input="player.seek(Number(($event.target as HTMLInputElement).value))" /><span>{{ formatTime(player.duration) }}</span></div>
    </div>
    <div class="player-options">
      <button class="speed-control" aria-label="切换播放倍速" @click="player.cycleSpeed()">{{ player.speed.toFixed(2).replace(/0$/, '').replace(/\.$/, '') }}×</button>
      <button class="icon-button timer-control" :class="{ active: player.timerMinutes }" aria-label="设置定时暂停" @click="player.cycleTimer()"><AppIcon name="Clock" :size="18" /><span>{{ player.timerMinutes ? `${player.timerMinutes}分` : '定时' }}</span></button>
      <button class="icon-button" :class="{ active: player.queueOpen }" aria-label="打开播放列表" :aria-expanded="player.queueOpen" @click="player.queueOpen = !player.queueOpen"><AppIcon name="ListMusic" :size="20" /></button>
      <div class="volume-control"><button class="icon-button" aria-label="静音或恢复音量" @click="player.setVolume(player.volume ? 0 : 0.7)"><AppIcon :name="player.volume ? 'Volume2' : 'VolumeX'" :size="18" /></button><input aria-label="音量" type="range" min="0" max="1" step="0.01" :value="player.volume" @input="player.setVolume(Number(($event.target as HTMLInputElement).value))" /></div>
    </div>
    <div class="mobile-play-control"><button class="main-play" :aria-label="player.playing ? '暂停' : '播放'" @click="player.toggle()"><AppIcon :name="player.playing ? 'Pause' : 'Play'" :size="19" /></button></div>
  </footer>
  <aside v-if="player.queueOpen" class="queue-panel" aria-label="当前播放列表">
    <header><div><span class="eyebrow">LISTENING QUEUE</span><h2>播放列表</h2></div><button class="icon-button" aria-label="关闭播放列表" @click="player.queueOpen = false"><AppIcon name="X" /></button></header>
    <p v-if="player.album?.demo" class="soft-note">演示音频为公共器乐示例，并非书籍正文。</p>
    <p v-if="!player.chapters.length" class="empty-copy">这里还没有声音。去发现一本喜欢的书吧。</p>
    <button v-for="(chapter, index) in player.chapters" :key="chapter.id" class="queue-row" :class="{ selected: index === player.chapterIndex }" @click="player.album && player.playAlbum(player.album, player.chapters, index)"><span>{{ String(index + 1).padStart(2, '0') }}</span><strong>{{ chapter.title }}</strong><AppIcon :name="index === player.chapterIndex && player.playing ? 'AudioLines' : 'Play'" :size="17" /></button>
  </aside>
</template>
