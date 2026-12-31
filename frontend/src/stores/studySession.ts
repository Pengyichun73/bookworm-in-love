import { computed, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import { transcriptsService, type TranscriptCue } from '../api/transcripts';
import { failureDetail, messages, type Action, type Context, type Mode, type Position, type Progress, type Review, type Snapshot } from '../api/study';
import { studyStatistics } from '../config';
import { transcriptPublicationVersion } from '../composables/useTranscriptSidebar';
import { compare, type Comparison } from '../utils/studyScoring';
import { useStudySync } from './studySync';
import { useAuthStore } from './auth';
import { usePlayerStore } from './player';
import { useStudyFocusStore } from './studyFocus';

export const modes: Record<Mode, string> = { LISTENING: '逐句', DICTATION: '听写', REPEAT: '复读', REVIEW: '复习' };
const initial = (mode: Mode): Position => ({
  mode, cueIndex: 0, startIndex: 0, endIndex: 0, completedRanges: [], status: 'IN_PROGRESS',
  version: 0, repeatCount: 3, intervalMs: 0, completedRepeats: 0,
});
export const useStudySession = defineStore('studySession', () => {
  const auth = useAuthStore(), player = usePlayerStore(), focus = useStudyFocusStore(), sync = useStudySync();
  const track = computed(() => player.album?.demo ? 0 : Number(player.chapter?.id) || 0);
  const cues = ref<TranscriptCue[]>([]);
  const revision = ref(0);
  const snapshot = ref<Snapshot>();
  const positions = ref<Partial<Record<Mode, Position>>>({});
  const mode = ref<Mode>('LISTENING');
  const current = computed(() => positions.value[mode.value] ?? initial(mode.value));
  const cue = computed(() => cues.value[current.value.cueIndex]);
  const ready = computed(() => !!cue.value && !!revision.value && (!auth.token || !!snapshot.value));
  const loading = ref(false), busy = ref(false), running = ref(false), rounds = ref(0);
  const error = ref(''), notice = ref(''), conflict = ref<Progress>();
  const draft = ref(''), revealed = ref(false), comparison = ref<Comparison>(), confirmedScore = ref<number>();
  const key = computed(() => [auth.sessionRevision, auth.profile?.id, track.value, transcriptPublicationVersion[track.value]].join('/'));
  let generation = 0, playId = 0;
  let loadController: AbortController | undefined;
  function resetAnswer() {
    draft.value = ''; revealed.value = false; comparison.value = undefined; confirmedScore.value = undefined;
  }
  function stop() {
    playId++; running.value = false;
    player.stopPractice();
  }
  function reset() {
    generation++; loadController?.abort(); stop(); resetAnswer();
    cues.value = []; revision.value = 0; positions.value = {}; snapshot.value = undefined;
    error.value = ''; notice.value = ''; conflict.value = undefined; rounds.value = 0;
    busy.value = false; loading.value = false;
  }
  function fail(e: unknown) {
    const detail = failureDetail(e);
    error.value = detail ? messages[detail.errorType] : e instanceof Error ? e.message : '操作失败，请稍后再试。';
    if (detail?.errorType === 'PROGRESS_CONFLICT') conflict.value = detail.latestProgress;
    if (detail && ['PLAYBACK_FORBIDDEN','TRANSCRIPT_CHANGED','TRACK_UNAVAILABLE','RECORDS_CLEARED'].includes(detail.errorType)) {
      stop(); cues.value = []; revision.value = 0; resetAnswer(); positions.value = {};
      if (detail.errorType === 'RECORDS_CLEARED') { sync.purge(track.value); snapshot.value = undefined; }
    }
  }
  async function load() {
    if (loading.value || busy.value) return;
    stop();
    const id = track.value;
    const version = ++generation;
    loadController?.abort();
    const controller = new AbortController(); loadController = controller;
    error.value = ''; notice.value = ''; conflict.value = undefined;
    if (!Number.isSafeInteger(id) || id <= 0) { error.value = '请先载入带有审核字幕的公开声音。'; return; }
    if (auth.token && !auth.isAuthenticated) { error.value = '请先确认登录状态。'; return; }
    loading.value = true;
    try {
      const state = auth.isAuthenticated ? await sync.client().snapshot(id) : undefined;
      if (generation !== version) return;
      snapshot.value = state;
      if (state && !state.availability.available) {
        throw new Error(state.availability.errorType ? messages[state.availability.errorType] : '这段声音暂不可练习。');
      }
      const { data } = await transcriptsService.published(id, controller.signal);
      if (generation !== version) return;
      if (Number(data.trackId) !== id || data.available !== true || !data.cues?.length || !data.revisionId ||
          (state && data.revisionId !== state.availability.currentRevisionId)) throw new Error('尚无匹配的审核字幕，请稍后重试。');
      if (data.revisionId !== revision.value) { positions.value = {}; resetAnswer(); }
      revision.value = data.revisionId;
      cues.value = data.cues;
      if (state) {
        const old = current.value.cueIndex;
        positions.value = Object.fromEntries(state.progress.filter(p => p.trackId === id && p.revisionId === data.revisionId).map(p => [p.mode,p]));
        if (old !== current.value.cueIndex) resetAnswer();
      }
      positions.value[mode.value] ??= initial(mode.value);
    } catch (e) {
      if (generation === version) { cues.value = []; resetAnswer(); fail(e); }
    } finally { if (generation === version) loading.value = false; }
  }
  function changeMode(next: Mode) {
    if (mode.value === next) return;
    stop(); resetAnswer(); rounds.value = 0; error.value = ''; notice.value = '';
    positions.value[next] ??= { ...initial(next), cueIndex: current.value.cueIndex, startIndex: current.value.cueIndex, endIndex: current.value.cueIndex };
    mode.value = next;
  }
  function context(): Context {
    const p = current.value;
    return { accountEpoch: snapshot.value!.accountEpoch, trackEpoch: snapshot.value!.trackEpoch,
      revisionId: revision.value, cueIndex: p.cueIndex, startIndex: p.startIndex, endIndex: p.endIndex, mode: mode.value };
  }
  function base() {
    const { accountEpoch, trackEpoch, revisionId, cueIndex } = context();
    return { requestId: crypto.randomUUID(), accountEpoch, trackEpoch, trackId: track.value, revisionId, cueIndex };
  }
  async function send(item: import('../api/study').Item) {
    if (busy.value || conflict.value) return false;
    const gen = generation;
    busy.value = true; error.value = ''; notice.value = '';
    try {
      const receipt = await sync.write(item);
      if (gen !== generation) return false;
      if (!receipt) { notice.value = '结果待核对，请在学习记录中查看。'; return false; }
      if (receipt.progress && receipt.progress.revisionId === revision.value && receipt.progress.trackId === track.value) {
        positions.value[receipt.progress.mode] = receipt.progress;
      }
      if (item.operation === 'ATTEMPT') confirmedScore.value = receipt.accuracy;
      notice.value = '已保存到当前账号。';
      return true;
    } catch (e) { if (gen === generation) fail(e); return false; }
    finally { if (gen === generation) busy.value = false; }
  }
  async function save(status: Position['status'] = 'PAUSED', confirmed = false, added = 0) {
    if (!ready.value || busy.value || conflict.value) return false;
    const p = current.value;
    if (!snapshot.value) {
      p.status = status;
      if (confirmed || status === 'COMPLETED') p.completedRanges.push({ startIndex: p.startIndex, endIndex: p.endIndex });
      p.completedRepeats += added; notice.value = '仅在本页保留本机练习进度。'; return true;
    }
    return send({ operation: 'PROGRESS', data: { ...base(), ...context(), version: p.version, status,
      repeatCount: p.repeatCount, intervalMs: p.intervalMs, completedRepeats: added, completedRanges: [], confirmed } });
  }
  function select(index: number) {
    if (!cues.value[index] || busy.value || conflict.value) return;
    stop(); resetAnswer(); rounds.value = 0;
    Object.assign(current.value, { cueIndex: index, startIndex: index, endIndex: index });
    void save();
  }
  async function play() {
    if (running.value) { stop(); return; }
    if (!ready.value || busy.value || conflict.value) return;
    if (focus.abReady || focus.abWaitingGap) { error.value = '请先在 AB 复读中清除选区，避免两个循环同时生效。'; return; }
    const token = ++playId;
    const p = current.value, repeat = mode.value === 'REPEAT';
    const first = repeat ? p.startIndex : p.cueIndex, last = repeat ? p.endIndex : p.cueIndex;
    if (!cues.value[first] || !cues.value[last] || last < first) return;
    p.cueIndex = first;
    const end = Math.max(...cues.value.slice(first, last + 1).map(c => c.endMs));
    running.value = true; rounds.value = 0; error.value = ''; notice.value = '';
    try {
      do {
        const marker = snapshot.value && studyStatistics ? context() : undefined;
        const complete = await player.playPractice(track.value, cues.value[first].startMs, end, marker);
        if (!complete || token !== playId) return;
        rounds.value++;
        if (!repeat) { if (mode.value === 'LISTENING') await save('COMPLETED', true); return; }
        const done = p.repeatCount !== -1 && rounds.value >= p.repeatCount;
        if (!await save(done ? 'COMPLETED' : 'IN_PROGRESS', false, 1) || done || token !== playId) return;
        if (p.intervalMs) await new Promise(resolve => setTimeout(resolve, p.intervalMs));
      } while (token === playId);
    } catch (e) { if (token === playId) fail(e); }
    finally { if (token === playId) running.value = false; }
  }
  async function grade() {
    if (!ready.value || busy.value || comparison.value || conflict.value) return;
    try {
      const result = compare(cue.value.text, draft.value, revealed.value);
      comparison.value = result; revealed.value = true;
      if (!snapshot.value) { current.value.completedRanges.push({ startIndex: current.value.cueIndex, endIndex: current.value.cueIndex }); notice.value = '仅本机对照，未上传。'; return; }
      await send({ operation: 'ATTEMPT', data: { ...base(), mode: mode.value === 'REVIEW' ? 'REVIEW' : 'DICTATION', ...result.counts } });
    } catch (e) { fail(e); }
  }
  async function review(action: Action, item?: Review) {
    if (!snapshot.value || !ready.value || item && (!item.availability.available || item.revisionId !== revision.value || item.trackId !== track.value)) return;
    return send({ operation: 'REVIEW', data: { ...base(), cueIndex: item?.cueIndex ?? current.value.cueIndex, action } });
  }
  watch(() => sync.erasure, change => {
    if (!change || (change.trackId != null && change.trackId !== track.value)) return;
    reset();
    if (focus.panelOpen && focus.activeTab === 'study') void load();
  });
  watch(key, () => {
    reset(); mode.value = 'LISTENING';
    if (focus.panelOpen && focus.activeTab === 'study') void load();
  }, { flush: 'pre' });
  watch(() => focus.panelOpen && focus.activeTab === 'study', active => { if (!active) stop(); });
  return { track, revision, mode, current, cues, cue, snapshot, ready, busy, running, rounds, loading, error, notice, conflict,
    draft, revealed, comparison, confirmedScore, load, changeMode, select, stop, play, save, grade, review, reset, resetAnswer };
});
