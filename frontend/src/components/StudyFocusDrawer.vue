<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import AppIcon from './AppIcon.vue';
import OverlayBackdrop from './OverlayBackdrop.vue';
import PlayerSlider from './PlayerSlider.vue';
import StudyLesson from './StudyLesson.vue';
import { studyEnabled } from '../config';
import { useStudySync } from '../stores/studySync';
import { useStudyFocusStore, type AbGapSeconds, type AbLoopLimit, type StudyFocusTab } from '../stores/studyFocus';
import { usePlayerStore } from '../stores/player';
import { useBookmarksStore, bookmarkNoteLimit, type ListeningBookmark } from '../stores/bookmarks';
import { useLibraryStore } from '../stores/library';
import { useAuthStore } from '../stores/auth';
import { useOverlay } from '../composables/useOverlay';
import { useSwipeDismiss } from '../composables/useSwipeDismiss';
import { usePublishedTranscript } from '../composables/usePublishedTranscript';
import { ambientScenePresets } from '../utils/ambientAudio';
import { formatTime } from '../utils/storage';
import type { BookmarkTitleLookup } from '../utils/bookmarkExport';

const focus = useStudyFocusStore();
// 登录后即可核对本机队列，无需重新打开练习抽屉。
if (studyEnabled) useStudySync();
const player = usePlayerStore();
const bookmarks = useBookmarksStore();
const library = useLibraryStore();
const auth = useAuthStore();
const router = useRouter();

const fullscreen = ref(document.fullscreenElement);
function updateFullscreen() { fullscreen.value = document.fullscreenElement; }
document.addEventListener('fullscreenchange', updateFullscreen);
onBeforeUnmount(() => document.removeEventListener('fullscreenchange', updateFullscreen));
const panel = ref<HTMLElement>();
const bodyEl = ref<HTMLElement>();
const closeBtn = ref<HTMLButtonElement>();
const noteInput = ref<HTMLTextAreaElement>();

const overlay = useOverlay({
  open: () => focus.panelOpen,
  close: focus.closePanel,
  panel: () => panel.value,
  initialFocus: () => closeBtn.value,
  modal: 'mobile',
  dismissOutside: true,
});

const swipe = useSwipeDismiss({
  enabled: () => focus.panelOpen && overlay.top.value,
  onDismiss: focus.closePanel,
  scrollEl: () => bodyEl.value,
  handleSelector: '.focus-drag-handle, .focus-header',
});

const tabs: { id: StudyFocusTab; label: string; icon: string }[] = [
  { id: 'ab', label: 'AB 复读', icon: 'Repeat' },
  { id: 'ambient', label: '声景专注', icon: 'Waves' },
  { id: 'notes', label: '快速笔记', icon: 'FileText' },
];
if (studyEnabled) tabs.unshift({ id: 'study', label: '逐句练习', icon: 'BookOpen' });

// --- AB helpers ---
const hasPlayableTrack = computed(() => Boolean(player.chapter && player.duration > 0 && !player.loading));
const loopLimits: { value: AbLoopLimit; label: string }[] = [
  { value: 0, label: '无限循环' },
  { value: 3, label: '3 次' },
  { value: 5, label: '5 次' },
];
const gapOptions: { value: AbGapSeconds; label: string }[] = [
  { value: 0, label: '无停顿' },
  { value: 1, label: '停顿 1 秒' },
  { value: 2, label: '停顿 2 秒' },
];
const abStatusText = computed(() => {
  if (focus.abWaitingGap) return `句间停顿中（${focus.abGapSeconds}s）…`;
  if (focus.abActive) {
    const count = focus.abLoopLimit > 0 ? ` · 已循环 ${focus.abLoopCount}/${focus.abLoopLimit} 次` : focus.abLoopCount > 0 ? ` · 已循环 ${focus.abLoopCount} 次` : '';
    return `复读生效中${count}`;
  }
  if (focus.abReady && focus.abSuspended) return '已挂起（保留 A/B 标记，可一键恢复）';
  if (focus.pointA !== null && focus.pointB === null) return '已设 A 点，继续播放后设置 B 点即可开始';
  return '选择起止点，反复精听或跟读片段';
});

// --- Pomodoro helpers ---
const customFocus = ref(String(focus.focusMinutes));
const customBreak = ref(String(focus.breakMinutes));
watch(() => focus.focusMinutes, value => { customFocus.value = String(value); });
watch(() => focus.breakMinutes, value => { customBreak.value = String(value); });

function applyPomodoroPreset(f: number, b: number) {
  focus.setFocusDurations(f, b);
}
function applyCustomDurations() {
  const f = Number(customFocus.value);
  const b = Number(customBreak.value);
  if (!Number.isInteger(f) || f < 1 || f > 120 || !Number.isInteger(b) || b < 1 || b > 60) {
    library.notify('专注时长需 1～120 分钟，休息时长需 1～60 分钟');
    return;
  }
  focus.setFocusDurations(f, b);
  library.notify(`已更新番茄时长：专注 ${f} 分钟 / 休息 ${b} 分钟`);
}
const pomodoroDisplay = computed(() => {
  const total = focus.pomodoroPhase === 'idle' ? focus.focusMinutes * 60 : focus.pomodoroRemainingSeconds;
  const mins = Math.floor(total / 60).toString().padStart(2, '0');
  const secs = (total % 60).toString().padStart(2, '0');
  return `${mins}:${secs}`;
});
const formatPercent = (v: number) => `${Math.round(v * 100)}%`;

// --- Quick Notes & Transcript Quote ---
const noteText = ref('');
const capturedTime = ref<number | null>(null);
const noteRevision = ref(0);
const noteStatus = ref('');
const noteScope = ref<'track' | 'album'>('track');

const activeTrackId = computed(() => {
  if (!focus.panelOpen || focus.activeTab !== 'notes' || !player.chapter || player.album?.demo) return 0;
  const id = Number(player.chapter.id);
  return Number.isSafeInteger(id) && id > 0 ? id : 0;
});
const { transcript } = usePublishedTranscript(activeTrackId, () => auth.token);
const cues = computed(() => transcript.value?.trackId === activeTrackId.value && transcript.value.available !== false ? transcript.value.cues || [] : []);

const activeCueText = computed(() => {
  if (!cues.value.length) return '';
  const targetMs = Math.round((capturedTime.value ?? player.readPosition()) * 1000);
  return cues.value.find(cue => cue.startMs <= targetMs && targetMs < cue.endMs)?.text.trim() || '';
});

function captureNow(shouldFocus = true) {
  noteStatus.value = '';
  if (!player.album || !player.chapter) {
    capturedTime.value = null;
    noteStatus.value = '请先播放一段声音，再记录时间戳笔记。';
    return;
  }
  const pos = player.captureBookmarkPosition(player.album.id, player.chapter.id);
  capturedTime.value = pos;
  if (pos === null) { noteStatus.value = '请等待当前声音加载完成后再捕获时间。'; return; }
  noteRevision.value = bookmarks.revision;
  if (shouldFocus) {
    void nextTick(() => noteInput.value?.focus({ preventScroll: true }));
  }
}

watch(() => focus.quickNoteCaptureRevision, () => {
  if (focus.panelOpen && focus.activeTab === 'notes') captureNow(true);
});
watch([() => focus.panelOpen, () => focus.activeTab], ([open, tab]) => {
  if (open && tab === 'notes' && capturedTime.value === null && player.chapter) {
    captureNow(false);
  }
});
watch(() => `${player.album?.id ?? ''}:${player.chapter?.id ?? ''}`, () => {
  capturedTime.value = null;
  noteStatus.value = '';
});

watch([() => bookmarks.owner, () => auth.sessionRevision], () => {
  noteText.value = '';
  capturedTime.value = null;
  noteStatus.value = '';
}, { flush: 'sync' });

function insertCueQuote() {
  const quote = activeCueText.value;
  if (!quote) {
    noteStatus.value = '当前声音暂无可引用的已发布字幕。';
    return;
  }
  const prefix = `> ${quote}\n`;
  const next = noteText.value.trim() ? `${prefix}${noteText.value}` : prefix;
  if (next.length > bookmarkNoteLimit) { noteStatus.value = '引用后超出笔记字数上限，请先精简内容。'; return; }
  noteText.value = next;
  noteStatus.value = '已引用当前字幕句。';
  void nextTick(() => noteInput.value?.focus({ preventScroll: true }));
}

function saveQuickNote() {
  if (!player.album || !player.chapter) {
    noteStatus.value = '请先播放一段声音。';
    return;
  }
  if (!bookmarks.writable) {
    noteStatus.value = '当前身份未就绪或本地存储不可用。';
    return;
  }
  if (capturedTime.value === null) captureNow(false);
  const pos = capturedTime.value;
  if (pos === null) return;
  const saved = bookmarks.add(player.album.id, player.chapter.id, pos, noteText.value, noteRevision.value);
  if (saved) {
    noteText.value = '';
    capturedTime.value = null;
    noteStatus.value = `已保存 ${formatTime(pos)} 的笔记。`;
  } else {
    noteStatus.value = '保存未完成，请刷新时间后重试。';
  }
}

const trackNotes = computed(() => {
  if (!player.album || !player.chapter) return [];
  return bookmarks.records
    .filter(item => String(item.albumId) === String(player.album!.id) && String(item.trackId) === String(player.chapter!.id))
    .sort((a, b) => a.positionSeconds - b.positionSeconds || a.createdAt - b.createdAt);
});

const albumNotes = computed(() => {
  if (!player.album) return [];
  return bookmarks.records
    .filter(item => String(item.albumId) === String(player.album!.id))
    .sort((a, b) => String(a.trackId).localeCompare(String(b.trackId), 'zh-CN', { numeric: true }) || a.positionSeconds - b.positionSeconds);
});

const displayedNotes = computed(() => (noteScope.value === 'album' ? albumNotes.value : trackNotes.value));

function buildLookup(): BookmarkTitleLookup {
  const albumTitles: Record<string, string> = {};
  const trackTitles: Record<string, string> = {};
  if (player.album) albumTitles[String(player.album.id)] = player.album.title;
  for (const ch of player.chapters) trackTitles[String(ch.id)] = ch.title;
  if (player.chapter) trackTitles[String(player.chapter.id)] = player.chapter.title;
  for (const item of library.saved) albumTitles[String(item.id)] = item.title;
  for (const item of library.history) {
    albumTitles[String(item.album.id)] = item.album.title;
    trackTitles[String(item.chapter.id)] = item.chapter.title;
  }
  return { albumTitles, trackTitles };
}

function noteTrackLabel(item: ListeningBookmark) {
  const matched = player.chapters.find(ch => String(ch.id) === String(item.trackId));
  if (matched) return matched.title;
  const fromHistory = library.history.find(h => String(h.chapter.id) === String(item.trackId));
  return fromHistory?.chapter.title || `声音 #${item.trackId}`;
}

async function jumpToNote(item: ListeningBookmark) {
  if (player.album && player.chapter && String(player.album.id) === String(item.albumId) && String(player.chapter.id) === String(item.trackId)) {
    player.seek(item.positionSeconds);
    if (!player.playing && !player.loading) await player.toggle();
    return;
  }
  const inQueue = player.chapters.findIndex(ch => String(ch.id) === String(item.trackId));
  if (inQueue >= 0 && player.album) {
    const nextChapters = player.chapters.map((ch, idx) => (idx === inQueue ? { ...ch, resumePosition: item.positionSeconds } : ch));
    await player.playAlbum(player.album, nextChapters, inQueue);
    return;
  }
  void router.push(`/track/${encodeURIComponent(String(item.trackId))}`);
}

async function copyMarkdown() {
  const subset = displayedNotes.value;
  const md = bookmarks.formatMarkdown(buildLookup(), subset);
  if (!md) { library.notify('暂无可复制的笔记'); return; }
  try {
    await navigator.clipboard.writeText(md);
    library.notify('已复制 Markdown 听书笔记');
  } catch {
    library.notify('复制失败，可改为导出 Markdown 文件', { kind: 'error' });
  }
}

function exportMarkdown() {
  const subset = displayedNotes.value;
  if (!bookmarks.exportMarkdown(buildLookup(), subset)) {
    library.notify('Markdown 导出失败，请检查浏览器下载权限', { kind: 'error' });
  } else {
    library.notify('已导出 Markdown 听书笔记');
  }
}
</script>

<template>
  <Teleport :to="fullscreen?.matches('.imm-overlay') ? fullscreen : 'body'">
    <OverlayBackdrop :visible="focus.panelOpen && overlay.modal.value && overlay.blocking.value" :layer="overlay.layer.value" />
    <Transition name="focus-drawer">
      <div v-if="focus.panelOpen" class="focus-stage" :style="overlay.style.value">
        <aside
          id="study-focus-panel"
          ref="panel"
          class="focus-panel"
          :class="{ 'is-dragging': swipe.dragging.value }"
          :style="swipe.dragStyle.value"
          role="dialog"
          :aria-modal="overlay.modal.value || undefined"
          aria-label="精听与专注工具"
          v-on="swipe.handlers"
        >
          <div class="focus-drag-handle" aria-hidden="true"><span></span></div>
          <header class="focus-header">
            <div>
              <span class="eyebrow">STUDY & FOCUS</span>
              <h2>精听与专注</h2>
            </div>
            <button ref="closeBtn" type="button" class="icon-button" aria-label="关闭精听与专注面板" @click="focus.closePanel">
              <AppIcon name="X" :size="18" />
            </button>
          </header>

          <nav class="focus-tabs" :class="{ 'with-study': studyEnabled }" role="tablist" aria-label="精听工具分区">
            <button
              v-for="tab in tabs"
              :key="tab.id"
              type="button"
              role="tab"
              :aria-selected="focus.activeTab === tab.id"
              :class="{ active: focus.activeTab === tab.id }"
              @click="focus.activeTab = tab.id"
            >
              <AppIcon :name="tab.icon" :size="14" />
              <span>{{ tab.label }}</span>
              <i v-if="(tab.id === 'ab' && focus.abActive) || (tab.id === 'ambient' && (focus.ambientEnabled || focus.pomodoroPhase !== 'idle'))" class="tab-dot" aria-hidden="true" />
            </button>
          </nav>

          <div ref="bodyEl" class="focus-body">
            <!-- TAB 1: AB Repeat -->
            <StudyLesson v-if="studyEnabled && focus.activeTab === 'study'" />
            <section v-else-if="focus.activeTab === 'ab'" class="focus-section" aria-label="AB 区间复读">
              <div class="ab-readout">
                <div class="ab-point" :class="{ 'is-set': focus.pointA !== null }">
                  <span>A 点</span>
                  <strong>{{ focus.pointA !== null ? formatTime(focus.pointA) : '--:--' }}</strong>
                </div>
                <span class="ab-dash" aria-hidden="true">—</span>
                <div class="ab-point" :class="{ 'is-set': focus.pointB !== null }">
                  <span>B 点</span>
                  <strong>{{ focus.pointB !== null ? formatTime(focus.pointB) : '--:--' }}</strong>
                </div>
              </div>
              <p class="focus-hint" role="status">{{ abStatusText }}</p>

              <div class="ab-actions">
                <button type="button" class="focus-btn primary" :disabled="!hasPlayableTrack" @click="focus.setPointA()">设为 A 点 <kbd>[</kbd></button>
                <button type="button" class="focus-btn primary" :disabled="!hasPlayableTrack" @click="focus.setPointB()">设为 B 点 <kbd>]</kbd></button>
                <button v-if="focus.abReady && focus.abSuspended" type="button" class="focus-btn" @click="focus.resumeAb()">恢复复读</button>
                <button type="button" class="focus-btn" :disabled="focus.pointA === null && focus.pointB === null" @click="focus.resetAb()">清除 <kbd>\</kbd></button>
              </div>

              <div class="focus-group">
                <span class="group-label">循环次数</span>
                <div class="chip-row" role="group" aria-label="循环次数">
                  <button
                    v-for="opt in loopLimits"
                    :key="opt.value"
                    type="button"
                    class="chip-btn"
                    :aria-pressed="focus.abLoopLimit === opt.value"
                    @click="focus.setAbLoopLimit(opt.value)"
                  >{{ opt.label }}</button>
                </div>
              </div>

              <div class="focus-group">
                <span class="group-label">句间跟读停顿</span>
                <div class="chip-row" role="group" aria-label="句间跟读停顿">
                  <button
                    v-for="opt in gapOptions"
                    :key="opt.value"
                    type="button"
                    class="chip-btn"
                    :aria-pressed="focus.abGapSeconds === opt.value"
                    @click="focus.setAbGapSeconds(opt.value)"
                  >{{ opt.label }}</button>
                </div>
              </div>
              <small class="focus-footnote">手动拖出 AB 区间会自动挂起复读；切换章节时自动清空，避免跨章残留。</small>
            </section>

            <!-- TAB 2: Ambient Mixer & Pomodoro -->
            <section v-else-if="focus.activeTab === 'ambient'" class="focus-section" aria-label="声景混音与番茄专注">
              <div class="focus-card">
                <div class="focus-card-head">
                  <div>
                    <strong>背景声景混音</strong>
                    <small>{{ focus.ambientPlaying ? '环境声混音播放中' : focus.ambientEnabled ? '等待主音频播放后淡入' : 'Web Audio 实时合成，零外链' }}</small>
                  </div>
                  <button
                    type="button"
                    class="focus-btn"
                    :class="{ primary: focus.ambientEnabled }"
                    :disabled="!focus.ambientSupported"
                    :aria-pressed="focus.ambientEnabled"
                    @click="focus.toggleAmbient()"
                  >{{ focus.ambientEnabled ? '关闭' : '开启' }}</button>
                </div>

                <div class="scene-grid" role="group" aria-label="选择环境声景">
                  <button
                    v-for="scene in ambientScenePresets"
                    :key="scene.id"
                    type="button"
                    class="scene-card"
                    :class="{ selected: focus.ambientScene === scene.id }"
                    :aria-pressed="focus.ambientScene === scene.id"
                    @click="focus.selectAmbientScene(scene.id)"
                  >
                    <strong>{{ scene.name }}</strong>
                    <span>{{ scene.description }}</span>
                  </button>
                </div>

                <div class="mixer-volume">
                  <AppIcon :name="focus.ambientEnabled ? 'Volume2' : 'VolumeX'" :size="15" />
                  <span>环境音量</span>
                  <PlayerSlider
                    label="环境声景音量"
                    :value="focus.ambientVolume"
                    :max="1"
                    :step="0.01"
                    :format-value="formatPercent"
                    commit-on-input
                    @commit="focus.setAmbientVolume"
                  />
                  <small>{{ formatPercent(focus.ambientVolume) }}</small>
                </div>

                <label class="focus-toggle">
                  <input type="checkbox" :checked="focus.followMainAudio" @change="focus.setFollowMainAudio(($event.target as HTMLInputElement).checked)" />
                  <span>随主音频暂停/恢复（300ms 平滑淡入淡出）</span>
                </label>
              </div>

              <div class="focus-card">
                <div class="focus-card-head">
                  <div>
                    <strong>番茄专注计时</strong>
                    <small>{{ focus.pomodoroPhase === 'focus' ? '专注进行中' : focus.pomodoroPhase === 'break' ? '休息倒计时' : '与睡眠定时互斥' }}</small>
                  </div>
                  <span class="pomodoro-clock" :class="{ active: focus.pomodoroPhase !== 'idle' }">{{ pomodoroDisplay }}</span>
                </div>

                <div v-if="focus.pomodoroPrompt" class="pomodoro-banner" role="status">
                  <p>{{ focus.pomodoroPrompt }}</p>
                  <div>
                    <button type="button" class="focus-btn primary" @click="focus.startPomodoro('break')">开始休息</button>
                    <button type="button" class="focus-btn" @click="focus.dismissPomodoroPrompt()">继续收听</button>
                  </div>
                </div>

                <div class="chip-row">
                  <button type="button" class="chip-btn" :aria-pressed="focus.focusMinutes === 25 && focus.breakMinutes === 5" @click="applyPomodoroPreset(25, 5)">25 / 5 分</button>
                  <button type="button" class="chip-btn" :aria-pressed="focus.focusMinutes === 45 && focus.breakMinutes === 10" @click="applyPomodoroPreset(45, 10)">45 / 10 分</button>
                </div>

                <form class="pomodoro-custom" @submit.prevent="applyCustomDurations">
                  <label>专注<input v-model="customFocus" type="number" min="1" max="120" inputmode="numeric" />分</label>
                  <label>休息<input v-model="customBreak" type="number" min="1" max="60" inputmode="numeric" />分</label>
                  <button type="submit" class="focus-btn">应用</button>
                </form>

                <label class="focus-toggle">
                  <input v-model="focus.pauseAudioOnFocusEnd" type="checkbox" />
                  <span>专注结束时自动暂停主音频</span>
                </label>

                <div class="ab-actions">
                  <button v-if="focus.pomodoroPhase === 'idle'" type="button" class="focus-btn primary" @click="focus.startPomodoro('focus')">
                    <AppIcon name="Timer" :size="14" />开始专注
                  </button>
                  <template v-else>
                    <button type="button" class="focus-btn" @click="focus.startPomodoro(focus.pomodoroPhase === 'focus' ? 'break' : 'focus')">切换为{{ focus.pomodoroPhase === 'focus' ? '休息' : '专注' }}</button>
                    <button type="button" class="focus-btn" @click="focus.stopPomodoro()">结束计时</button>
                  </template>
                </div>
              </div>
            </section>

            <!-- TAB 3: Quick Notes -->
            <section v-else class="focus-section" aria-label="快速听书笔记">
              <div class="focus-card">
                <div class="focus-card-head">
                  <div>
                    <strong>时间戳速记 <kbd>Alt+N</kbd></strong>
                    <small v-if="player.chapter">{{ player.chapter.title }} · {{ formatTime(capturedTime ?? player.readPosition()) }}</small>
                    <small v-else>播放声音后即可记录当前时间点</small>
                  </div>
                  <button type="button" class="focus-btn" :disabled="!player.chapter" @click="captureNow(true)">刷新时间</button>
                </div>

                <textarea
                  ref="noteInput"
                  v-model="noteText"
                  class="note-textarea"
                  rows="3"
                  :maxlength="bookmarkNoteLimit"
                  placeholder="记录此刻摘录或想法（支持引用当前字幕句）"
                />

                <div class="note-bar">
                  <button type="button" class="focus-btn" :disabled="!activeCueText" :title="activeCueText ? '引用当前播放位置的字幕句' : '当前声音暂无可用字幕'" @click="insertCueQuote">
                    <AppIcon name="Quote" :size="13" />引用字幕句
                  </button>
                  <small>{{ noteText.length }}/{{ bookmarkNoteLimit }}</small>
                  <button type="button" class="focus-btn primary" :disabled="!player.chapter || !bookmarks.writable" @click="saveQuickNote">保存笔记</button>
                </div>
                <p v-if="noteStatus" class="focus-hint" role="status">{{ noteStatus }}</p>
              </div>

              <div class="notes-header">
                <div class="chip-row">
                  <button type="button" class="chip-btn" :aria-pressed="noteScope === 'track'" @click="noteScope = 'track'">本章 ({{ trackNotes.length }})</button>
                  <button type="button" class="chip-btn" :aria-pressed="noteScope === 'album'" @click="noteScope = 'album'">本专辑 ({{ albumNotes.length }})</button>
                </div>
                <div class="notes-export">
                  <button type="button" class="icon-button" title="复制 Markdown 笔记" aria-label="复制 Markdown 笔记" :disabled="!displayedNotes.length" @click="copyMarkdown"><AppIcon name="Copy" :size="15" /></button>
                  <button type="button" class="icon-button" title="导出 Markdown 文件" aria-label="导出 Markdown 文件" :disabled="!displayedNotes.length" @click="exportMarkdown"><AppIcon name="Download" :size="15" /></button>
                </div>
              </div>

              <ul v-if="displayedNotes.length" class="note-list">
                <li v-for="item in displayedNotes" :key="item.id">
                  <button type="button" class="note-jump" @click="jumpToNote(item)">
                    <AppIcon name="Play" :size="12" />{{ formatTime(item.positionSeconds) }}
                  </button>
                  <div class="note-content">
                    <small v-if="noteScope === 'album'">{{ noteTrackLabel(item) }}</small>
                    <p>{{ item.note || '（仅时间书签）' }}</p>
                  </div>
                </li>
              </ul>
              <p v-else class="focus-hint">{{ player.album ? '当前范围还没有笔记，点上方即可快速记一条。' : '开始播放任意声音即可管理听书笔记。' }}</p>
            </section>
          </div>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.focus-stage{position:fixed;right:12px;bottom:calc(var(--player) + 12px);width:min(388px,calc(100vw - 24px));max-height:min(620px,calc(100dvh - var(--player) - 96px));display:flex;pointer-events:none}
.focus-panel{width:100%;max-height:100%;display:flex;flex-direction:column;overflow:hidden;border-radius:var(--radius-lg);border:1px solid var(--border-strong);background:color-mix(in srgb,var(--surface-overlay) 94%,transparent);backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);box-shadow:var(--shadow-overlay);pointer-events:auto;transition:transform 220ms var(--ease-out-expo)}
.focus-panel.is-dragging{transition:none}
.focus-drag-handle{display:none;justify-content:center;padding:8px 0 2px;cursor:grab;touch-action:none}
.focus-drag-handle span{width:36px;height:4px;border-radius:999px;background:var(--border-strong)}
.focus-header{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:16px 18px 10px}
.focus-header h2{font-size:18px;font-weight:750;margin-top:2px}
.focus-tabs{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:6px;padding:0 16px 12px;border-bottom:1px solid var(--line)}
.focus-tabs.with-study{grid-template-columns:repeat(2,minmax(0,1fr))}
.focus-tabs.with-study button{min-height:42px}
.focus-tabs button{position:relative;display:inline-flex;align-items:center;justify-content:center;gap:6px;min-height:36px;padding:6px 8px;border-radius:var(--radius-pill);background:var(--surface-elevated);color:var(--muted);font-size:12px;font-weight:600;transition:background-color var(--dur-fast),color var(--dur-fast)}
.focus-tabs button.active{background:var(--selected-bg);color:var(--selected-text)}
.tab-dot{position:absolute;top:6px;right:8px;width:6px;height:6px;border-radius:50%;background:var(--primary)}
.focus-body{flex:1;min-height:0;overflow-y:auto;overscroll-behavior:contain;padding:14px 16px 18px}
.focus-section{display:grid;gap:14px}
.ab-readout{display:flex;align-items:center;justify-content:center;gap:12px;padding:14px;border-radius:var(--radius-md);background:var(--surface-elevated);border:1px solid var(--line)}
.ab-point{flex:1;display:grid;gap:4px;text-align:center;padding:8px;border-radius:var(--radius-sm);background:var(--surface-base);border:1px solid transparent}
.ab-point.is-set{border-color:var(--accent-line);background:var(--accent-soft)}
.ab-point span{font-size:11px;color:var(--muted)}
.ab-point strong{font-size:20px;font-weight:750;font-variant-numeric:tabular-nums}
.ab-dash{color:var(--muted);font-weight:700}
.ab-actions{display:flex;flex-wrap:wrap;gap:8px}
.focus-btn{display:inline-flex;align-items:center;justify-content:center;gap:6px;min-height:36px;padding:6px 12px;border-radius:var(--radius-pill);border:1px solid var(--border-strong);background:var(--surface-elevated);color:var(--text);font-size:12px;font-weight:600;transition:background-color var(--dur-fast),border-color var(--dur-fast),transform var(--motion-press)}
.focus-btn:hover:not(:disabled){background:var(--surface-hover);border-color:var(--border-interactive)}
.focus-btn.primary{background:var(--primary);border-color:transparent;color:var(--on-primary)}
.focus-btn.primary:hover:not(:disabled){background:var(--primary-hover)}
.focus-btn:disabled{opacity:.42;cursor:not-allowed}
.focus-btn kbd{font-size:10px;opacity:.75;padding:1px 4px;border-radius:4px;background:rgba(0,0,0,.18)}
.focus-group{display:grid;gap:8px}
.group-label{font-size:11px;color:var(--muted);font-weight:600}
.chip-row{display:flex;flex-wrap:wrap;gap:6px}
.chip-btn{min-height:32px;padding:4px 11px;border-radius:var(--radius-pill);background:var(--surface-elevated);border:1px solid var(--line);color:var(--muted);font-size:11px;font-weight:600}
.chip-btn[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text);border-color:transparent}
.focus-hint{font-size:12px;color:var(--muted);line-height:1.6}
.focus-footnote{font-size:11px;color:var(--subdued);line-height:1.6}
.focus-card{display:grid;gap:12px;padding:14px;border-radius:var(--radius-md);background:var(--surface-elevated);border:1px solid var(--line)}
.focus-card-head{display:flex;align-items:center;justify-content:space-between;gap:10px}
.focus-card-head strong{display:block;font-size:13px}
.focus-card-head small{display:block;font-size:11px;color:var(--muted);margin-top:2px}
.scene-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}
.scene-card{display:grid;gap:4px;padding:10px;border-radius:var(--radius-sm);border:1px solid var(--line);background:var(--surface-base);text-align:left;transition:border-color var(--dur-fast),background-color var(--dur-fast)}
.scene-card.selected{border-color:var(--accent-line);background:var(--accent-soft)}
.scene-card strong{font-size:12px;color:var(--text)}
.scene-card span{font-size:10px;color:var(--muted);line-height:1.45}
.mixer-volume{display:flex;align-items:center;gap:8px;font-size:11px;color:var(--muted)}
.mixer-volume :deep(.player-slider){flex:1}
.mixer-volume small{min-width:34px;text-align:right;font-variant-numeric:tabular-nums}
.focus-toggle{display:flex;align-items:center;gap:8px;font-size:12px;color:var(--muted);cursor:pointer}
.focus-toggle input{accent-color:var(--primary);width:15px;height:15px;flex-shrink:0}
.pomodoro-clock{font-size:22px;font-weight:800;font-variant-numeric:tabular-nums;color:var(--muted)}
.pomodoro-clock.active{color:var(--primary)}
.pomodoro-banner{display:grid;gap:8px;padding:10px;border-radius:var(--radius-sm);background:var(--accent-soft);border:1px solid var(--accent-line);font-size:12px}
.pomodoro-banner>div{display:flex;gap:8px;flex-wrap:wrap}
.pomodoro-custom{display:flex;align-items:center;gap:8px;flex-wrap:wrap;font-size:12px;color:var(--muted)}
.pomodoro-custom label{display:inline-flex;align-items:center;gap:5px}
.pomodoro-custom input{width:54px;padding:5px 7px;border-radius:var(--radius-xs);border:1px solid var(--border-strong);background:var(--surface-base);color:var(--text);text-align:center}
.note-textarea{width:100%;box-sizing:border-box;resize:vertical;min-height:76px;padding:10px;border-radius:var(--radius-sm);border:1px solid var(--border-strong);background:var(--surface-base);color:var(--text);font:inherit;font-size:13px;line-height:1.55}
.note-bar{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
.note-bar small{margin-right:auto;font-size:11px;color:var(--muted)}
.notes-header{display:flex;align-items:center;justify-content:space-between;gap:8px}
.notes-export{display:flex;align-items:center;gap:4px}
.note-list{list-style:none;margin:0;padding:0;display:grid;gap:8px}
.note-list li{display:flex;align-items:flex-start;gap:10px;padding:10px;border-radius:var(--radius-sm);background:var(--surface-elevated);border:1px solid var(--line)}
.note-jump{flex-shrink:0;display:inline-flex;align-items:center;gap:4px;padding:4px 8px;border-radius:var(--radius-pill);background:var(--surface-base);border:1px solid var(--line);font-size:11px;font-variant-numeric:tabular-nums;color:var(--primary)}
.note-content{min-width:0;flex:1}
.note-content small{display:block;font-size:10px;color:var(--muted);margin-bottom:3px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.note-content p{font-size:12px;line-height:1.55;white-space:pre-wrap;overflow-wrap:anywhere}

.focus-drawer-enter-active,.focus-drawer-leave-active{transition:opacity 220ms var(--ease-out-expo),transform 220ms var(--ease-out-expo)}
.focus-drawer-enter-from,.focus-drawer-leave-to{opacity:0;transform:translate3d(0,14px,0) scale(.98)}

@media(max-width:720px){
  .focus-stage{left:8px;right:8px;bottom:calc(68px + env(safe-area-inset-bottom));width:auto;max-height:min(76dvh,calc(100dvh - 96px))}
  .focus-drag-handle{display:flex}
  .focus-panel{border-radius:16px}
  .focus-btn,.chip-btn{min-height:40px}
  .focus-drawer-enter-from,.focus-drawer-leave-to{opacity:0;transform:translate3d(0,100%,0)}
}
@media(prefers-reduced-motion:reduce){
  .focus-drawer-enter-active,.focus-drawer-leave-active,.focus-panel{transition:none}
}
</style>
