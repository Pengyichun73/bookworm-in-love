import { defineStore } from 'pinia';
import { ref, computed, watch, onScopeDispose } from 'vue';
import { albumsService } from '../api';
import { demoAudioUrl, isDemoMode } from '../config';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { contentVisual } from '../utils/contentVisual';
import { readLocal, saveLocal } from '../utils/storage';
import { useLibraryStore } from './library';
import { useMediaSession } from '../composables/useMediaSession';
import { usePlaybackChannel } from '../composables/usePlaybackChannel';
import type { Context } from '../api/study';
import { useAuthStore } from './auth';
import type { RequestSession } from '../utils/request';
import { chooseListeningPosition, useListeningProgressStore } from './listeningProgress';
import { usePlaybackProgress } from '../composables/usePlaybackProgress';
import { useSleepTimer } from '../composables/useSleepTimer';
import { isPlaybackSpeed, playbackSpeeds, seekBackwardSeconds, seekForwardSeconds, smartRewindSeconds } from '../utils/playback';
import type { PlaybackQueueEntry } from '../utils/playbackQueue';
import type { shelfReader } from '../utils/shelfPreview';
import type { PreviewEntry } from './previewReel';
import { inspectSpectrumCapability } from '../utils/spectrumCapability';
import { useListeningActivity } from '../composables/useListeningActivity';

export const usePlayerStore = defineStore('player', () => {
  const library = useLibraryStore();
  const auth = useAuthStore();
  const listeningProgress = useListeningProgressStore();
  const recoveryMessage = ref('');
  const restoring = ref(false);
  const restoredPending = ref(false);
  const restorationRevision = ref(0);
  const playStartRevision = ref(0);
  let recoveryController: AbortController | undefined;
  const album = ref<ListeningAlbum | null>(null);
  const queueEntries = ref<PlaybackQueueEntry[]>([]);
  const chapters = computed(() => queueEntries.value.map(entry => entry.chapter));
  const chapterIndex = ref(0);
  const playing = ref(false);
  const loading = ref(false);
  const position = ref(0);
  const duration = ref(0);
  const volume = ref(readLocal<number>('bookworm.volume', 0.7));
  const storedSpeed = readLocal<unknown>('bookworm.speed', 1);
  const defaultSpeed = ref(isPlaybackSpeed(storedSpeed) ? storedSpeed : 1);
  const storedAlbumSpeeds = readLocal<unknown>('bookworm.album-speeds', null);
  const initialAlbumSpeeds: Record<string, number> = Object.create(null);
  if (storedAlbumSpeeds && typeof storedAlbumSpeeds === 'object' && !Array.isArray(storedAlbumSpeeds)) {
    for (const [id, value] of Object.entries(storedAlbumSpeeds)) if (isPlaybackSpeed(value)) initialAlbumSpeeds[id] = value;
  }
  const albumSpeeds = ref(initialAlbumSpeeds);
  const speed = ref(defaultSpeed.value);
  const hasAlbumSpeed = computed(() => !!album.value && Object.hasOwn(albumSpeeds.value, String(album.value.id)));
  const smartResumeEnabled = ref(readLocal<unknown>('bookworm.smart-resume', false) === true);
  const queueOpen = ref(false);
  const sleep = useSleepTimer(() => { pausePlayback(); library.notify('睡眠暂停已生效'); });
  const timerMinutes = sleep.minutes;
  const timerEndsAt = sleep.endsAt;
  const timerAtChapterEnd = computed(() => sleep.chapterId.value !== null);
  const chapter = computed(() => chapters.value[chapterIndex.value] || null);
  const audio = new Audio();
  audio.preload = 'none';
  const spectrumCapability = ref(inspectSpectrumCapability('', location.origin, typeof window.AudioContext === 'function'));
  function updateSpectrumCapability() {
    spectrumCapability.value = inspectSpectrumCapability(currentSource() ? sourceUrl : '', location.origin, typeof window.AudioContext === 'function');
  }
  try { audio.volume = Math.max(0, Math.min(1, Number.isFinite(volume.value) ? volume.value : 0.7)); } catch { }
  let mediaPrepared = false;
  let resumeAt = 0;
  let sourceHasPlayed = false;
  let lastStartedTrackId: string | null = null;
  let endedHandled = false;
  const queuePaging = ref<{ firstPage: number; lastPage: number; pageSize: number; pages: number } | null>(null);
  const queueVersion = ref(0);
  const queuePageLoading = ref(false);
  const queueContinuationEnabled = ref(true);
  const excludedQueueTracks = new Set<string>();
  let queueEntrySequence = 0;
  let queuePageController: AbortController | undefined;
  const shelfContinuation = ref<ReturnType<typeof shelfReader> | null>(null);
  const currentQueueEntryId = computed(() => queueEntries.value[chapterIndex.value]?.entryId || '');
  const pendingQueueCount = computed(() => Math.max(0, queueEntries.value.length - chapterIndex.value - 1));
  const canEditQueue = computed(() => Boolean(chapter.value && !loading.value && !queuePageLoading.value));
  const queueSource = computed(() => queuePaging.value ? { ...queuePaging.value, albumId: album.value?.id, continuationEnabled: queueContinuationEnabled.value } : null);
  let playVersion = 0;
  let prefetchGeneration = 0;
  let prefetchAttempt = '';
  let prefetchController: AbortController | undefined;
  type PlaybackIdentity = { token: string; userId: number | null; revision: number };
  type PlaybackRequest = { version: number; identity: PlaybackIdentity };
  let sourceIdentity: PlaybackIdentity | null = null;
  let sourceUrl = '';
  let sourceTrackId: string | null = null;
  let resumeVersion = 0;
  let seekVersion = 0;
  let repeatBoundary: (() => boolean) | undefined;
  function setRepeatBoundary(handler?: () => boolean) { repeatBoundary = handler; }

  // 练习复用已经核权并加载的媒体。回到原位置之前禁止普通断点采样。
  const practicing = ref(false);
  let studyContext: Context | undefined;
  let studyOrigin = 0;
  let studyEnd = 0;
  let studyTimer: ReturnType<typeof setTimeout> | undefined;
  let studyFinish: ((completed: boolean) => void) | undefined;

  function stopPractice(complete = false) {
    if (!practicing.value) return;
    clearTimeout(studyTimer);
    const done = studyFinish;
    studyFinish = undefined;
    listeningActivity.boundary('pause');
    audio.pause();
    playing.value = false;
    if (currentSource() && audio.readyState >= 1) {
      audio.currentTime = studyOrigin;
      position.value = studyOrigin;
    }
    studyContext = undefined;
    practicing.value = false;
    done?.(complete);
  }
  function checkPractice() {
    if (!practicing.value) return;
    if (!currentSource() || sleep.checkDeadline() || sleep.expired.value || audio.error) { stopPractice(); return; }
    const remaining = (studyEnd - audio.currentTime) / audio.playbackRate;
    if (remaining <= 0 || audio.ended) { stopPractice(true); return; }
    studyTimer = setTimeout(checkPractice, Math.max(12, Math.min(120, remaining * 1000)));
  }
  async function playPractice(track: number, startMs: number, endMs: number, context?: Context) {
    stopPractice();
    if (!currentSource() || Number(chapter.value?.id) !== track || loading.value || restoredPending.value ||
        audio.readyState < 1 || !Number.isFinite(audio.duration) || startMs < 0 || endMs <= startMs ||
        startMs / 1000 >= audio.duration || !allowPlayback(false)) {
      throw new Error('请先在普通播放器中载入当前声音，再开始练习。');
    }
    studyOrigin = audio.currentTime;
    progress.record(true);
    listeningActivity.boundary('pause');
    audio.pause();
    pausedResume = null;
    practicing.value = true;
    studyContext = context;
    studyEnd = Math.min(audio.duration, endMs / 1000);
    const result = new Promise<boolean>(resolve => { studyFinish = resolve; });
    const operation = studyFinish;
    try {
      audio.currentTime = startMs / 1000;
      await audio.play();
      if (studyFinish === operation) checkPractice();
    } catch (error) {
      if (studyFinish === operation) { stopPractice(); throw error; }
    }
    return result;
  }

  function pauseForRepeat() {
    pausePlayback();
    const version = playVersion;
    const seek = seekVersion;
    return () => version === playVersion && seek === seekVersion && currentSource() && allowPlayback(true);
  }
  let pausedResume: { identity: PlaybackIdentity; trackId: string; source: string; position: number; pausedAt: number } | null = null;
  const progress = usePlaybackProgress({
    read: () => {
      if (practicing.value || !currentSource() || !sourceHasPlayed || !album.value || !chapter.value || audio.readyState < 1 || !Number.isFinite(audio.currentTime)) return null;
      return {
        ...identity(), refreshToken: localStorage.getItem('refreshToken') || '',
        album: { ...album.value }, chapter: { ...chapter.value, duration: duration.value || chapter.value.duration },
        position: audio.currentTime,
        recordedAt: Date.now(),
        cloud: !isDemoMode && !album.value.demo && !!auth.token && auth.profile?.id != null,
      };
    },
    valid: matchesIdentity,
    local: snapshot => {
      const scoped = listeningProgress.remember(snapshot.album.id, snapshot.chapter.id, snapshot.position, snapshot.recordedAt);
      const legacy = library.remember(snapshot.album, snapshot.chapter, snapshot.position);
      return scoped && legacy;
    },
    remote: (snapshot, keepalive, signal) => albumsService.updateListenProcess({
      albumId: Number(snapshot.album.id), trackId: Number(snapshot.chapter.id), breakSecond: Math.floor(snapshot.position),
    }, keepalive, { session: { token: snapshot.token, refreshToken: snapshot.refreshToken }, signal }),
  });

  function identity(): PlaybackIdentity {
    return { token: auth.token, userId: auth.profile?.id ?? null, revision: auth.sessionRevision };
  }
  function matchesIdentity(snapshot: PlaybackIdentity) {
    return snapshot.token === auth.token && snapshot.userId === (auth.profile?.id ?? null) && snapshot.revision === auth.sessionRevision;
  }
  function currentRequest(request: PlaybackRequest) { return request.version === playVersion && matchesIdentity(request.identity); }
  function currentSource() {
    return !!sourceIdentity && matchesIdentity(sourceIdentity) && sourceTrackId === String(chapter.value?.id) && sourceUrl === audio.src;
  }
  function invalidatePending() {
    recoveryController?.abort();
    recoveryController = undefined;
    playVersion++;
    queueVersion.value++;
    queuePageController?.abort();
    queuePageController = undefined;
    queuePageLoading.value = false;
    prefetchGeneration++;
    prefetchController?.abort();
    prefetchController = undefined;
    loading.value = false;
    restoring.value = false;
  }
  function beginRequest(): PlaybackRequest {
    invalidatePending();
    return { version: playVersion, identity: identity() };
  }
  function pausePlayback() {
    if (practicing.value) { stopPractice(); return; }
    rememberPause();
    progress.record(true);
    invalidatePending();
    if (currentSource()) resumeVersion = playVersion;
    audio.pause();
    playing.value = false;
  }
  function clearPlayback() {
    stopPractice();
    recoveryMessage.value = '';
    restoredPending.value = false;
    pausedResume = null;
    seekVersion++;
    sleep.reset();
    progress.reset();
    invalidatePending();
    sourceIdentity = null;
    sourceUrl = '';
    sourceTrackId = null;
    updateSpectrumCapability();
    resumeAt = 0;
    resumeVersion++;
    audio.pause();
    audio.removeAttribute('src');
    audio.load();
    playing.value = false;
    album.value = null;
    shelfContinuation.value = null;
    queueEntries.value = [];
    chapterIndex.value = 0;
    position.value = 0;
    duration.value = 0;
    queuePaging.value = null;
    queueContinuationEnabled.value = true;
    excludedQueueTracks.clear();
    sourceHasPlayed = false;
    lastStartedTrackId = null;
    endedHandled = false;
    queueOpen.value = false;
  }
  function assignSource(url: string, request: PlaybackRequest, startAt: number) {
    sourceHasPlayed = false;
    endedHandled = false;
    sourceIdentity = request.identity;
    sourceTrackId = String(chapter.value?.id);
    sourceUrl = new URL(url, location.origin).href;
    resumeAt = Number.isFinite(startAt) ? Math.max(0, startAt) : 0;
    resumeVersion = request.version;
    audio.src = sourceUrl;
    audio.playbackRate = speed.value;
    updateSpectrumCapability();
  }

  function rememberPause() {
    if (!smartResumeEnabled.value || pausedResume || !currentSource() || !sourceHasPlayed || audio.ended || !Number.isFinite(audio.currentTime)) return;
    pausedResume = { identity: identity(), trackId: String(chapter.value?.id), source: sourceUrl, position: audio.currentTime, pausedAt: Date.now() };
  }

  function resumePositionFromPause() {
    if (!smartResumeEnabled.value || !pausedResume || !matchesIdentity(pausedResume.identity) || pausedResume.trackId !== String(chapter.value?.id) || pausedResume.source !== sourceUrl || audio.ended) return audio.currentTime;
    return Math.max(0, pausedResume.position - smartRewindSeconds(Date.now() - pausedResume.pausedAt));
  }

  function setSmartResume(value: boolean) {
    smartResumeEnabled.value = value;
    pausedResume = null;
    if (!saveLocal('bookworm.smart-resume', value)) library.notify('本次智能回退设置已生效，但浏览器无法保存偏好。');
  }

  function prefetchNext() {
    const next = chapters.value[chapterIndex.value + 1];
    if (!currentSource() || !next || next.locked || album.value?.demo || isDemoMode || audio.paused || !Number.isFinite(audio.duration) || audio.duration - audio.currentTime > 15 || audio.duration <= 0) return;
    const key = String(next.id);
    if (prefetchAttempt === `${prefetchGeneration}:${key}`) return;
    prefetchAttempt = `${prefetchGeneration}:${key}`;
    prefetchController?.abort();
    const controller = new AbortController();
    prefetchController = controller;
    void albumsService.getPlayback(Number(next.id), controller.signal).catch(() => {}).finally(() => {
      if (prefetchController === controller) prefetchController = undefined;
    });
  }
  function flushProgress() { progress.record(true, true); }
  function onVisibility() { if (document.hidden) flushProgress(); }
  window.addEventListener('pagehide', flushProgress);
  document.addEventListener('visibilitychange', onVisibility);
  watch([() => auth.token, () => auth.profile?.id, () => auth.sessionRevision], clearPlayback, { flush: 'sync' });
  onScopeDispose(() => { window.removeEventListener('pagehide', flushProgress); document.removeEventListener('visibilitychange', onVisibility); clearPlayback(); });

  function allowPlayback(automatic: boolean) {
    if (sleep.checkDeadline()) return false;
    if (automatic && sleep.expired.value) return false;
    if (!automatic) sleep.acknowledgeExpiration();
    return true;
  }

  function handlePlaybackEnd() {
    if (practicing.value) { stopPractice(true); return; }
    if (!currentSource() || !audio.ended || loading.value || endedHandled) return;
    endedHandled = true;
    playing.value = false;
    progress.record(true);
    if (sleep.checkDeadline() || sleep.expired.value) return;
    if (sleep.checkChapterEnd(String(chapter.value?.id))) return;
    if (repeatBoundary?.()) return;
    pausedResume = null;
    if (pendingQueueCount.value > 0 || (queueContinuationEnabled.value && (shelfContinuation.value || queuePaging.value && queuePaging.value.lastPage < queuePaging.value.pages))) void skip(1, true);
  }

  function prepareMedia() {
    if (mediaPrepared || !navigator.userActivation?.isActive) return;
    mediaPrepared = true;
    if (!audio.getAttribute('src')) audio.load();
  }

  function playbackMessage(failure: unknown) {
    return failure instanceof DOMException && failure.name === 'NotAllowedError'
      ? '浏览器需要再次点击播放才能开始收听。'
      : failure instanceof Error ? failure.message : '播放未能开始，请稍后再试。';
  }

  usePlaybackChannel(audio, pausePlayback, () => currentSource() && !audio.paused && !sleep.expired.value && !sleep.checkDeadline());
  const listeningActivity = useListeningActivity(audio,
    () => auth.isAuthenticated && auth.profile ? { userId: auth.profile.id, token: auth.token, revision: auth.sessionRevision } : null,
    () => ({ trackId: Number(chapter.value?.id || 0), albumId: Number(album.value?.id || 0), valid: Boolean(currentSource() && !album.value?.demo && !loading.value), study: studyContext }));
  useMediaSession(audio, () => album.value && chapter.value ? {
    title: chapter.value.title, artist: album.value.creator, album: album.value.title, cover: album.value.cover,
  } : null, {
    play: async () => { if (audio.paused && !loading.value) await toggle(); },
    pause: pausePlayback,
    skip,
    seek,
  });

  audio.addEventListener('loadedmetadata', () => {
    if (!currentSource() || audio.readyState < 1 || audio.currentSrc !== sourceUrl) return;
    duration.value = Number.isFinite(audio.duration) ? audio.duration : 0;
    if (resumeVersion === playVersion && resumeAt > 0 && resumeAt < audio.duration) audio.currentTime = resumeAt;
    resumeAt = 0;
  });
  audio.addEventListener('timeupdate', () => {
    if (practicing.value) return;
    if (!currentSource() || audio.readyState < 1 || audio.currentSrc !== sourceUrl) return;
    if (sleep.checkDeadline()) return;
    if (!audio.paused && !audio.ended && repeatBoundary?.()) return;
    position.value = audio.currentTime;
    progress.record();
    prefetchNext();
  });
  audio.addEventListener('play', () => {
    if (!currentSource()) { audio.pause(); return; }
    if (sleep.checkDeadline()) return;
    if (sleep.expired.value) { pausePlayback(); return; }
    if (!audio.paused) playing.value = true;
  });
  audio.addEventListener('playing', () => {
    if (practicing.value) return;
    if (!currentSource() || audio.paused || sleep.checkDeadline()) return;
    if (sleep.expired.value) { pausePlayback(); return; }
    if (!audio.ended) endedHandled = false;
    if (!sourceHasPlayed && lastStartedTrackId !== sourceTrackId) {
      lastStartedTrackId = sourceTrackId;
      playStartRevision.value++;
    }
    sourceHasPlayed = true;
    progress.record();
  });
  audio.addEventListener('pause', () => {
    if (practicing.value) return;
    if (!currentSource() || !audio.paused) return;
    playing.value = false;
    if (!loading.value) { rememberPause(); progress.record(true); }
  });
  audio.addEventListener('ended', handlePlaybackEnd);
  audio.addEventListener('error', () => { if (!currentSource() || !audio.error || loading.value && resumeVersion !== playVersion) return; loading.value = false; playing.value = false; library.notify('音频暂时无法加载，请稍后再试。'); });

  async function playAlbum(nextAlbum: ListeningAlbum, nextChapters: ListeningChapter[], index = 0, paging?: { page: number; pageSize: number; pages: number }, automatic = false, shelf?: { entries: PreviewEntry[]; next: ReturnType<typeof shelfReader> | null }) {
    prepareMedia();
    if (nextAlbum.demo && !demoAudioUrl) { library.notify('旧示例音源已停用，请从发现页选择真实音乐。'); return; }
    stopPractice();
    const nextChapter = nextChapters[index];
    if (!nextChapter) { library.notify('这张专辑暂时没有可播放的章节。'); return; }
    if (!allowPlayback(automatic)) return;
    if (!shelf && !restoredPending.value && album.value?.id === nextAlbum.id && chapter.value?.id === nextChapter.id) {
      if (nextChapter.resumePosition !== undefined && Number.isFinite(nextChapter.resumePosition) && nextChapter.resumePosition >= 0) {
        seek(nextChapter.resumePosition);
        if (!playing.value) await toggle();
      } else await toggle();
      return;
    }
    pausedResume = null;
    progress.record(true);
    const request = beginRequest();
    const controller = new AbortController();
    recoveryController = controller;
    const session = { token: request.identity.token, refreshToken: localStorage.getItem('refreshToken') || '' };
    recoveryMessage.value = '';
    const replacingQueue = nextChapters !== chapters.value;
    audio.pause();
    playing.value = false;
    loading.value = true;
    try {
      let mediaUrl = nextChapter.mediaUrl;
      const explicit = nextChapter.resumePosition !== undefined && Number.isFinite(nextChapter.resumePosition) && nextChapter.resumePosition >= 0;
      let startAt = explicit ? nextChapter.resumePosition! : 0;
      let recovery = explicit ? '使用指定播放位置' : automatic ? '自动续章从头播放' : '从头播放';
      if (nextAlbum.demo) mediaUrl = demoAudioUrl;
      else {
        const [playback, cloud] = await Promise.all([
          albumsService.getPlayback(Number(nextChapter.id), controller.signal, session),
          explicit || automatic ? Promise.resolve(null) : listeningProgress.readCloud(nextAlbum.id, nextChapter.id, { signal: controller.signal, session }),
        ]);
        mediaUrl = playback.data.mediaUrl;
        if (!currentRequest(request)) return;
        Object.assign(nextChapter, contentVisual(playback.data));
        nextChapter.coverUrl = playback.data.coverUrl;
        if (!explicit && !automatic) {
          const selected = chooseListeningPosition(listeningProgress.find(nextAlbum.id, nextChapter.id), cloud?.record || null);
          startAt = selected.position;
          recovery = selected.source === 'local' ? '按当前账号的本机进度恢复' : selected.source === 'cloud' ? '按当前账号的云端进度恢复' : '没有可恢复进度，从头播放';
          if (cloud?.status === 'unavailable') recovery += '；云端进度暂不可用';
          else if (selected.source === 'local' && cloud?.record?.updatedAt === null) recovery += '；云端缺少时间，未判断新旧';
        }
      }
      if (nextAlbum.demo && !explicit && !automatic) startAt = listeningProgress.find(nextAlbum.id, nextChapter.id)?.positionSeconds || 0;
      if (!currentRequest(request) || sleep.checkDeadline() || sleep.expired.value) return;
      if (!mediaUrl) throw new Error('此声音暂时没有可用的音频文件。');
      if (sleep.chapterId.value !== null && sleep.chapterId.value !== String(nextChapter.id)) {
        sleep.cancelChapter();
        library.notify('已切换声音，取消原章节结束暂停');
      }
      album.value = nextAlbum;
      if (replacingQueue) {
        queuePaging.value = paging ? { firstPage: paging.page, lastPage: paging.page, pageSize: paging.pageSize, pages: paging.pages } : null;
        queueContinuationEnabled.value = true;
        excludedQueueTracks.clear();
        shelfContinuation.value = shelf?.next ?? null;
        queueEntries.value = nextChapters.map((item, offset) => ({ ...makeQueueEntry(item, paging ? 'page' : 'selection', paging?.page), album: shelf?.entries[offset]?.album ?? nextAlbum }));
      }
      chapterIndex.value = index;
      position.value = 0;
      duration.value = 0;
      assignSource(mediaUrl, request, startAt);
      restoredPending.value = false;
      await audio.play();
      if (!currentRequest(request) || sleep.checkDeadline() || sleep.expired.value) return;
      recoveryMessage.value = recovery;
      if (nextAlbum.demo) library.notify('正在播放公共器乐示例，用于体验播放器，并非书籍正文。');
    } catch (error) {
      if (currentRequest(request)) library.notify(playbackMessage(error));
    } finally {
      controller.abort();
      if (recoveryController === controller) recoveryController = undefined;
      if (currentRequest(request)) loading.value = false;
    }
  }

  async function recoverTrack(select: (options: { session: RequestSession; signal: AbortSignal }) => Promise<{ albumId: number | string; trackId: number | string; positionSeconds?: number } | null>) {
    if (!auth.isAuthenticated || isDemoMode || loading.value) return;
    prepareMedia();
    if (!allowPlayback(false)) return;
    progress.record(true);
    const request = beginRequest();
    const controller = new AbortController();
    recoveryController = controller;
    const session = { token: request.identity.token, refreshToken: localStorage.getItem('refreshToken') || '' };
    loading.value = true;
    audio.pause();
    playing.value = false;
    try {
      const target = await select({ session, signal: controller.signal });
      if (!currentRequest(request)) return;
      if (!target) return;
      const response = await albumsService.getTrackDetail(Number(target.trackId), { session, signal: controller.signal });
      if (!currentRequest(request)) return;
      const detail = response.data;
      if (String(detail.albumId) !== String(target.albumId) || String(detail.trackId) !== String(target.trackId)) throw new Error('收听记录与声音资料不匹配，请从目录重新选择。');
      if (!detail.playable) { library.notify('这段声音暂不可播放，请查看详情或先解锁。'); return; }
      loading.value = false;
      if (currentSource() && String(chapter.value?.id) === String(target.trackId) && String(album.value?.id) === String(target.albumId)) {
        if (target.positionSeconds !== undefined) seek(target.positionSeconds);
        await toggle();
      } else await playAlbum({ id: detail.albumId, title: detail.albumTitle, cover: detail.albumCoverUrl || '', description: detail.albumIntro || '', creator: '', category: '', count: 0, demo: false },
        [{ id: detail.trackId, title: detail.trackTitle, duration: detail.mediaDuration || 0, locked: !detail.playable, resumePosition: target.positionSeconds }]);
    } catch (failure) { if (currentRequest(request)) library.notify(playbackMessage(failure)); }
    finally {
      controller.abort();
      if (recoveryController === controller) recoveryController = undefined;
      if (currentRequest(request)) loading.value = false;
    }
  }

  async function resumeLatest() {
    await recoverTrack(async options => {
      const cloud = await listeningProgress.readLatest(options);
      if (options.signal.aborted) return null;
      const local = listeningProgress.latest;
      const selected = chooseListeningPosition(local, cloud.record);
      const target = selected.source === 'local' ? local : cloud.record;
      if (!target) library.notify(cloud.status === 'unavailable' ? '云端记录暂不可用，当前账号也没有本机记录。' : '当前账号暂无可恢复的收听记录。');
      return target ? { albumId: target.albumId, trackId: target.trackId } : null;
    });
  }

  async function restoreLatestPaused() {
    if (!auth.ready || isDemoMode || auth.token && !auth.isAuthenticated || listeningProgress.owner === null || album.value || loading.value || restoring.value) return;
    const request = beginRequest();
    const controller = new AbortController();
    recoveryController = controller;
    const session = { token: request.identity.token, refreshToken: localStorage.getItem('refreshToken') || '' };
    restoring.value = true;
    recoveryMessage.value = '正在找回上次的收听位置…';
    try {
      const cloud = auth.isAuthenticated ? await listeningProgress.readLatest({ session, signal: controller.signal }) : null;
      if (!currentRequest(request) || album.value) return;
      const local = listeningProgress.latest;
      const choice = chooseListeningPosition(local, cloud?.record || null);
      const target = choice.source === 'local' ? local : cloud?.record;
      if (!target) { recoveryMessage.value = cloud?.status === 'unavailable' ? '上次收听记录暂不可用，可从目录选择声音。' : ''; return; }
      const response = await albumsService.getTrackDetail(Number(target.trackId), { session, signal: controller.signal });
      if (!currentRequest(request) || album.value) return;
      const detail = response.data;
      if (String(detail.trackId) !== String(target.trackId) || String(detail.albumId) !== String(target.albumId)) throw new Error('收听记录与声音不匹配');
      if (!detail.playable) { recoveryMessage.value = '上次的声音需要重新解锁，可在收听记录中查看。'; return; }
      const pageSize = 20;
      const page = Number.isSafeInteger(detail.orderNum) && detail.orderNum! > 0 ? Math.floor((detail.orderNum! - 1) / pageSize) + 1 : 1;
      const [albumResponse, queueResponse] = await Promise.allSettled([
        albumsService.getAlbumDetail(detail.albumId, { session, signal: controller.signal }),
        albumsService.getAlbumTrackList({ albumId: detail.albumId, page, limit: pageSize }, controller.signal),
      ]);
      if (!currentRequest(request) || album.value) return;
      const metadata = albumResponse.status === 'fulfilled' && String(albumResponse.value.data.albumInfo.id) === String(detail.albumId) ? albumResponse.value.data : null;
      const seconds = Number(detail.mediaDuration);
      const mediaDuration = Number.isFinite(seconds) && seconds > 0 ? seconds : 0;
      const complete = mediaDuration > 0 && target.positionSeconds >= mediaDuration;
      const restoredPosition = complete || !mediaDuration ? 0 : Math.min(target.positionSeconds, mediaDuration);
      const restoredChapter: ListeningChapter = { ...contentVisual(detail), coverUrl: detail.coverUrl || detail.albumCoverUrl, id: detail.trackId, title: detail.trackTitle, duration: mediaDuration, locked: false, accessState: detail.accessState, accessLabel: detail.accessLabel };
      let restoredQueue = [restoredChapter];
      let restoredIndex = 0;
      let paging: typeof queuePaging.value = null;
      if (queueResponse.status === 'fulfilled') {
        const data = queueResponse.value.data;
        const index = data.records.findIndex(item => String(item.trackId) === String(detail.trackId));
        if (index >= 0) {
          restoredQueue = data.records.map(item => ({ id: item.trackId, title: item.trackTitle, duration: item.mediaDuration || 0, locked: !(item.playable ?? !item.isShowPaidMark), accessState: item.accessState, accessLabel: item.accessLabel }));
          restoredQueue[index] = restoredChapter;
          restoredIndex = index;
          paging = { firstPage: page, lastPage: page, pageSize, pages: data.pages };
        }
      }
      album.value = { id: detail.albumId, title: detail.albumTitle, cover: detail.coverUrl || detail.albumCoverUrl || '', description: detail.albumIntro || '', creator: metadata?.announcer?.nickname || '', creatorId: metadata?.announcer?.id, category: metadata?.baseCategoryView?.category1Name || '', count: metadata?.albumInfo?.includeTrackCount || 0, demo: false, payType: detail.payType, priceType: detail.priceType || undefined };
      queueEntries.value = restoredQueue.map(item => makeQueueEntry(item, paging ? 'page' : 'selection', paging?.firstPage));
      queuePaging.value = paging;
      chapterIndex.value = restoredIndex;
      position.value = restoredPosition;
      duration.value = mediaDuration;
      restoredPending.value = true;
      recoveryMessage.value = complete ? '上次已听完，点击播放将从头开始。' : `已找回${choice.source === 'cloud' ? '当前账号云端' : '当前身份本机'}的收听位置，点击继续播放。`;
      restorationRevision.value++;
    } catch {
      if (currentRequest(request)) recoveryMessage.value = '暂时没能找回上次的声音，可从收听记录重新选择。';
    } finally {
      controller.abort();
      if (recoveryController === controller) recoveryController = undefined;
      if (currentRequest(request)) restoring.value = false;
    }
  }

  async function resumeCloudRecord(albumId: number, trackId: number, positionSeconds: number) {
    if (!Number.isSafeInteger(albumId) || albumId < 1 || !Number.isSafeInteger(trackId) || trackId < 1 || !Number.isFinite(positionSeconds) || positionSeconds < 0) return;
    await recoverTrack(async () => ({ albumId, trackId, positionSeconds }));
  }

  async function toggle() {
    if (practicing.value) { stopPractice(); return; }
    if (restoredPending.value && album.value && chapter.value) {
      const staged = chapters.value.map((item, index) => index === chapterIndex.value ? { ...item, resumePosition: position.value } : item);
      const paging = queuePaging.value;
      await playAlbum(album.value, staged, chapterIndex.value, paging ? { page: paging.firstPage, pageSize: paging.pageSize, pages: paging.pages } : undefined);
      return;
    }
    prepareMedia();
    if (loading.value) { pausePlayback(); return; }
    if (album.value?.demo && !demoAudioUrl) { audio.pause(); library.notify('旧示例音源已停用，请从发现页选择真实音乐。'); return; }
    if (!chapter.value) { library.notify('先选择一本书或一个章节，再开始收听。'); return; }
    if (!audio.paused) pausePlayback();
    else {
      if (!allowPlayback(false)) return;
      const request = beginRequest();
      const trackId = chapter.value.id;
      const requestedSeekVersion = seekVersion;
      let previousPosition = resumePositionFromPause();
      loading.value = true;
      try {
        if (album.value && !album.value.demo) {
          const playback = (await albumsService.getPlayback(Number(trackId))).data;
          if (!currentRequest(request) || sleep.checkDeadline() || sleep.expired.value) return;
          if (requestedSeekVersion !== seekVersion) previousPosition = audio.currentTime;
          if (audio.src !== new URL(playback.mediaUrl, location.origin).href) {
            progress.record(true);
            assignSource(playback.mediaUrl, request, previousPosition);
          }
        }
        if (!currentRequest(request) || !currentSource() || sleep.checkDeadline() || sleep.expired.value) return;
        resumeVersion = request.version;
        if (audio.readyState >= 1 && Number.isFinite(audio.duration) && previousPosition >= 0 && previousPosition < audio.duration) {
          audio.currentTime = previousPosition;
          position.value = previousPosition;
          resumeAt = 0;
        } else if (resumeAt === 0 && previousPosition > 0) resumeAt = previousPosition;
        await audio.play();
        if (!currentRequest(request) || sleep.checkDeadline() || sleep.expired.value) return;
        pausedResume = null;
      } catch (failure) { if (currentRequest(request)) library.notify(playbackMessage(failure)); }
      finally { if (currentRequest(request)) loading.value = false; }
    }
  }

  async function skip(direction: number, automatic = false) {
    stopPractice();
    if (!album.value || loading.value || queuePageLoading.value || (direction !== -1 && direction !== 1)) return;
    if (!allowPlayback(automatic)) return;
    const request = beginRequest();
    const queue = queuePaging.value;
    const needsPage = direction > 0 ? chapterIndex.value + direction >= chapters.value.length : chapterIndex.value + direction < 0;
    while (direction > 0 && !pendingQueueCount.value && shelfContinuation.value && queueContinuationEnabled.value) {
      if (!await loadShelfPage() || !currentRequest(request)) return;
    }
    const targetPage = queue ? direction > 0 ? queue.lastPage + 1 : queue.firstPage - 1 : 0;
    if (needsPage && direction > 0 && queue && !queueContinuationEnabled.value) { library.notify('待播已清空；如需继续后续页，请先在队列中恢复分页加载。'); return; }
    if (needsPage && queue && targetPage >= 1 && targetPage <= queue.pages) {
      const version = queueVersion.value;
      const currentAlbumId = album.value.id;
      const controller = new AbortController();
      queuePageController = controller;
      queuePageLoading.value = true;
      try {
        const response = await albumsService.getAlbumTrackList({ albumId: currentAlbumId, page: targetPage, limit: queue.pageSize }, controller.signal);
        if (!currentRequest(request) || version !== queueVersion.value || album.value?.id !== currentAlbumId || sleep.checkDeadline() || sleep.expired.value) return;
        const known = new Set(chapters.value.map(item => String(item.id)));
        const next = response.data.records.filter(track => {
          const id = String(track.trackId);
          if (!(track.playable ?? !track.isShowPaidMark) || known.has(id) || excludedQueueTracks.has(id)) return false;
          known.add(id);
          return true;
        })
          .map(track => ({ id: track.trackId, title: track.trackTitle, duration: track.mediaDuration, locked: false, accessState: track.accessState, accessLabel: track.accessLabel }));
        if (direction > 0) queue.lastPage = targetPage;
        else queue.firstPage = targetPage;
        if (!next.length) {
          const more = direction > 0 ? queue.lastPage < queue.pages : queue.firstPage > 1;
          library.notify(more ? '该页暂无可加入的声音；可再次切章读取相邻页，或从目录选择。' : '当前方向已读到分页边界，暂无可加入的声音，请查看目录或解锁内容。');
          return;
        }
        const entries = next.map(item => makeQueueEntry(item, 'page', targetPage));
        if (direction > 0) queueEntries.value = [...queueEntries.value, ...entries];
        else { queueEntries.value = [...entries, ...queueEntries.value]; chapterIndex.value += entries.length; }
      } catch (failure) { if (currentRequest(request)) library.notify(failure instanceof Error ? failure.message : '下一页章节读取失败，请稍后重试。'); return; }
      finally {
        if (queuePageController === controller) queuePageController = undefined;
        if (currentRequest(request)) queuePageLoading.value = false;
      }
    }
    if (!currentRequest(request) || !album.value || sleep.checkDeadline() || sleep.expired.value) return;
    const nextIndex = chapterIndex.value + direction;
    if (nextIndex < 0 || nextIndex >= chapters.value.length) { library.notify(direction < 0 ? '已经是第一章了' : '已经是最后一章了'); return; }
    await playAlbum(queueEntries.value[nextIndex]?.album ?? album.value, chapters.value, nextIndex, undefined, automatic);
  }

  function seek(seconds: number) {
    stopPractice();
    if (restoredPending.value && Number.isFinite(seconds) && duration.value > 0) {
      position.value = Math.max(0, Math.min(duration.value, seconds));
      recoveryMessage.value = '起播位置已选择，点击继续播放后生效。';
      return;
    }
    if (!currentSource() || !Number.isFinite(seconds) || !Number.isFinite(duration.value) || duration.value <= 0) return;
    if (recoveryController) {
      invalidatePending();
      resumeVersion = playVersion;
      recoveryMessage.value = '使用手动指定的位置，已取消等待中的恢复请求';
    }
    pausedResume = null;
    seekVersion++;
    resumeAt = 0;
    audio.currentTime = Math.max(0, Math.min(duration.value, seconds));
    position.value = audio.currentTime;
    progress.record();
  }

  function seekBy(direction: number) {
    if (loading.value || (direction !== -1 && direction !== 1)) return;
    seek(readPosition() + (direction < 0 ? -seekBackwardSeconds : seekForwardSeconds));
  }

  function setVolume(value: number) {
    if (!Number.isFinite(value)) return;
    volume.value = Math.max(0, Math.min(1, value));
    try { audio.volume = volume.value; } catch { }
    saveLocal('bookworm.volume', volume.value);
  }

  function cycleSpeed() {
    setSpeed(playbackSpeeds[(playbackSpeeds.indexOf(speed.value) + 1) % playbackSpeeds.length]!);
  }

  function speedForAlbum(id?: number | string) {
    return id !== undefined && Object.hasOwn(albumSpeeds.value, String(id)) ? albumSpeeds.value[String(id)]! : defaultSpeed.value;
  }

  function applySpeed(value: number) {
    try {
      audio.playbackRate = value;
      speed.value = audio.playbackRate;
      return true;
    } catch {
      speed.value = audio.playbackRate;
      library.notify('当前浏览器无法设置此播放倍速，请选择其他倍率。');
      return false;
    }
  }

  watch(() => album.value?.id, id => { applySpeed(speedForAlbum(id)); }, { flush: 'sync' });

  function setDefaultSpeed(value: number) {
    if (!isPlaybackSpeed(value)) return;
    if (!hasAlbumSpeed.value && !applySpeed(value)) return;
    defaultSpeed.value = value;
    if (!saveLocal('bookworm.speed', value)) library.notify('倍速已应用，但浏览器无法保存默认偏好。');
  }

  function setSpeed(value: number) {
    if (!isPlaybackSpeed(value)) return;
    if (!hasAlbumSpeed.value || !album.value) { setDefaultSpeed(value); return; }
    if (!applySpeed(value)) return;
    albumSpeeds.value[String(album.value.id)] = value;
    if (!saveLocal('bookworm.album-speeds', albumSpeeds.value)) library.notify('专辑倍速已应用，但浏览器无法保存偏好。');
  }

  function rememberAlbumSpeed(enabled: boolean) {
    if (!album.value) return;
    const id = String(album.value.id);
    if (enabled) albumSpeeds.value[id] = speed.value;
    else {
      if (!applySpeed(defaultSpeed.value)) return;
      delete albumSpeeds.value[id];
    }
    if (!saveLocal('bookworm.album-speeds', albumSpeeds.value)) library.notify('本次设置已应用，但浏览器无法保存专辑偏好。');
  }

  function setTimer(value: number) {
    if (!sleep.setMinutes(value)) { library.notify('定时分钟须为 1～180 的整数，或选择关闭。'); return; }
    library.notify(timerMinutes.value ? `将在 ${timerMinutes.value} 分钟后暂停播放` : '已关闭定时暂停');
  }

  function setChapterEndTimer() {
    if (!chapter.value || !currentSource() || audio.ended || loading.value) { library.notify('请先载入当前声音，再设置本章结束暂停。'); return; }
    sleep.setChapter(String(chapter.value.id));
    library.notify('将在当前章节结束时暂停，不再自动播放下一章');
  }

  function cycleTimer() {
    const choices = [0, 15, 30, 60];
    setTimer(choices[(choices.indexOf(timerMinutes.value) + 1) % choices.length]!);
  }

  function readPosition() { return restoredPending.value ? position.value : Number.isFinite(audio.currentTime) ? audio.currentTime : 0; }
  function captureBookmarkPosition(albumId: number | string, trackId: number | string) {
    if (loading.value || !currentSource() || String(album.value?.id) !== String(albumId) || String(chapter.value?.id) !== String(trackId)
      || audio.readyState < 1 || !Number.isFinite(audio.duration) || audio.duration <= 0 || !Number.isFinite(audio.currentTime)) return null;
    return Math.max(0, Math.min(audio.duration, audio.currentTime));
  }
  function makeQueueEntry(item: ListeningChapter, origin: PlaybackQueueEntry['origin'], page?: number): PlaybackQueueEntry {
    const clean = { ...item };
    delete clean.resumePosition;
    return { entryId: `queue-${++queueEntrySequence}`, chapter: clean, origin, ...(page === undefined ? {} : { page }) };
  }
  function queueEdited() {
    queueVersion.value++;
    prefetchGeneration++;
    prefetchController?.abort();
    prefetchController = undefined;
  }
  function movePendingEntry(entryId: string, direction: number) {
    if (!canEditQueue.value || direction !== -1 && direction !== 1) return false;
    const index = queueEntries.value.findIndex(entry => entry.entryId === entryId);
    const target = index + direction;
    if (index <= chapterIndex.value || target <= chapterIndex.value || target >= queueEntries.value.length) return false;
    const next = [...queueEntries.value];
    const [entry] = next.splice(index, 1);
    next.splice(target, 0, entry!);
    queueEntries.value = next;
    queueEdited();
    return true;
  }
  function removePendingEntry(entryId: string) {
    if (!canEditQueue.value) return false;
    const index = queueEntries.value.findIndex(entry => entry.entryId === entryId);
    if (index <= chapterIndex.value) return false;
    excludedQueueTracks.add(String(queueEntries.value[index]!.chapter.id));
    queueEntries.value = queueEntries.value.filter(entry => entry.entryId !== entryId);
    queueEdited();
    return true;
  }
  function reorderPendingEntry(entryId: string, targetId: string, placement: 'before' | 'after') {
    if (!canEditQueue.value || entryId === targetId) return false;
    const source = queueEntries.value.findIndex(entry => entry.entryId === entryId);
    const target = queueEntries.value.findIndex(entry => entry.entryId === targetId);
    if (source <= chapterIndex.value || target <= chapterIndex.value) return false;
    let insertion = target + (placement === 'after' ? 1 : 0);
    if (source < insertion) insertion--;
    if (insertion === source) return false;
    const reordered = [...queueEntries.value];
    const [entry] = reordered.splice(source, 1);
    reordered.splice(insertion, 0, entry!);
    queueEntries.value = reordered;
    queueEdited();
    return true;
  }
  function clearPendingQueue() {
    if (!canEditQueue.value) return false;
    for (const entry of queueEntries.value.slice(chapterIndex.value + 1)) excludedQueueTracks.add(String(entry.chapter.id));
    queueEntries.value = queueEntries.value.slice(0, chapterIndex.value + 1);
    queueContinuationEnabled.value = false;
    queueEdited();
    return true;
  }
  function resumeQueueContinuation() {
    if (!canEditQueue.value || !(queuePaging.value || shelfContinuation.value)) return;
    queueContinuationEnabled.value = true;
    queueEdited();
    library.notify('已恢复未载入后续页的加载；可点击下一章继续。已移除的声音仍不自动加回。');
  }
  async function playQueueEntry(entryId: string) {
    if (!album.value || loading.value || queuePageLoading.value) return;
    const index = queueEntries.value.findIndex(entry => entry.entryId === entryId);
    if (index < 0 || queueEntries.value[index]?.chapter.locked) return;
    await playAlbum(queueEntries.value[index]?.album ?? album.value, chapters.value, index);
  }
  async function loadShelfPage() {
    const next = shelfContinuation.value;
    if (!next || queuePageLoading.value || !queueContinuationEnabled.value) return;
    const controller = new AbortController();
    queuePageController = controller;
    queuePageLoading.value = true;
    try {
      const batch = await next(controller.signal);
      if (controller.signal.aborted || next !== shelfContinuation.value) return;
      const known = new Set(chapters.value.map(item => String(item.id)));
      for (const item of batch.entries) {
        if (!known.has(String(item.chapter.id)) && !excludedQueueTracks.has(String(item.chapter.id))) queueEntries.value.push({ ...makeQueueEntry(item.chapter, 'selection'), album: item.album });
      }
      if (!batch.more) shelfContinuation.value = null;
      return true;
    } catch (failure) {
      if (!controller.signal.aborted) library.notify(failure instanceof Error ? failure.message : '书架读取失败，可重新读取');
    } finally {
      if (queuePageController === controller) { queuePageController = undefined; queuePageLoading.value = false; }
    }
  }
  function enqueue(nextAlbum: ListeningAlbum, nextChapter: ListeningChapter) {
    if (loading.value || queuePageLoading.value) { library.notify('正在切换声音或读取队列，请稍后再添加。'); return; }
    if (nextChapter.locked) { library.notify('请先解锁这段声音。'); return; }
    if (!album.value) { library.notify('请先开始播放，再添加待播声音。'); return; }
    if (chapters.value.some(item => String(item.id) === String(nextChapter.id))) { library.notify('这段声音已在当前队列中。'); return; }
    if (queuePaging.value) { library.notify('分页队列会按专辑顺序自动加载，请从目录直接选择这段声音。'); return; }
    queueEntries.value = [...queueEntries.value, { ...makeQueueEntry(nextChapter, 'manual'), album: nextAlbum }];
    excludedQueueTracks.delete(String(nextChapter.id));
    queueEdited();
    library.notify('已加入播放队列');
  }

  watch([() => auth.ready, () => auth.token, () => auth.profile?.id, () => auth.sessionRevision], () => { void restoreLatestPaused(); }, { immediate: true, flush: 'post' });

  return { album, chapter, chapters, chapterIndex, playing, loading, position, duration, volume, speed, queueOpen, timerMinutes, timerEndsAt,
    listeningActivityStatus: listeningActivity.status, playPractice, stopPractice, practicing,
    spectrumCapability,
    queueEntries, currentQueueEntryId, pendingQueueCount, canEditQueue, queueSource, queuePageLoading, queueRevision: queueVersion,
    movePendingEntry, reorderPendingEntry, removePendingEntry, clearPendingQueue, resumeQueueContinuation, playQueueEntry, loadShelfPage, hasShelfContinuation: computed(() => !!shelfContinuation.value), queueContinuationEnabled,
    smartResumeEnabled, setSmartResume, timerAtChapterEnd, setChapterEndTimer,
    defaultSpeed, hasAlbumSpeed, speedForAlbum, setDefaultSpeed, rememberAlbumSpeed,
    localProgressStatus: progress.localStatus, cloudProgressStatus: progress.cloudStatus, pendingProgressCount: progress.pendingCount,
    progressSyncBusy: progress.busy, retryProgressSync: progress.retry,
    recoveryMessage, restoring, restoredPending, restorationRevision, playStartRevision, restoreLatestPaused, resumeLatest, resumeCloudRecord,
    readPosition, captureBookmarkPosition, setRepeatBoundary, pauseForRepeat, enqueue, playAlbum, toggle, skip, seek, seekBy, setVolume, setSpeed, setTimer, cycleSpeed, cycleTimer };
});
