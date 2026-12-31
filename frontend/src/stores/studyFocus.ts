import { computed, onScopeDispose, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import { usePlayerStore } from './player';
import { useLibraryStore } from './library';
import { useAppearanceStore } from './appearance';
import { AmbientAudioEngine, ambientScenePresets, isAmbientSceneId, type AmbientSceneId } from '../utils/ambientAudio';
import { formatTime, readLocal, saveLocal } from '../utils/storage';

export type StudyFocusTab = 'ab' | 'ambient' | 'notes' | 'study';
export type AbLoopLimit = 0 | 3 | 5;
export type AbGapSeconds = 0 | 1 | 2;
export type PomodoroPhase = 'idle' | 'focus' | 'break';

const STORAGE_KEY = 'bookworm.study-focus.v1';

interface PersistedFocusPrefs {
  ambientScene: AmbientSceneId;
  ambientVolume: number;
  followMainAudio: boolean;
  focusMinutes: number;
  breakMinutes: number;
  pauseAudioOnFocusEnd: boolean;
  abLoopLimit: AbLoopLimit;
  abGapSeconds: AbGapSeconds;
}

function loadPrefs(): PersistedFocusPrefs {
  const raw = readLocal<Partial<PersistedFocusPrefs>>(STORAGE_KEY, {});
  return {
    ambientScene: isAmbientSceneId(raw.ambientScene) ? raw.ambientScene : 'coastal',
    ambientVolume: typeof raw.ambientVolume === 'number' && Number.isFinite(raw.ambientVolume) ? Math.max(0.05, Math.min(1, raw.ambientVolume)) : 0.28,
    followMainAudio: typeof raw.followMainAudio === 'boolean' ? raw.followMainAudio : true,
    focusMinutes: typeof raw.focusMinutes === 'number' && Number.isInteger(raw.focusMinutes) && raw.focusMinutes >= 1 && raw.focusMinutes <= 120 ? raw.focusMinutes : 25,
    breakMinutes: typeof raw.breakMinutes === 'number' && Number.isInteger(raw.breakMinutes) && raw.breakMinutes >= 1 && raw.breakMinutes <= 60 ? raw.breakMinutes : 5,
    pauseAudioOnFocusEnd: typeof raw.pauseAudioOnFocusEnd === 'boolean' ? raw.pauseAudioOnFocusEnd : false,
    abLoopLimit: raw.abLoopLimit === 3 || raw.abLoopLimit === 5 ? raw.abLoopLimit : 0,
    abGapSeconds: raw.abGapSeconds === 1 || raw.abGapSeconds === 2 ? raw.abGapSeconds : 0,
  };
}

export const useStudyFocusStore = defineStore('studyFocus', () => {
  const player = usePlayerStore();
  const library = useLibraryStore();
  const appearance = useAppearanceStore();
  const engine = new AmbientAudioEngine();

  const prefs = loadPrefs();

  // Panel state
  const panelOpen = ref(false);
  const activeTab = ref<StudyFocusTab>('ab');
  const quickNoteCaptureRevision = ref(0);

  // AB Repeat state
  const pointA = ref<number | null>(null);
  const pointB = ref<number | null>(null);
  const abSuspended = ref(false);
  const abLoopLimit = ref<AbLoopLimit>(prefs.abLoopLimit);
  const abGapSeconds = ref<AbGapSeconds>(prefs.abGapSeconds);
  const abLoopCount = ref(0);
  const abWaitingGap = ref(false);
  let abGapTimer: ReturnType<typeof setTimeout> | undefined;
  let abPollFrame = 0;
  let internalSeekUntil = 0;

  const abReady = computed(() => pointA.value !== null && pointB.value !== null && pointB.value - pointA.value >= 1);
  const abActive = computed(() => abReady.value && !abSuspended.value);

  // Ambient Mixer state (never auto-plays on refresh)
  const ambientSupported = engine.supported;
  const ambientScene = ref<AmbientSceneId>(prefs.ambientScene);
  const ambientEnabled = ref(false);
  const ambientPlaying = ref(false);
  const ambientVolume = ref(prefs.ambientVolume);
  const followMainAudio = ref(prefs.followMainAudio);

  // Pomodoro Focus Timer state
  const focusMinutes = ref(prefs.focusMinutes);
  const breakMinutes = ref(prefs.breakMinutes);
  const pauseAudioOnFocusEnd = ref(prefs.pauseAudioOnFocusEnd);
  const pomodoroPhase = ref<PomodoroPhase>('idle');
  const pomodoroEndsAt = ref(0);
  const pomodoroRemainingSeconds = ref(0);
  const pomodoroPrompt = ref('');
  let pomodoroTickTimer: ReturnType<typeof setInterval> | undefined;
  let suppressSleepWatch = false;

  const hasActiveTool = computed(() => abActive.value || ambientEnabled.value || pomodoroPhase.value !== 'idle');

  function persistPrefs() {
    saveLocal(STORAGE_KEY, {
      ambientScene: ambientScene.value,
      ambientVolume: ambientVolume.value,
      followMainAudio: followMainAudio.value,
      focusMinutes: focusMinutes.value,
      breakMinutes: breakMinutes.value,
      pauseAudioOnFocusEnd: pauseAudioOnFocusEnd.value,
      abLoopLimit: abLoopLimit.value,
      abGapSeconds: abGapSeconds.value,
    });
  }

  watch([ambientScene, ambientVolume, followMainAudio, focusMinutes, breakMinutes, pauseAudioOnFocusEnd, abLoopLimit, abGapSeconds], persistPrefs);

  function openPanel(tab?: StudyFocusTab) {
    if (tab) activeTab.value = tab;
    panelOpen.value = true;
  }

  function closePanel() {
    panelOpen.value = false;
  }

  function togglePanel(tab?: StudyFocusTab) {
    if (panelOpen.value && (!tab || activeTab.value === tab)) {
      panelOpen.value = false;
    } else {
      openPanel(tab);
    }
  }

  function openQuickNote() {
    activeTab.value = 'notes';
    panelOpen.value = true;
    quickNoteCaptureRevision.value++;
  }

  // --- AB Repeat ---
  function clearGapTimer() {
    clearTimeout(abGapTimer);
    abGapTimer = undefined;
    abWaitingGap.value = false;
  }

  function resetAb(silent = false) {
    clearGapTimer();
    const hadRange = pointA.value !== null || pointB.value !== null;
    pointA.value = null;
    pointB.value = null;
    abSuspended.value = false;
    abLoopCount.value = 0;
    if (hadRange && !silent) library.notify('已清除 AB 复读区间');
  }

  function setPointA(position?: number) {
    if (!player.chapter || !player.duration || player.loading) {
      library.notify('请先载入可播放的声音，再设置 A 点');
      return false;
    }
    clearGapTimer();
    const pos = Math.max(0, Math.min(player.duration, position ?? player.readPosition()));
    if (pointB.value !== null) {
      if (Math.abs(pointB.value - pos) < 1) {
        library.notify('A、B 两点间隔需至少 1 秒');
        return false;
      }
      if (pos > pointB.value) {
        pointA.value = pointB.value;
        pointB.value = pos;
      } else {
        pointA.value = pos;
      }
      abSuspended.value = false;
      abLoopCount.value = 0;
      library.notify(`AB 复读已开启：${formatTime(pointA.value)} – ${formatTime(pointB.value)}`);
    } else {
      pointA.value = pos;
      abSuspended.value = false;
      abLoopCount.value = 0;
      library.notify(`已标记 A 点：${formatTime(pos)}`);
    }
    return true;
  }

  function setPointB(position?: number) {
    if (!player.chapter || !player.duration || player.loading) {
      library.notify('请先载入可播放的声音，再设置 B 点');
      return false;
    }
    clearGapTimer();
    const pos = Math.max(0, Math.min(player.duration, position ?? player.readPosition()));
    if (pointA.value === null) {
      if (pos < 1) {
        library.notify('当前进度不足 1 秒，请先标记 A 点或稍后再设 B 点');
        return false;
      }
      pointA.value = 0;
      pointB.value = pos;
    } else {
      if (Math.abs(pos - pointA.value) < 1) {
        library.notify('A、B 两点间隔需至少 1 秒');
        return false;
      }
      if (pos < pointA.value) {
        pointB.value = pointA.value;
        pointA.value = pos;
      } else {
        pointB.value = pos;
      }
    }
    abSuspended.value = false;
    abLoopCount.value = 0;
    if (player.readPosition() >= pointB.value - 0.15) {
      seekInternal(pointA.value);
    }
    library.notify(`AB 复读已开启：${formatTime(pointA.value)} – ${formatTime(pointB.value)}`);
    return true;
  }

  function resumeAb() {
    if (!abReady.value || pointA.value === null) return;
    clearGapTimer();
    abSuspended.value = false;
    abLoopCount.value = 0;
    seekInternal(pointA.value);
    if (!player.playing && !player.loading) void player.toggle();
    library.notify(`已恢复 AB 复读：${formatTime(pointA.value)} – ${formatTime(pointB.value!)}`);
  }

  function setAbLoopLimit(limit: AbLoopLimit) {
    abLoopLimit.value = limit;
    abLoopCount.value = 0;
  }

  function setAbGapSeconds(seconds: AbGapSeconds) {
    abGapSeconds.value = seconds;
  }

  function seekInternal(seconds: number) {
    internalSeekUntil = Date.now() + 450;
    player.seek(seconds);
  }

  function triggerAbLoop() {
    if (!abActive.value || abWaitingGap.value || pointA.value === null || pointB.value === null
        || player.readPosition() < pointB.value - 0.08) return false;
    const nextCount = abLoopCount.value + 1;
    if (abLoopLimit.value > 0 && nextCount >= abLoopLimit.value) {
      abLoopCount.value = nextCount;
      abSuspended.value = true;
      clearGapTimer();
      library.notify(`已完成 ${abLoopLimit.value} 次 AB 复读，继续正常播放`);
      return false;
    }
    abLoopCount.value = nextCount;
    if (abGapSeconds.value > 0) {
      abWaitingGap.value = true;
      const canResume = player.pauseForRepeat();
      const startPos = pointA.value;
      abGapTimer = setTimeout(() => {
        abGapTimer = undefined;
        if (!abWaitingGap.value || !abActive.value || pointA.value !== startPos) return;
        abWaitingGap.value = false;
        if (!canResume() || player.loading || player.playing) return;
        seekInternal(startPos);
        if (!player.playing && !player.loading) void player.toggle();
      }, abGapSeconds.value * 1000);
    } else {
      seekInternal(pointA.value);
      if (!player.playing && !player.loading) void player.toggle();
    }
    return true;
  }

  player.setRepeatBoundary(triggerAbLoop);

  function pollAb() {
    abPollFrame = 0;
    if (!abActive.value || abWaitingGap.value || !player.playing || pointA.value === null || pointB.value === null) return;
    const nowPos = player.readPosition();
    if (Date.now() > internalSeekUntil) {
      if (nowPos < pointA.value - 0.6 || nowPos > pointB.value + 1.2) {
        abSuspended.value = true;
        clearGapTimer();
        library.notify('已跳出 AB 区间，复读已挂起（可在精听面板一键恢复）');
        return;
      }
    }
    if (nowPos >= pointB.value - 0.08) {
      triggerAbLoop();
      syncAbLoop();
      return;
    }
    abPollFrame = requestAnimationFrame(pollAb);
  }

  function syncAbLoop() {
    cancelAnimationFrame(abPollFrame);
    abPollFrame = 0;
    if (abActive.value && !abWaitingGap.value && player.playing) {
      abPollFrame = requestAnimationFrame(pollAb);
    }
  }

  watch([abActive, abWaitingGap, () => player.playing], syncAbLoop, { immediate: true });

  // Detect manual seek while paused or playing
  watch(() => player.position, (pos) => {
    if (!abActive.value || pointA.value === null || pointB.value === null) return;
    if (abWaitingGap.value && Math.abs(pos - pointB.value) > 0.2) clearGapTimer();
    if (Date.now() <= internalSeekUntil) return;
    if (pos < pointA.value - 0.6 || pos > pointB.value + 1.2) {
      abSuspended.value = true;
      clearGapTimer();
      library.notify('已跳出 AB 区间，复读已挂起');
    }
  });

  // Cancel pending gap timer if user manually pauses/interacts during gap or chapter changes
  watch(() => `${player.album?.id ?? ''}:${player.chapter?.id ?? ''}`, () => {
    resetAb(true);
  });

  // If user clicks play/pause during gap wait, cancel gap timer
  watch(() => player.playing, (isPlaying) => {
    if (abWaitingGap.value && isPlaying) {
      clearGapTimer();
    }
  });

  // --- Ambient Soundscape Mixer ---
  let ambientRevision = 0;
  async function syncAmbientAudio(fadeMs = 300) {
    const revision = ++ambientRevision;
    if (!ambientEnabled.value || !ambientSupported) {
      engine.pause(fadeMs);
      ambientPlaying.value = false;
      return;
    }
    if (followMainAudio.value && !player.playing) {
      engine.pause(fadeMs);
      ambientPlaying.value = false;
      return;
    }
    const ok = await engine.start(ambientScene.value, ambientVolume.value, fadeMs);
    if (revision !== ambientRevision) return;
    ambientPlaying.value = ok;
    if (!ok) {
      ambientEnabled.value = false;
      library.notify('浏览器暂未允许环境声播放，请点击开启重试');
    }
  }

  async function toggleAmbient(force?: boolean) {
    if (!ambientSupported) {
      library.notify('当前浏览器不支持 Web Audio 环境声合成');
      return false;
    }
    const next = typeof force === 'boolean' ? force : !ambientEnabled.value;
    ambientEnabled.value = next;
    await syncAmbientAudio(300);
    if (next !== ambientEnabled.value) return ambientEnabled.value;
    if (next) {
      const preset = ambientScenePresets.find(item => item.id === ambientScene.value);
      if (followMainAudio.value && !player.playing) {
        library.notify(`已开启「${preset?.name || '环境声'}」，将在主音频播放时淡入`);
      } else {
        library.notify(`已开启环境声：${preset?.name || ''}`);
      }
    } else {
      library.notify('已关闭环境声');
    }
    return next;
  }

  async function selectAmbientScene(scene: AmbientSceneId, syncVisual = true) {
    ambientScene.value = scene;
    const preset = ambientScenePresets.find(item => item.id === scene);
    if (syncVisual && preset?.photoId) {
      appearance.select(preset.photoId);
    }
    if (ambientEnabled.value) {
      await syncAmbientAudio(260);
    }
  }

  function setAmbientVolume(value: number) {
    if (!Number.isFinite(value)) return;
    ambientVolume.value = Math.max(0.05, Math.min(1, value));
    if (ambientEnabled.value) engine.setVolume(ambientVolume.value, 100);
  }

  function setFollowMainAudio(enabled: boolean) {
    followMainAudio.value = enabled;
    if (ambientEnabled.value) void syncAmbientAudio(300);
  }

  watch(() => player.playing, () => {
    if (ambientEnabled.value && followMainAudio.value) {
      void syncAmbientAudio(300);
    }
  });

  // --- Pomodoro Focus Timer ---
  function clearPomodoroTimer() {
    clearInterval(pomodoroTickTimer);
    pomodoroTickTimer = undefined;
  }

  function stopPomodoro(silent = false) {
    const wasActive = pomodoroPhase.value !== 'idle';
    clearPomodoroTimer();
    pomodoroPhase.value = 'idle';
    pomodoroEndsAt.value = 0;
    pomodoroRemainingSeconds.value = 0;
    pomodoroPrompt.value = '';
    if (wasActive && !silent) library.notify('已结束番茄专注计时');
  }

  function finishPomodoroPhase() {
    const finished = pomodoroPhase.value;
    clearPomodoroTimer();
    pomodoroPhase.value = 'idle';
    pomodoroEndsAt.value = 0;
    pomodoroRemainingSeconds.value = 0;
    if (player.volume > 0) {
      void engine.playChime(Math.min(0.24, Math.max(0.08, player.volume * 0.3)));
    }
    if (finished === 'focus') {
      if (pauseAudioOnFocusEnd.value) {
        clearGapTimer();
        if (player.playing) void player.toggle();
      }
      pomodoroPrompt.value = `已完成 ${focusMinutes.value} 分钟专注，可开始 ${breakMinutes.value} 分钟休息或继续收听。`;
      library.notify(pomodoroPrompt.value);
    } else if (finished === 'break') {
      pomodoroPrompt.value = '休息时间结束，准备好进入下一轮专注了吗？';
      library.notify(pomodoroPrompt.value);
    }
  }

  function tickPomodoro() {
    if (pomodoroPhase.value === 'idle' || !pomodoroEndsAt.value) return;
    const remain = Math.max(0, Math.ceil((pomodoroEndsAt.value - Date.now()) / 1000));
    pomodoroRemainingSeconds.value = remain;
    if (remain <= 0) finishPomodoroPhase();
  }

  function startPomodoro(phase: 'focus' | 'break' = 'focus') {
    const mins = phase === 'focus' ? focusMinutes.value : breakMinutes.value;
    const hadSleepTimer = player.timerMinutes > 0 || player.timerAtChapterEnd;
    if (hadSleepTimer) {
      suppressSleepWatch = true;
      try { player.setTimer(0); } finally { suppressSleepWatch = false; }
    }
    clearPomodoroTimer();
    pomodoroPrompt.value = '';
    pomodoroPhase.value = phase;
    pomodoroEndsAt.value = Date.now() + mins * 60_000;
    pomodoroRemainingSeconds.value = mins * 60;
    pomodoroTickTimer = setInterval(tickPomodoro, 500);
    library.notify(hadSleepTimer
      ? `已开启${phase === 'focus' ? '专注' : '休息'}计时（${mins} 分钟），并自动关闭睡眠定时`
      : `已开启${phase === 'focus' ? '专注' : '休息'}计时：${mins} 分钟`);
  }

  function setFocusDurations(focus: number, rest: number) {
    if (Number.isInteger(focus) && focus >= 1 && focus <= 120) focusMinutes.value = focus;
    if (Number.isInteger(rest) && rest >= 1 && rest <= 60) breakMinutes.value = rest;
  }

  function dismissPomodoroPrompt() {
    pomodoroPrompt.value = '';
  }

  // Mutual exclusion: if user sets SleepTimerControl while Pomodoro is running, stop Pomodoro
  watch([() => player.timerMinutes, () => player.timerAtChapterEnd], ([mins, atEnd]) => {
    if (suppressSleepWatch) return;
    if ((mins > 0 || atEnd) && pomodoroPhase.value !== 'idle') {
      stopPomodoro(true);
      library.notify('已切换为睡眠暂停，番茄专注计时已自动停止');
    }
  });

  function handleVisibility() {
    if (!document.hidden) tickPomodoro();
  }
  document.addEventListener('visibilitychange', handleVisibility);

  onScopeDispose(() => {
    player.setRepeatBoundary();
    ambientRevision++;
    cancelAnimationFrame(abPollFrame);
    clearGapTimer();
    clearPomodoroTimer();
    document.removeEventListener('visibilitychange', handleVisibility);
    engine.dispose();
  });

  return {
    panelOpen, activeTab, quickNoteCaptureRevision, hasActiveTool,
    openPanel, closePanel, togglePanel, openQuickNote,
    pointA, pointB, abReady, abActive, abSuspended, abLoopLimit, abGapSeconds, abLoopCount, abWaitingGap,
    setPointA, setPointB, resetAb, resumeAb, setAbLoopLimit, setAbGapSeconds,
    ambientSupported, ambientScene, ambientEnabled, ambientPlaying, ambientVolume, followMainAudio,
    toggleAmbient, selectAmbientScene, setAmbientVolume, setFollowMainAudio,
    focusMinutes, breakMinutes, pauseAudioOnFocusEnd, pomodoroPhase, pomodoroEndsAt, pomodoroRemainingSeconds, pomodoroPrompt,
    startPomodoro, stopPomodoro, setFocusDurations, dismissPomodoroPrompt,
  };
});
