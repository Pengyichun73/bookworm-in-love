import Service from '../utils/request';
import { RequestError } from '../utils/errors';
import { studyEnabled, studyOfflineSync, studyStatistics } from '../config';

export type Mode = 'LISTENING' | 'REPEAT' | 'DICTATION' | 'REVIEW';
export interface Range { startIndex: number; endIndex: number }
export interface Epoch { accountEpoch: number; trackEpoch: number }
export interface Context extends Range, Epoch { revisionId: number; cueIndex: number; mode: Mode }
export interface Position extends Range {
  mode: Mode; cueIndex: number; completedRanges: Range[]; repeatCount: number; intervalMs: number;
  completedRepeats: number; status: 'IN_PROGRESS' | 'PAUSED' | 'COMPLETED'; version: number;
}
export interface Progress extends Position { trackId: number; revisionId: number; updatedAt: string }
export type Reason = 'INVALID_RANGE' | 'INVALID_SCORE' | 'PLAYBACK_FORBIDDEN' | 'TRACK_UNAVAILABLE' |
  'TRANSCRIPT_CHANGED' | 'PROGRESS_CONFLICT' | 'REQUEST_CONFLICT' | 'RECORDS_CLEARED' | 'RATE_LIMITED' | 'DEPENDENCY_UNAVAILABLE';
export interface Detail { errorType: Reason; currentRevisionId?: number; latestProgress?: Progress }
interface Availability { available: boolean; currentRevisionId?: number; errorType?: Reason }
export interface Snapshot extends Epoch { availability: Availability; progress: Progress[] }
export interface Counts {
  scoringVersion: 1; referenceLength: number; substitutions: number; deletions: number; insertions: number; answerRevealed: boolean;
}
interface Score extends Counts { numerator: number; correctCharacters: number; submittedAt: string }
interface Grade { count: number; first?: Score; latest?: Score; best?: Score }
interface Target { trackId: number; revisionId: number; cueIndex: number }
export interface Attempt extends Target { requestId: string; score: Score; accuracy: number; independent?: Grade; revealed?: Grade }
export interface Review extends Target {
  id: string; automatic: boolean; favorite: boolean; errors: number; streak: number; updatedAt: string;
  mastery: 'PENDING' | 'REVIEWING' | 'MASTERED'; availability: Availability;
}
interface Page<T> { items: T[]; nextCursor?: string | null }
export type Action = 'FAVORITE' | 'MASTER' | 'REVIEW';
type Base = Target & Epoch & { requestId: string };
export type Item =
  | { operation: 'PROGRESS'; data: Base & Position & { confirmed?: boolean } }
  | { operation: 'ATTEMPT'; data: Base & Counts & { mode: 'DICTATION' | 'REVIEW' } }
  | { operation: 'REVIEW'; data: Base & { action: Action } };
export type Removal = Epoch & { requestId: string; trackId: number; confirmed: true };
export type Clear = (Removal & { scope: 'TRACK' }) | { requestId: string; accountEpoch: number; confirmed: true; scope: 'ACCOUNT' };
export interface Receipt {
  requestId: string; status: 'UNKNOWN' | 'RECEIVED' | 'PROCESSING' | 'RETRY_PENDING' | 'COMPLETED' | 'REJECTED';
  duplicate: boolean; errorType?: Reason; score?: Score; accuracy?: number; progress?: Progress; reviewId?: string;
}
export interface Outcome {
  requestId: string; status: 'ACCEPTED' | 'COMPLETED' | 'DUPLICATE' | 'CONFLICT' | 'REJECTED' | 'RETRY_PENDING';
  result?: Receipt; error?: Detail;
}
type Coverage = 'reported' | 'incomplete' | 'unknown' | 'pending' | 'disabled';
interface Rates { attempts: number; numerator: number; denominator: number; accuracy: number | null }
interface Metrics { completedCues?: number | null; independent?: Rates | null; revealed?: Rates | null }
interface Day extends Metrics { date: string; status: Coverage; timingStatus: Coverage; eligibleWallMs: number | null; completedRepeats: number | null }
export interface Statistics extends Metrics { enabled: boolean; timezone: string; metricVersion: number; days: Day[]; coverage?: Coverage }
export interface Overview { status: Coverage; reviews?: number; mastered?: number; today?: Statistics }

export const messages: Record<Reason, string> = {
  INVALID_RANGE: '请重新选择有效的字幕区间。', INVALID_SCORE: '听写计数无效，请重新对照。',
  PLAYBACK_FORBIDDEN: '当前没有播放权限。', TRACK_UNAVAILABLE: '声音暂不可用。',
  TRANSCRIPT_CHANGED: '审核字幕已变化，请重新选择片段。', PROGRESS_CONFLICT: '其他设备更新了进度，请核对后继续。',
  REQUEST_CONFLICT: '请求编号已用于其他内容，已停止提交。', RECORDS_CLEARED: '学习记录已清除，请重新开始。',
  RATE_LIMITED: '操作频繁，请稍后再试。', DEPENDENCY_UNAVAILABLE: '精听服务暂不可用，请稍后核对。'
};
export function failureDetail(error: unknown): Detail | undefined {
  if (!(error instanceof RequestError)) return;
  const detail = error.detail as Detail | undefined;
  if (detail?.errorType && Object.hasOwn(messages, detail.errorType)) return detail;
  if (error.code === 403) return { errorType: 'PLAYBACK_FORBIDDEN' };
  if (error.code === 429) return { errorType: 'RATE_LIMITED' };
}
const service = new Service();
export function studyClient(token: string, signal: AbortSignal) {
  async function call<T>(method: string, path: string, data?: object): Promise<T> {
    if (!studyEnabled || !token || signal.aborted || (path === 'sync' && !studyOfflineSync)
      || (path === 'statistics' && !studyStatistics)) throw new Error('学习服务未启用或会话已变化。');
    return (await service.api<T>({ method, url: '/api/user/study/' + path, data, signal, session: { token }, includeErrorDetail: true })).data;
  }
  return {
    snapshot: (id: number) => call<Snapshot>('GET', 'progress/' + id),
    write: (item: Item) => item.operation === 'PROGRESS' ? call<Receipt>('PUT', 'progress/' + item.data.trackId, item.data)
      : item.operation === 'ATTEMPT' ? call<Receipt>('POST', 'attempts', item.data) : call<Receipt>('PUT', 'reviews', item.data),
    attempts: (cursor?: string) => call<Page<Attempt>>('GET', 'attempts', { cursor }),
    reviews: (cursor?: string) => call<Page<Review>>('GET', 'reviews', { cursor }),
    lookup: (id: string) => call<Receipt>('GET', 'requests/' + encodeURIComponent(id)),
    remove: (id: string, data: Removal) => call<Receipt>('DELETE', 'reviews/' + encodeURIComponent(id), data),
    clear: (data: Clear) => call<Receipt>('DELETE', 'records', data),
    sync: (items: Item[]) => call<Outcome[]>('POST', 'sync', { items }),
    overview: () => call<Overview>('GET', 'overview'),
    statistics: (from: string, to: string) => call<Statistics>('GET', 'statistics', { from, to }),
  };
}
export type StudyClient = ReturnType<typeof studyClient>;
