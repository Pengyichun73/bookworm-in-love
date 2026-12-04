<script setup lang="ts">
import { nextTick, ref, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import { useLibraryStore } from '../stores/library';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';
import TranscriptPanel from './TranscriptPanel.vue';
import PlayerMenu from './PlayerMenu.vue';

const player = usePlayerStore();
const library = useLibraryStore();
const queueClose = ref<HTMLButtonElement>();
let queueReturn: HTMLElement | null = null;
watch(() => player.queueOpen, async open => {
  if (open) {
    queueReturn = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    await nextTick();
    queueClose.value?.focus();
  } else if (queueReturn?.isConnected) queueReturn.focus();
});
</script>

<template>
  <footer class="player-bar" aria-label="音频播放器">
    <div class="playing-info">
      <RouterLink v-if="player.album && player.chapter" class="playing-cover" :to="`/track/${player.chapter.id}`" aria-label="查看当前声音详情"><img :src="player.album.cover" :alt="player.album.title" /></RouterLink>
      <span v-else class="playing-cover empty-cover"><AppIcon name="BookOpen" :size="25" /></span>
      <div><RouterLink v-if="player.chapter" class="playing-title-link" :to="`/track/${player.chapter.id}`"><strong>{{ player.chapter.title }}</strong></RouterLink><strong v-else>让好故事，在耳边发生。</strong><span><RouterLink v-if="player.album" :to="`/album/${player.album.id}`">{{ player.album.title }}</RouterLink>{{ player.album ? ` · ${player.album.demo ? '演示音频' : player.album.creator || '查看专辑'}` : '选一本喜欢的书，开始你的声音旅程' }}</span></div>
      <button v-if="player.album" class="icon-button player-favorite" aria-label="收藏当前专辑" @click="library.toggleSaved(player.album)"><AppIcon name="Heart" :size="19" /></button>
      <TranscriptPanel />
      <RouterLink v-if="player.chapter" class="icon-button track-expand-link" :to="`/track/${player.chapter.id}`" aria-label="打开声音播放页" title="打开声音播放页"><AppIcon name="ArrowUpRight" :size="18" /></RouterLink>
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
      <PlayerMenu label="播放倍速" :current="player.speed" :choices="[0.75, 1, 1.25, 1.5, 2].map(value => ({ value, label: `${value}×` }))" @select="player.setSpeed">{{ player.speed }}×</PlayerMenu>
      <PlayerMenu label="睡眠定时" icon="Clock" :current="player.timerMinutes" :choices="[0, 15, 30, 60].map(value => ({ value, label: value ? `${value}分钟后暂停` : '关闭定时' }))" @select="player.setTimer">{{ player.timerMinutes ? `${player.timerMinutes}分` : '定时' }}</PlayerMenu>
      <button class="icon-button" :class="{ active: player.queueOpen }" aria-label="打开播放列表" :aria-expanded="player.queueOpen" @click="player.queueOpen = !player.queueOpen"><AppIcon name="ListMusic" :size="20" /></button>
      <div class="volume-control"><button class="icon-button" aria-label="静音或恢复音量" @click="player.setVolume(player.volume ? 0 : 0.7)"><AppIcon :name="player.volume ? 'Volume2' : 'VolumeX'" :size="18" /></button><input aria-label="音量" type="range" min="0" max="1" step="0.01" :value="player.volume" @input="player.setVolume(Number(($event.target as HTMLInputElement).value))" /></div>
    </div>
    <div class="mobile-play-control"><button class="icon-button" aria-label="打开移动端播放队列" :aria-expanded="player.queueOpen" @click="player.queueOpen = !player.queueOpen"><AppIcon name="ListMusic" :size="20" /></button><button class="main-play" :aria-label="player.playing ? '暂停' : '播放'" @click="player.toggle()"><AppIcon :name="player.playing ? 'Pause' : 'Play'" :size="19" /></button></div>
  </footer>
  <Transition name="panel"><aside v-if="player.queueOpen" class="queue-panel" aria-label="当前播放列表" @keydown.esc="player.queueOpen = false">
    <header><div><span class="eyebrow">LISTENING QUEUE</span><h2>播放列表</h2></div><button ref="queueClose" class="icon-button" aria-label="关闭播放列表" @click="player.queueOpen = false"><AppIcon name="X" /></button></header>
    <div class="queue-tools"><PlayerMenu label="播放倍速" :current="player.speed" :choices="[0.75, 1, 1.25, 1.5, 2].map(value => ({ value, label: `${value}×` }))" @select="player.setSpeed">{{ player.speed }}×</PlayerMenu><PlayerMenu label="睡眠定时" icon="Clock" :current="player.timerMinutes" :choices="[0, 15, 30, 60].map(value => ({ value, label: value ? `${value}分钟后暂停` : '关闭定时' }))" @select="player.setTimer">{{ player.timerMinutes ? `${player.timerMinutes}分` : '关闭定时' }}</PlayerMenu></div>
    <div class="queue-body"><p v-if="player.album?.demo" class="soft-note">演示音频为公共器乐示例，并非书籍正文。</p>
    <p v-if="!player.chapters.length" class="empty-copy">这里还没有声音。去发现一本喜欢的书吧。</p>
    <div v-for="(chapter, index) in player.chapters" :key="chapter.id" class="queue-row" :class="{ selected: index === player.chapterIndex }"><button :aria-label="`播放${chapter.title}`" @click="player.album && player.playAlbum(player.album, player.chapters, index)"><AppIcon :name="index === player.chapterIndex && player.playing ? 'AudioLines' : 'Play'" :size="17" /></button><RouterLink :to="`/track/${chapter.id}`" @click="player.queueOpen = false"><strong>{{ chapter.title }}</strong></RouterLink><span>{{ formatTime(chapter.duration) }}</span></div>
    </div>
  </aside></Transition>
</template>

<style scoped>
.queue-tools{display:flex;align-items:center;gap:20px;border-bottom:1px solid var(--line);padding:8px 0 12px;margin-bottom:12px}
.playing-title-link:hover{text-decoration:underline}.track-expand-link{flex-shrink:0}.queue-row>button{display:grid;place-items:center;width:28px;height:30px}.queue-row>a{min-width:0;overflow:hidden;text-overflow:ellipsis}.queue-row>a:hover{text-decoration:underline}.queue-row>span:last-child{font-variant-numeric:tabular-nums;font-size:10px;color:var(--muted)}
@media(max-width:720px){.track-expand-link{display:none}}
</style>
