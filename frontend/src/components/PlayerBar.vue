<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import { useLibraryStore } from '../stores/library';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';
import TranscriptPanel from './TranscriptPanel.vue';
import PlayerMenu from './PlayerMenu.vue';
import PlayerSlider from './PlayerSlider.vue';
import { useImageReveal } from '../composables/useImageReveal';

const player = usePlayerStore();
const library = useLibraryStore();
const { image, ready, failed, reveal, fail } = useImageReveal(() => player.album?.cover);
const positionPreview = ref<number | null>(null);
const displayPosition = computed(() => positionPreview.value ?? player.position);
const identityKey = computed(() => `${player.album?.id ?? ''}:${player.chapter?.id ?? ''}`);
const formatVolume = (value: number) => `${Math.round(value * 100)}%`;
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
      <Transition name="playing-swap"><div :key="identityKey" class="playing-identity">
        <RouterLink v-if="player.album && player.chapter" class="playing-cover" :to="`/track/${player.chapter.id}`" aria-label="查看当前声音详情"><img v-if="player.album.cover && !failed" ref="image" :key="player.album.cover" :src="player.album.cover" :alt="player.album.title" :class="{ 'is-ready': ready }" decoding="async" width="56" height="56" @load="reveal" @error="fail" /><AppIcon v-else name="BookOpen" :size="25" /></RouterLink>
        <span v-else class="playing-cover empty-cover"><AppIcon name="BookOpen" :size="25" /></span>
        <div class="playing-copy"><RouterLink v-if="player.chapter" class="playing-title-link" :to="`/track/${player.chapter.id}`"><strong>{{ player.chapter.title }}</strong></RouterLink><strong v-else>让好故事，在耳边发生。</strong><span><RouterLink v-if="player.album" :to="`/album/${player.album.id}`">{{ player.album.title }}</RouterLink>{{ player.album ? ` · ${player.album.demo ? '演示音频' : player.album.creator || '查看专辑'}` : '选一本喜欢的书，开始你的声音旅程' }}</span></div>
      </div></Transition>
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
      <div class="timeline"><span>{{ formatTime(displayPosition) }}</span><PlayerSlider label="播放进度" :value="player.position" :max="player.duration" :disabled="!player.duration" :reset-key="identityKey" :format-value="formatTime" @preview="positionPreview = $event" @commit="player.seek" /><span>{{ formatTime(player.duration) }}</span></div>
    </div>
    <div class="player-options">
      <PlayerMenu label="播放倍速" :current="player.speed" :choices="[0.75, 1, 1.25, 1.5, 2].map(value => ({ value, label: `${value}×` }))" @select="player.setSpeed">{{ player.speed }}×</PlayerMenu>
      <PlayerMenu label="睡眠定时" icon="Clock" :current="player.timerMinutes" :choices="[0, 15, 30, 60].map(value => ({ value, label: value ? `${value}分钟后暂停` : '关闭定时' }))" @select="player.setTimer">{{ player.timerMinutes ? `${player.timerMinutes}分` : '定时' }}</PlayerMenu>
      <button class="icon-button" :class="{ active: player.queueOpen }" aria-label="打开播放列表" :aria-expanded="player.queueOpen" @click="player.queueOpen = !player.queueOpen"><AppIcon name="ListMusic" :size="20" /></button>
      <div class="volume-control"><button class="icon-button" aria-label="静音或恢复音量" @click="player.setVolume(player.volume ? 0 : 0.7)"><AppIcon :name="player.volume ? 'Volume2' : 'VolumeX'" :size="18" /></button><PlayerSlider label="音量" :value="player.volume" :max="1" :step="0.01" :format-value="formatVolume" commit-on-input @commit="player.setVolume" /></div>
    </div>
    <div class="mobile-play-control"><button class="icon-button" aria-label="打开移动端播放队列" :aria-expanded="player.queueOpen" @click="player.queueOpen = !player.queueOpen"><AppIcon name="ListMusic" :size="20" /></button><button class="main-play" :aria-label="player.playing ? '暂停' : '播放'" @click="player.toggle()"><AppIcon :name="player.loading ? 'LoaderCircle' : player.playing ? 'Pause' : 'Play'" :size="19" :class="{ spin: player.loading }" /></button></div>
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
.playing-info{position:relative}.playing-identity{display:flex;align-items:center;gap:12px;min-width:0;flex:1}.playing-copy{min-width:0;flex:1}.playing-copy strong,.playing-copy>span{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.playing-copy>span{font-size:10px;color:var(--muted);margin-top:5px}.playing-cover{display:grid;place-items:center;aspect-ratio:1;background:var(--surface-elevated);color:var(--muted)}.playing-cover img{width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity var(--motion-hover) var(--ease-standard)}.playing-cover img.is-ready{opacity:1}
.playing-swap-enter-active{transition:opacity var(--motion-hover) var(--ease-standard),transform var(--motion-hover) var(--ease-standard)}.playing-swap-enter-from{opacity:0;transform:translate3d(0,4px,0)}.playing-swap-leave-active{position:absolute;pointer-events:none;opacity:0;transition:none}
.timeline{gap:10px}.timeline>span{min-width:40px;flex-shrink:0;text-align:center;font-variant-numeric:tabular-nums}.timeline :deep(.player-slider){flex:1}.volume-control{width:110px;flex-shrink:0}.volume-control :deep(.player-slider){flex:1}
.queue-tools{display:flex;align-items:center;gap:20px;border-bottom:1px solid var(--line);padding:8px 0 12px;margin-bottom:12px}
.playing-title-link:hover{text-decoration:underline}.track-expand-link{flex-shrink:0}.queue-row>button{display:grid;place-items:center;width:28px;height:30px}.queue-row>a{min-width:0;overflow:hidden;text-overflow:ellipsis}.queue-row>a:hover{text-decoration:underline}.queue-row>span:last-child{font-variant-numeric:tabular-nums;font-size:10px;color:var(--muted)}
@media(min-width:721px) and (max-width:1100px){.player-favorite,.track-expand-link{display:none}.volume-control{width:84px}}
@media(max-width:720px){.track-expand-link,.player-favorite{display:none}.playing-identity{gap:10px}.playing-copy strong{font-size:12px}.playing-copy>span{font-size:10px}.playing-info{gap:5px}}
</style>
