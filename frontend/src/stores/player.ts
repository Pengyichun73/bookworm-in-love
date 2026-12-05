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
  let queuePaging: { firstPage: number; lastPage: number; pageSize: number; pages: number } | null = null;
  let queueVersion = 0;
  let queuePageLoading = false;
  let playVersion = 0;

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
  audio.addEventListener('ended', () => { playing.value = false; remember(); if (chapterIndex.value + 1 < chapters.value.length || (queuePaging && queuePaging.lastPage < queuePaging.pages)) void skip(1); });
  audio.addEventListener('error', () => { loading.value = false; playing.value = false; library.notify('音频暂时无法加载，请稍后再试。'); });

  async function playAlbum(nextAlbum: ListeningAlbum, nextChapters: ListeningChapter[], index = 0, paging?: { page: number; pageSize: number; pages: number }) {
    if (nextAlbum.demo && !demoAudioUrl) { library.notify('旧示例音源已停用，请从发现页选择真实音乐。'); return; }
    const nextChapter = nextChapters[index];
    if (!nextChapter) { library.notify('这张专辑暂时没有可播放的章节。'); return; }
    if (album.value?.id === nextAlbum.id && chapter.value?.id === nextChapter.id) { await toggle(); return; }
    const selection = ++playVersion;
    const replacingQueue = nextChapters !== chapters.value;
    if (replacingQueue) queueVersion++;
    audio.pause();
    loading.value = true;
    try {
      let mediaUrl = nextChapter.mediaUrl;
      if (nextAlbum.demo) mediaUrl = demoAudioUrl;
      else mediaUrl = (await albumsService.getPlayback(Number(nextChapter.id))).data.mediaUrl;
      if (selection !== playVersion) return;
      if (!mediaUrl) throw new Error('此声音暂时没有可用的音频文件。');
      const previous = library.history.find(item => item.album.id === nextAlbum.id && item.chapter.id === nextChapter.id);
      album.value = nextAlbum;
      if (replacingQueue) queuePaging = paging ? { firstPage: paging.page, lastPage: paging.page, pageSize: paging.pageSize, pages: paging.pages } : null;
      chapters.value = nextChapters;
      chapterIndex.value = index;
      position.value = 0;
      duration.value = 0;
      savedAt = -1;
      resumeAt = nextChapter.resumePosition ?? previous?.position ?? 0;
      audio.src = mediaUrl;
      audio.playbackRate = speed.value;
      await audio.play();
      if (nextAlbum.demo) library.notify('正在播放公共器乐示例，用于体验播放器，并非书籍正文。');
    } catch (error) {
      if (selection === playVersion) library.notify(error instanceof Error ? error.message : '播放未能开始，请稍后再试。');
    } finally { if (selection === playVersion) loading.value = false; }
  }

  async function toggle() {
    if (album.value?.demo && !demoAudioUrl) { audio.pause(); library.notify('旧示例音源已停用，请从发现页选择真实音乐。'); return; }
    if (!chapter.value) { library.notify('先选择一本书或一个章节，再开始收听。'); return; }
    if (!audio.paused) audio.pause();
    else {
      try {
        if (album.value && !album.value.demo) {
          const playback = (await albumsService.getPlayback(Number(chapter.value.id))).data;
          if (audio.src !== new URL(playback.mediaUrl, location.origin).href) {
            resumeAt = audio.currentTime;
            audio.src = playback.mediaUrl;
          }
        }
        await audio.play();
      } catch (failure) { library.notify(failure instanceof Error ? failure.message : '播放未能开始，请稍后再试。'); }
    }
  }

  async function skip(direction: number) {
    if (!album.value || queuePageLoading) return;
    const queue = queuePaging;
    const needsPage = direction > 0 ? chapterIndex.value + direction >= chapters.value.length : chapterIndex.value + direction < 0;
    const targetPage = queue ? direction > 0 ? queue.lastPage + 1 : queue.firstPage - 1 : 0;
    if (needsPage && queue && targetPage >= 1 && targetPage <= queue.pages) {
      const version = queueVersion;
      const currentAlbumId = album.value.id;
      queuePageLoading = true;
      try {
        const response = await albumsService.getAlbumTrackList({ albumId: currentAlbumId, page: targetPage, limit: queue.pageSize });
        if (version !== queueVersion || album.value?.id !== currentAlbumId) return;
        const next = response.data.records.filter(track => !track.isShowPaidMark)
          .map(track => ({ id: track.trackId, title: track.trackTitle, duration: track.mediaDuration, locked: false }));
        if (!next.length) { library.notify('这一页暂无可收听章节，请查看目录或解锁内容。'); return; }
        if (direction > 0) { chapters.value.push(...next); queue.lastPage = targetPage; }
        else { chapters.value.unshift(...next); chapterIndex.value += next.length; queue.firstPage = targetPage; }
      } catch (failure) { library.notify(failure instanceof Error ? failure.message : '下一页章节读取失败，请稍后重试。'); return; }
      finally { queuePageLoading = false; }
    }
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
    setSpeed(speeds[(speeds.indexOf(speed.value) + 1) % speeds.length]!);
  }

  function setSpeed(value: number) {
    if (![0.75, 1, 1.25, 1.5, 2].includes(value)) return;
    speed.value = value;
    audio.playbackRate = value;
  }

  function setTimer(value: number) {
    if (![0, 15, 30, 60].includes(value)) return;
    timerMinutes.value = value;
    clearTimeout(sleepTimer);
    if (timerMinutes.value) sleepTimer = setTimeout(() => { audio.pause(); timerMinutes.value = 0; }, timerMinutes.value * 60000);
    library.notify(timerMinutes.value ? `将在 ${timerMinutes.value} 分钟后暂停播放` : '已关闭定时暂停');
  }

  function cycleTimer() {
    const choices = [0, 15, 30, 60];
    setTimer(choices[(choices.indexOf(timerMinutes.value) + 1) % choices.length]!);
  }

  return { album, chapter, chapters, chapterIndex, playing, loading, position, duration, volume, speed, queueOpen, timerMinutes, playAlbum, toggle, skip, seek, setVolume, setSpeed, setTimer, cycleSpeed, cycleTimer };
});
