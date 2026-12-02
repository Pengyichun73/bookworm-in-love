import { defineStore } from 'pinia';
import { ref, computed } from 'vue';
import { albumsService } from '../api';
import { demoAudioUrl, isDemoMode } from '../config';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { readLocal, saveLocal } from '../utils/storage';
import { useLibraryStore } from './library';

export const usePlayerStore = defineStore('player', () => {
  const library = useLibraryStore();
  const album = ref<ListeningAlbum | null>(null);
  const chapters = ref<ListeningChapter[]>([]);
  const chapterIndex = ref(0);
  const playing = ref(false);
  const loading = ref(false);
  const position = ref(0);
  const duration = ref(0);
  const volume = ref(readLocal<number>('bookworm.volume', 0.7));
  const speed = ref(1);
  const queueOpen = ref(false);
  const timerMinutes = ref(0);
  const chapter = computed(() => chapters.value[chapterIndex.value] || null);
  const audio = new Audio();
  audio.preload = 'none';
  audio.volume = Math.max(0, Math.min(1, Number.isFinite(volume.value) ? volume.value : 0.7));
  let resumeAt = 0;
  let savedAt = -1;
  let sleepTimer: ReturnType<typeof setTimeout> | undefined;

  function remember() {
    if (album.value && chapter.value) library.remember(album.value, { ...chapter.value, duration: duration.value || chapter.value.duration }, position.value);
  }

  audio.addEventListener('loadedmetadata', () => {
    duration.value = Number.isFinite(audio.duration) ? audio.duration : 0;
    if (resumeAt > 0 && resumeAt < audio.duration) audio.currentTime = resumeAt;
    resumeAt = 0;
  });
  audio.addEventListener('timeupdate', () => {
    position.value = audio.currentTime;
    const interval = Math.floor(audio.currentTime / 10);
    if (interval !== savedAt) {
      savedAt = interval;
      remember();
      if (!isDemoMode && album.value && !album.value.demo && chapter.value && localStorage.getItem('token')) {
        albumsService.updateListenProcess({ albumId: Number(album.value.id), trackId: Number(chapter.value.id), breakSecond: Math.floor(audio.currentTime) }).catch(() => {});
      }
    }
  });
  audio.addEventListener('play', () => { playing.value = true; loading.value = false; });
  audio.addEventListener('pause', () => { playing.value = false; remember(); });
  audio.addEventListener('ended', () => { playing.value = false; remember(); if (chapterIndex.value + 1 < chapters.value.length) void skip(1); });
  audio.addEventListener('error', () => { loading.value = false; playing.value = false; library.notify('音频暂时无法加载，请稍后再试。'); });

  async function playAlbum(nextAlbum: ListeningAlbum, nextChapters: ListeningChapter[], index = 0) {
    const nextChapter = nextChapters[index];
    if (!nextChapter) { library.notify('这张专辑暂时没有可播放的章节。'); return; }
    if (album.value?.id === nextAlbum.id && chapter.value?.id === nextChapter.id) { await toggle(); return; }
    audio.pause();
    loading.value = true;
    try {
      let mediaUrl = nextChapter.mediaUrl;
      if (nextAlbum.demo) mediaUrl = demoAudioUrl;
      else if (!mediaUrl) mediaUrl = (await albumsService.getTrackInfo(Number(nextChapter.id))).data.mediaUrl;
      if (!mediaUrl) throw new Error('此声音暂时没有可用的音频文件。');
      const previous = library.history.find(item => item.album.id === nextAlbum.id && item.chapter.id === nextChapter.id);
      album.value = nextAlbum;
      chapters.value = nextChapters;
      chapterIndex.value = index;
      position.value = 0;
      duration.value = 0;
      savedAt = -1;
      resumeAt = previous?.position || 0;
      audio.src = mediaUrl;
      audio.playbackRate = speed.value;
      await audio.play();
      if (nextAlbum.demo) library.notify('正在播放公共器乐示例，用于体验播放器，并非书籍正文。');
    } catch (error) {
      library.notify(error instanceof Error ? error.message : '播放未能开始，请稍后再试。');
    } finally { loading.value = false; }
  }

  async function toggle() {
    if (!chapter.value) { library.notify('先选择一本书或一个章节，再开始收听。'); return; }
    if (!audio.paused) audio.pause();
    else {
      try { await audio.play(); } catch { library.notify('播放未能开始，请稍后再试。'); }
    }
  }

  async function skip(direction: number) {
    if (!album.value) return;
    const nextIndex = chapterIndex.value + direction;
    if (nextIndex < 0 || nextIndex >= chapters.value.length) { library.notify(direction < 0 ? '已经是第一章了' : '已经是最后一章了'); return; }
    await playAlbum(album.value, chapters.value, nextIndex);
  }

  function seek(seconds: number) {
    if (!duration.value) return;
    audio.currentTime = Math.max(0, Math.min(duration.value, seconds));
    position.value = audio.currentTime;
    remember();
  }

  function setVolume(value: number) {
    volume.value = Math.max(0, Math.min(1, value));
    audio.volume = volume.value;
    saveLocal('bookworm.volume', volume.value);
  }

  function cycleSpeed() {
    const speeds = [0.75, 1, 1.25, 1.5, 2];
    speed.value = speeds[(speeds.indexOf(speed.value) + 1) % speeds.length];
    audio.playbackRate = speed.value;
  }

  function cycleTimer() {
    const choices = [0, 15, 30, 60];
    timerMinutes.value = choices[(choices.indexOf(timerMinutes.value) + 1) % choices.length];
    clearTimeout(sleepTimer);
    if (timerMinutes.value) sleepTimer = setTimeout(() => { audio.pause(); timerMinutes.value = 0; }, timerMinutes.value * 60000);
    library.notify(timerMinutes.value ? `将在 ${timerMinutes.value} 分钟后暂停播放` : '已关闭定时暂停');
  }

  return { album, chapter, chapters, chapterIndex, playing, loading, position, duration, volume, speed, queueOpen, timerMinutes, playAlbum, toggle, skip, seek, setVolume, cycleSpeed, cycleTimer };
});
