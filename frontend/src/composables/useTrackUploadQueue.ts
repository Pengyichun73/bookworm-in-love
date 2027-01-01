import { computed, ref, watch } from 'vue';
import type { UploadInspectionResult } from '../utils/trackUploadInspection';

export type TrackUploadStatus = 'queued' | 'uploading' | 'uploaded' | 'saving' | 'saved' | 'failed' | 'review' | 'cancelled';

export interface TrackUploadInput {
  albumId: number;
  file: File;
  title: string;
  intro: string;
  isOpen: string;
  coverUrl?: string;
}

export interface UploadedTrack { trackId: number; albumId: number; trackTitle: string }
export type UploadResult =
  | { status: 'saved' | 'multiple'; mediaFileId: string; tracks: UploadedTrack[] }
  | { status: 'uploaded'; mediaFileId: string; ownerCredentialValid: boolean }
  | { status: 'unknown' | 'failed' };

export interface TrackUploadTask {
  requestId?: string;
  candidates?: UploadedTrack[];
  id: string;
  input: Omit<TrackUploadInput, 'file'> & { file?: File };
  fileName: string;
  fileSize: number;
  status: TrackUploadStatus;
  error: string;
  failedStage?: 'upload' | 'save';
  mediaFileId?: string;
  mediaUrl?: string;
  trackId?: number;
  attempts: number;
  controller?: AbortController;
  finishedAt?: number;
  inspection?: { state: 'checking' | 'done' | 'error'; result?: UploadInspectionResult; error?: string };
}

export interface TrackUploadRejection {
  name: string;
  reason: string;
}

export interface TrackUploadQueueOptions {
  lookup: (task: TrackUploadTask, signal: AbortSignal) => Promise<UploadResult>;
  upload: (file: File, signal: AbortSignal, requestId: string) => Promise<{ mediaFileId: string; mediaUrl?: string }>;
  save: (task: TrackUploadTask, signal: AbortSignal) => Promise<number>;
  onSaved?: (task: TrackUploadTask) => void;
  inspect?: (task: TrackUploadTask, signal: AbortSignal) => Promise<UploadInspectionResult>;
  concurrency?: number;
  maxTasks?: number;
}

export const TRACK_UPLOAD_STATUS_LABEL: Record<TrackUploadStatus, string> = {
  queued: '等待上传',
  uploading: '上传中',
  uploaded: '已上传',
  saving: '保存中',
  saved: '已保存',
  failed: '上传未确认',
  review: '结果待核对',
  cancelled: '已取消',
};

const AUDIO_PATTERN = /\.(mp3|m4a|wav|ogg|flac|aac)$/i;
const MAX_AUDIO_BYTES = 50 * 1024 * 1024;

export function validateAudioFile(file: File): string | null {
  if (!AUDIO_PATTERN.test(file.name)) return '请选择 MP3、M4A、WAV、OGG、FLAC 或 AAC 音频。';
  if (!file.size || file.size > MAX_AUDIO_BYTES) return '音频不能为空，且不能超过 50 MB。';
  return null;
}

function errorText(failure: unknown) {
  return failure instanceof Error ? failure.message : '未知错误';
}

export function useTrackUploadQueue(options: TrackUploadQueueOptions) {
  const concurrency = Math.min(2, Math.max(1, Math.floor(options.concurrency ?? 2)));
  const maxTasks = Math.max(1, Math.floor(options.maxTasks ?? 20));
  const tasks = ref<TrackUploadTask[]>([]);
  let journalKey = '';
  const journalError = ref('');
  const snapshots = computed(() => tasks.value.map(task => ({
    id: task.id, fileName: task.fileName, fileSize: task.fileSize, status: task.status,
    input: { albumId: task.input.albumId, title: task.input.title, intro: task.input.intro, isOpen: task.input.isOpen, coverUrl: task.input.coverUrl },
    requestId: task.requestId, attempts: task.attempts, trackId: task.trackId, mediaFileId: task.mediaFileId,
  })));
  watch(snapshots, records => {
    if (!journalKey) return;
    try { sessionStorage.setItem(journalKey, JSON.stringify(records)); journalError.value = ''; }
    catch { journalError.value = '浏览器未能保存任务记录，请在离开前记录媒体编号。'; }
  }, { flush: 'sync' });

  function restore(owner?: number | string) {
    reset();
    if (!owner) return;
    const key = `bookworm.upload-journal.v1:${owner}`;
    try {
      const records: typeof snapshots.value = JSON.parse(sessionStorage.getItem(key) || '[]');
      if (!Array.isArray(records) || records.length > maxTasks) throw new Error();
      tasks.value = records.map(record => {
        if (!record.input || !Number.isSafeInteger(record.input.albumId) || typeof record.id !== 'string' || typeof record.fileName !== 'string' || !Object.hasOwn(TRACK_UPLOAD_STATUS_LABEL, record.status)) throw new Error();
        const saved = record.status === 'saved' && !!record.trackId;
        const review = !!record.requestId || !!record.mediaFileId || ['uploading', 'saving', 'review'].includes(record.status);
        return { ...record, input: { ...record.input, file: undefined }, status: saved ? 'saved' : review ? 'review' : 'cancelled',
          error: saved ? '' : review ? '上次请求结果待核对，请先查询本人上传记录。' : record.mediaFileId ? '可复用已上传媒资继续保存。' : record.attempts ? '上次上传可能已产生媒资，请核对后再选择文件。' : '请选择原文件继续。' };
      });
      journalKey = key;
    } catch { journalError.value = '本标签页的上传记录无法读取，请先在本人作品中核对。'; }
  }
  let sequence = 0;
  let generation = 0;
  const scheduled = new Set<string>();
  let saveTail: Promise<void> = Promise.resolve();
  const checkingId = ref('');
  let inspectionController: AbortController | undefined;

  const activeCount = computed(() => tasks.value.filter(task => Boolean(task.controller)).length);
  const queuedCount = computed(() => tasks.value.filter(task => task.status === 'queued').length);
  const savedCount = computed(() => tasks.value.filter(task => task.status === 'saved').length);
  const attentionCount = computed(() => tasks.value.filter(task => task.status === 'failed' || task.status === 'review' || task.status === 'cancelled').length);
  const finishedCount = computed(() => tasks.value.filter(task => task.status === 'saved' || task.status === 'cancelled').length);
  const busy = computed(() => activeCount.value > 0);

  function nextId() {
    sequence += 1;
    return `upload-${Date.now()}-${sequence}`;
  }

  function pump() {
    while (activeCount.value < concurrency) {
      const next = tasks.value.find(task => task.status === 'queued' && scheduled.has(task.id));
      if (!next) return;
      scheduled.delete(next.id);
      void execute(next);
    }
  }

  async function execute(task: TrackUploadTask) {
    const version = generation;
    const controller = new AbortController();
    const current = () => version === generation && tasks.value.some(item => item.id === task.id);
    task.controller = controller;
    task.error = '';
    task.failedStage = undefined;
    task.attempts += 1;
    try {
      if (!task.mediaFileId) {
        if (!task.input.file) throw new Error('请重新选择原文件');
        task.status = 'uploading';
        task.requestId = crypto.randomUUID();
        if (!journalKey || journalError.value) {
          task.requestId = undefined;
          throw new Error('本机无法记录请求编号，尚未上传。');
        }
        const uploaded = await options.upload(task.input.file, controller.signal, task.requestId);
        if (!current()) return;
        if (!uploaded.mediaFileId?.trim()) throw new Error('上传响应缺少媒体编号，结果未确认；重试可能产生重复媒资。');
        task.mediaFileId = uploaded.mediaFileId;
        task.mediaUrl = uploaded.mediaUrl;
      }
      task.status = 'uploaded';
      let releaseSave!: () => void;
      const previousSave = saveTail;
      saveTail = new Promise<void>(resolve => { releaseSave = resolve; });
      let trackId: number;
      try {
        await previousSave;
        if (!current()) return;
        if (controller.signal.aborted) throw new DOMException('已取消', 'AbortError');
        task.status = 'saving';
        trackId = await options.save(task, controller.signal);
      } finally { releaseSave(); }
      if (!current()) return;
      if (!Number.isSafeInteger(trackId) || trackId <= 0) throw new Error('保存响应缺少有效声音编号');
      task.trackId = trackId;
      task.status = 'saved';
      task.finishedAt = Date.now();
    } catch (failure) {
      if (!current()) return;
      if (controller.signal.aborted) {
        if (task.status === 'saving') {
          task.status = 'review';
          task.failedStage = 'save';
          task.error = '保存请求已取消，云端是否已写入未确认。请先刷新声音列表核对，再决定是否重新保存。';
        } else {
          task.status = 'cancelled';
          task.failedStage = 'upload';
          task.error = task.mediaFileId ? '媒资已上传，尚未保存声音。取消不会删除云端媒资，可复用已返回的媒体编号继续保存。' : '上传请求已取消，云端媒资可能已经产生，本操作不会删除云端文件。';
        }
      } else if (task.mediaFileId) {
        task.status = 'review';
        task.failedStage = 'save';
        task.error = `保存结果未确认：${errorText(failure)}。请先刷新声音列表核对，避免重复保存。`;
      } else {
        task.status = 'failed';
        task.failedStage = 'upload';
        task.error = `上传未确认：${errorText(failure)}。重试可能产生重复媒资。`;
      }
      if (task.mediaFileId && task.status === 'cancelled') {
        task.status = 'review';
        task.error = '保存已中断，请核对作品和媒资凭据。';
      }
      if (task.requestId && !task.mediaFileId) {
        task.status = 'review';
        task.error = '上传结果尚未确认。请核对原请求，勿重复上传。';
      }
    } finally {
      task.controller = undefined;
      if (current()) pump();
    }
    if (current() && task.status === 'saved') options.onSaved?.(task);
  }

  function enqueue(entries: TrackUploadInput[]) {
    const rejected: TrackUploadRejection[] = [];
    const accepted: TrackUploadTask[] = [];
    for (const entry of entries) {
      if (tasks.value.length + accepted.length >= maxTasks) {
        rejected.push({ name: entry.file.name, reason: `单次队列最多 ${maxTasks} 条，请先处理已有任务。` });
        continue;
      }
      const fileReason = validateAudioFile(entry.file);
      if (fileReason) { rejected.push({ name: entry.file.name, reason: fileReason }); continue; }
      if (!Number.isSafeInteger(entry.albumId) || entry.albumId <= 0 || !['0', '1'].includes(entry.isOpen)) {
        rejected.push({ name: entry.file.name, reason: '请选择有效专辑和公开状态。' });
        continue;
      }
      const title = entry.title.trim();
      if (!title || title.length > 100) {
        rejected.push({ name: entry.file.name, reason: '声音标题需为 1～100 个字符。' });
        continue;
      }
      if (entry.intro.length > 2000) {
        rejected.push({ name: entry.file.name, reason: '声音简介不能超过 2000 个字符。' });
        continue;
      }
      accepted.push({
        id: nextId(),
        fileName: entry.file.name, fileSize: entry.file.size,
        input: { albumId: entry.albumId, file: entry.file, title, intro: entry.intro, isOpen: entry.isOpen, coverUrl: entry.coverUrl },
        status: 'queued',
        error: '',
        attempts: 0,
      });
    }
    tasks.value.push(...accepted);
    return { accepted: accepted.length, acceptedFiles: accepted.map(task => task.input.file), rejected };
  }

  function startAll() {
    if (checkingId.value) return;
    for (const task of tasks.value) if (task.status === 'queued') scheduled.add(task.id);
    pump();
  }

  function retry(id: string) {
    if (checkingId.value) return false;
    const task = tasks.value.find(item => item.id === id);
    if (!task || task.controller || !['failed', 'cancelled'].includes(task.status)) return false;
    if (!task.mediaFileId && (!task.input.file || task.requestId)) return false;
    task.error = '';
    task.failedStage = undefined;
    task.status = 'queued';
    scheduled.add(task.id);
    pump();
    return true;
  }

  function cancel(id: string) {
    const task = tasks.value.find(item => item.id === id);
    if (!task) return false;
    if (task.controller) {
      task.controller?.abort();
      return true;
    }
    if (task.status === 'queued') {
      scheduled.delete(task.id);
      task.status = 'cancelled';
      task.failedStage = 'upload';
      task.error = task.mediaFileId ? '已取消排队；已有媒资保留，尚未发起本次保存。' : '已从队列取消，尚未发起本次上传。';
      return true;
    }
    return false;
  }

  function attachFile(id: string, file: File) {
    const task = tasks.value.find(item => item.id === id);
    if (!task || task.controller || task.mediaFileId || task.input.file || !['failed', 'cancelled'].includes(task.status)) return;
    if (validateAudioFile(file) || file.name !== task.fileName || file.size !== task.fileSize) {
      task.error = '文件名或大小与原记录不符，请重新选择。'; return;
    }
    task.input.file = file;
    task.error = '已选择文件，请确认后继续上传。';
  }

  function cancelAll() {
    scheduled.clear();
    for (const task of tasks.value) {
      if (task.controller) task.controller.abort();
      else if (task.status === 'queued') {
        task.status = 'cancelled';
        task.failedStage = 'upload';
        task.error = task.mediaFileId ? '已取消排队；已有媒资保留，尚未发起本次保存。' : '已从队列取消，尚未发起本次上传。';
      }
    }
  }

  function remove(id: string) {
    const index = tasks.value.findIndex(item => item.id === id);
    if (index < 0) return false;
    const task = tasks.value[index]!;
    if (task.controller || task.status === 'review' || checkingId.value === id) return false;
    scheduled.delete(task.id);
    tasks.value.splice(index, 1);
    return true;
  }

  function renameQueued(id: string, title: string) {
    const task = tasks.value.find(item => item.id === id);
    const value = title.trim();
    if (!task || task.status !== 'queued' || task.controller || task.mediaFileId || !value || value.length > 100) return false;
    task.input.title = value;
    return true;
  }

  function clearFinished() {
    tasks.value = tasks.value.filter(task => task.controller || checkingId.value === task.id || (task.status !== 'saved' && task.status !== 'cancelled'));
  }

  function chooseTrack(id: string, trackId: number) {
    const task = tasks.value.find(t => t.id === id);
    const row = task?.candidates?.find(t => t.trackId === trackId);
    if (!task || task.status !== 'review' || !row || row.albumId !== task.input.albumId ||
        !Number.isSafeInteger(row.trackId) || row.trackId <= 0) return;
    task.trackId = row.trackId;
    task.status = 'saved';
    task.candidates = undefined;
    task.error = '';
    task.failedStage = undefined;
    task.finishedAt = Date.now();
    options.onSaved?.(task);
  }

  async function inspect(id: string) {
    const task = tasks.value.find(item => item.id === id);
    if (!options.inspect || !task || task.controller || activeCount.value || checkingId.value || !['review', 'saved'].includes(task.status)) return;
    const version = generation;
    const controller = new AbortController();
    const current = () => generation === version && tasks.value.some(item => item.id === id);
    checkingId.value = id;
    inspectionController = controller;
    task.inspection = { state: 'checking' };
    const deadline = setTimeout(() => controller.abort(new DOMException('核对超过 60 秒，已停止读取；保存状态不变。', 'TimeoutError')), 60000);
    try {
      if (task.status === 'review' && (task.requestId || task.mediaFileId)) {
        task.candidates = undefined;
        const outcome = await options.lookup(task, controller.signal);
        if ('mediaFileId' in outcome && task.mediaFileId && task.mediaFileId !== outcome.mediaFileId) throw new Error('核对返回的媒体编号与原记录不符');
        if (!current() || controller.signal.aborted) return;
        task.inspection = undefined;
        if (outcome.status === 'failed' && task.requestId && !task.mediaFileId) {
          task.requestId = undefined;
          task.status = task.input.file ? 'failed' : 'cancelled';
          task.error = '服务端确认未提交媒资，可重新选择原文件后上传。';
        } else if (outcome.status === 'uploaded' && outcome.mediaFileId) {
          task.mediaFileId = outcome.mediaFileId;
          if (outcome.ownerCredentialValid === true) {
            task.status = 'cancelled';
            task.error = '已核实本人媒资，尚未找到作品。请确认后复用媒资保存。';
          } else task.error = '媒资已上传，但保存凭据已失效。请核对作品，勿重复上传。';
        } else if ((outcome.status === 'saved' || outcome.status === 'multiple') && outcome.mediaFileId) {
          task.mediaFileId = outcome.mediaFileId;
          task.candidates = outcome.tracks;
          task.error = '请按所属专辑和声音编号核对，选择要关联的作品。';
          if (outcome.status === 'saved' && outcome.tracks.length === 1) chooseTrack(id, outcome.tracks[0]!.trackId);
        } else task.error = '尚未确认原请求结果，请稍后再核对。';
        return;
      }
      const result = await options.inspect(task, controller.signal);
      if (!current() || controller.signal.aborted) return;
      task.inspection = { state: 'done', result };
      if (task.status === 'review' && result.outcome === 'confirmed' && Number.isSafeInteger(result.trackId) && result.trackId! > 0) {
        task.trackId = result.trackId;
        task.status = 'saved';
        task.error = '';
        task.failedStage = undefined;
        task.finishedAt = Date.now();
        options.onSaved?.(task);
      }
    } catch (failure) {
      if (current()) task.inspection = { state: 'error', error: errorText(controller.signal.aborted ? controller.signal.reason : failure) };
    } finally {
      clearTimeout(deadline);
      if (current()) { checkingId.value = ''; inspectionController = undefined; }
    }
  }

  function cancelInspection() {
    inspectionController?.abort(new DOMException('已停止核对，保存状态不变。', 'AbortError'));
  }

  function reset() {
    journalKey = ''; journalError.value = '';
    generation++;
    cancelInspection(); checkingId.value = ''; inspectionController = undefined;
    scheduled.clear();
    for (const task of tasks.value) task.controller?.abort();
    tasks.value = [];
  }

  return {
    tasks, concurrency, maxTasks, activeCount, queuedCount, savedCount, attentionCount, finishedCount, busy, restore, attachFile, journalError,
    enqueue, startAll, retry, cancel, cancelAll, remove, renameQueued, clearFinished, reset, inspect, chooseTrack, checkingId, cancelInspection,
  };
}
