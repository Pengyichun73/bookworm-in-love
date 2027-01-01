export interface Document {
  id: number; title: string; category: string | null; content: string;
  version: string; status: string; updateTime: string;
}
export type Row = Record<string, string | number | null>;
export const sourceKinds = ['faq', 'album', 'track', 'transcript'];

export function sourceStatus(row: Row) {
  if (Number(row.withdrawn) === 1 || row.state === 'withdrawn') return '已撤回';
  if (row.state === 'dead') return '构建失败';
  if (row.state === 'working') return '构建中';
  if (row.state === 'pending') return '已暂存，等待构建';
  if (row.withdrawn != null && Number(row.withdrawn) === 0 && row.state === 'active'
    && validId(row.desired_revision) && row.desired_revision === row.active_revision) return '当前版本已生效';
  return '版本待核对';
}
export interface Metrics {
  queue?: Row[]; cleanup?: Row[]; lag?: Row[]; recentFailures?: Row[];
  daily?: Row[]; answers?: Row[]; answerLatency?: Row[]; syncLatency?: Row[];
  legacyCleanup?: Row[]; backfill?: Row[]; droppedMetricSamples?: number;
  pendingMetricSamples?: number; note?: string;
}
export interface Snapshot {
  generatedAt: string; sources: Row[]; revisions: Row[]; feedback: Row[];
}

export async function internalRequest<T>(path: string, method = 'GET', body?: object): Promise<T> {
  const response = await fetch(path, {
    method, headers: { 'Content-Type': 'application/json', 'X-Bookworm-Ops': '1' },
    body: body ? JSON.stringify(body) : undefined, cache: 'no-store', redirect: 'error',
    signal: AbortSignal.timeout(30000),
  });
  const result = await response.json() as { code: number; message: string; data: T };
  if (!response.ok || result.code !== 200) throw new Error(result.message || `内网请求失败（${response.status}）`);
  return result.data;
}

export function validId(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value > 0;
}

export async function readSnapshot(file: File): Promise<Snapshot> {
  if (file.size > 4 * 1024 * 1024) throw new Error('快照上限 4 MiB');
  const data: unknown = JSON.parse(await file.text());
  if (!data || typeof data !== 'object') throw new Error('快照格式不正确');
  const candidate = data as Record<string, unknown>;
  if (typeof candidate.generatedAt !== 'string' || Number.isNaN(Date.parse(candidate.generatedAt))) throw new Error('缺少有效的生成时间');
  for (const key of ['sources', 'revisions', 'feedback']) {
    const rows = candidate[key];
    if (!Array.isArray(rows) || rows.length > 500) throw new Error('快照列表缺失或超过 500 行');
    for (const row of rows) {
      if (!row || typeof row !== 'object' || Array.isArray(row)
        || Object.values(row).some(value => value !== null && typeof value !== 'string' && (typeof value !== 'number' || !Number.isFinite(value)))) throw new Error('快照只允许扁平文本、数值和空值');
    }
  }
  return candidate as unknown as Snapshot;
}
