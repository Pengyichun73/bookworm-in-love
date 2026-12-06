import { albumsService } from '../api';
import type { RequestSession } from './request';
import type { TrackUploadTask } from '../composables/useTrackUploadQueue';
import { resolveMediaUrl } from './media';

export interface UploadQualityCheck {
  label: string;
  state: 'ok' | 'warning' | 'unknown';
  detail: string;
}

export interface UploadInspectionResult {
  outcome: 'confirmed' | 'unresolved' | 'ambiguous' | 'mismatch';
  summary: string;
  checkedAt: number;
  trackId?: number;
  listed: number;
  total: number | null;
  complete: boolean;
  detailsRead: number;
  checks: UploadQualityCheck[];
  notes: string[];
}

function record(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== 'object' || Array.isArray(value)) throw new Error('查询响应缺少有效记录');
  return value as Record<string, unknown>;
}

function id(value: unknown): number | null {
  if (typeof value !== 'number' && typeof value !== 'string') return null;
  if (value === '') return null;
  const number = Number(value);
  return Number.isSafeInteger(number) && number > 0 ? number : null;
}

function numeric(value: unknown): number | null {
  if (value === null || value === undefined || value === '' || (typeof value !== 'number' && typeof value !== 'string')) return null;
  const number = Number(value);
  return Number.isFinite(number) ? number : null;
}

function text(value: unknown): string { return typeof value === 'string' ? value.trim() : ''; }
function failureText(failure: unknown) { return failure instanceof Error ? failure.message : '查询未完成'; }

function qualityChecks(track: Record<string, unknown>, album: Record<string, unknown> | null, task: TrackUploadTask): UploadQualityCheck[] {
  const checks: UploadQualityCheck[] = [];
  const add = (label: string, state: UploadQualityCheck['state'], detail: string) => checks.push({ label, state, detail });
  const title = text(track.trackTitle);
  add('声音标题', !title ? 'unknown' : title === task.input.title ? 'ok' : 'warning', !title ? '接口未返回声音标题。' : title === task.input.title ? '与入队标题一致；标题不作为保存身份依据。' : '与入队标题不同，可能在保存后已修改。');
  const cover = text(track.coverUrl);
  const coverChanged = Boolean(cover && task.input.coverUrl && resolveMediaUrl(task.input.coverUrl) !== resolveMediaUrl(cover));
  add('封面引用', cover && !coverChanged ? 'ok' : 'warning', coverChanged ? '声音封面与入队封面地址不同；尚未检查图片是否可访问。' : cover ? '声音记录含封面地址；尚未检查图片是否可访问。' : '声音记录没有封面地址。');
  const media = text(track.mediaUrl);
  add('媒资引用', media ? 'ok' : 'warning', media ? '声音记录含媒体地址；尚未请求音频或验证可播放性。' : '声音记录没有媒体地址。');
  const duration = numeric(track.mediaDuration);
  add('媒体时长', duration === null ? 'unknown' : duration > 0 ? 'ok' : 'warning', duration === null ? '接口未返回有效时长。' : `服务端记录 ${duration} 秒，未进行本地解码核验。`);
  const open = String(track.isOpen ?? '');
  add('声音公开状态', ['0', '1'].includes(open) ? open === task.input.isOpen ? 'ok' : 'warning' : 'unknown', ['0', '1'].includes(open) ? `${open === '1' ? '公开' : '不公开'}${open === task.input.isOpen ? '，与入队设置一致。' : '，与入队设置不同。'}` : '接口未返回有效公开状态。');
  add('声音审核状态', track.status === '0501' ? 'ok' : track.status === undefined || track.status === null ? 'unknown' : 'warning', track.status === '0501' ? '服务端标记审核通过；不代表其他账号具有播放权限。' : track.status === '0502' ? '服务端标记审核不通过。' : '状态未识别，不推断已发布。');
  if (!album) {
    add('所属专辑与收费', 'unknown', '未取得有效本人专辑详情，收费和专辑公开状态暂不可确认。');
    return checks;
  }
  const pay = text(album.payType);
  const mode = text(album.priceType);
  const price = numeric(album.price);
  const freeCount = numeric(album.tracksForFree);
  if (pay === '0101') add('继承收费规则', 'ok', '所属专辑为免费收听；不检查或修改余额。');
  else if (pay === '0102' || pay === '0103') {
    const valid = ['0201', '0202'].includes(mode) && price !== null && price > 0;
    add('继承收费规则', valid ? 'ok' : 'warning', `${pay === '0102' ? 'VIP 免费，非会员可购买' : '付费内容'}；${mode === '0201' ? '按集购买' : mode === '0202' ? '整专辑购买' : '计价方式未识别'}；${price === null ? '原价未知' : `原价 ¥${price.toFixed(2)}`}。实际应付由结算接口决定。`);
    add('免费试听集数', freeCount === null ? 'unknown' : Number.isInteger(freeCount) && freeCount >= 0 ? 'ok' : 'warning', freeCount === null ? '专辑未返回试听集数。' : `专辑记录前 ${freeCount} 集免费试听，不据此判断本曲或任意账号可播。`);
  } else add('继承收费规则', 'unknown', '专辑收费类型缺失或未识别。');
  const albumOpen = String(album.isOpen ?? '');
  add('专辑公开状态', ['0', '1'].includes(albumOpen) ? 'ok' : 'unknown', albumOpen === '1' ? '专辑公开，声音仍受审核与收费规则约束。' : albumOpen === '0' ? '专辑不公开，即使声音公开也不能据此认定其他用户可访问。' : '专辑公开状态未知。');
  add('专辑审核状态', album.status === '0301' ? 'ok' : album.status === undefined || album.status === null ? 'unknown' : 'warning', album.status === '0301' ? '专辑标记审核通过。' : album.status === '0302' ? '专辑标记审核不通过。' : '专辑审核状态未识别。');
  return checks;
}

export async function inspectTrackUpload(task: TrackUploadTask, userId: number, options: { session: RequestSession; signal: AbortSignal }): Promise<UploadInspectionResult> {
  const result: UploadInspectionResult = { outcome: 'unresolved', summary: '保存结果仍待核对。', checkedAt: Date.now(), listed: 0, total: null, complete: false, detailsRead: 0, checks: [], notes: [] };
  const validOwnerTrack = (value: unknown, expectedId: number) => {
    const track = record(value);
    if (id(track.id) !== expectedId || id(track.userId) !== userId || id(track.albumId) !== task.input.albumId) throw new Error('声音记录与当前账号、专辑或声音编号不一致');
    return track;
  };
  const rows = new Map<number, string>();
  let target: Record<string, unknown> | null = null;
  let album: Record<string, unknown> | null = null;
  let detailsComplete = true;
  try {
    if (!id(userId) || !task.mediaFileId) throw new Error('缺少当前账号或媒体编号，无法核对');
    options.signal.throwIfAborted();
    if (task.trackId) {
      const response = await albumsService.getTrackInfo(task.trackId, options);
      const track = validOwnerTrack(response.data, task.trackId);
      result.detailsRead++;
      if (text(track.mediaFileId) !== task.mediaFileId) {
        result.outcome = 'mismatch'; result.summary = '声音编号存在，但媒体编号与本次上传不一致。';
        return result;
      }
      target = track;
      result.outcome = 'confirmed'; result.trackId = task.trackId;
      result.summary = '已按声音编号、本人身份、所属专辑和媒体编号核对到保存记录。';
    }
    try {
      const response = await albumsService.getAlbumInfo(task.input.albumId, options);
      const data = record(response.data);
      if (id(data.id) !== task.input.albumId || id(data.userId) !== userId) throw new Error('专辑记录不属于当前账号或编号不一致');
      album = data;
    } catch (failure) {
      options.signal.throwIfAborted();
      result.notes.push(`专辑检查未完成：${failureText(failure)}`);
    }
    try {
      let consistent = true;
      for (let page = 1; page <= 5; page++) {
        options.signal.throwIfAborted();
        const response = await albumsService.getTrackList({ page, limit: 20, status: '', albumId: task.input.albumId }, options);
        const data = response.data;
        const total = numeric(data?.total);
        const pages = numeric(data?.pages);
        if (!Array.isArray(data?.records) || total === null || !Number.isSafeInteger(total) || total < 0 || pages === null || !Number.isSafeInteger(pages) || pages < 0 || Number(data.current) !== page || Number(data.size) !== 20 || data.records.length > 20 || pages !== Math.ceil(total / 20)) throw new Error('分页响应不完整，无法确认目录范围');
        if (result.total !== null && result.total !== total) consistent = false;
        result.total = total;
        for (const row of data.records) {
          const trackId = id(row.trackId);
          if (!trackId || id(row.albumId) !== task.input.albumId || rows.has(trackId)) { consistent = false; continue; }
          rows.set(trackId, text(row.trackTitle));
        }
        result.listed = rows.size;
        if (page >= pages) { result.complete = consistent && rows.size === total; break; }
        if (data.records.length < 20) { consistent = false; break; }
      }
    } catch (failure) {
      options.signal.throwIfAborted();
      result.complete = false;
      result.notes.push(`目录读取未完成：${failureText(failure)}`);
    }
    if (!task.trackId) {
      const matches: Record<string, unknown>[] = [];
      const ids = [...rows.keys()];
      let next = 0;
      const worker = async () => {
        while (detailsComplete && next < ids.length) {
          options.signal.throwIfAborted();
          const trackId = ids[next++]!;
          try {
            const response = await albumsService.getTrackInfo(trackId, options);
            const data = validOwnerTrack(response.data, trackId);
            result.detailsRead++;
            if (text(data.mediaFileId) === task.mediaFileId) matches.push(data);
          } catch (failure) {
            options.signal.throwIfAborted();
            detailsComplete = false;
            if (!result.notes.some(note => note.startsWith('部分声音详情'))) result.notes.push(`部分声音详情未读取：${failureText(failure)}`);
          }
        }
      };
      await Promise.all([worker(), worker()]);
      if (matches.length > 1) {
        result.outcome = 'ambiguous'; result.summary = `已读取范围内发现 ${matches.length} 条相同媒体编号记录，不能唯一对应本次保存。`;
      } else if (matches.length === 1 && result.complete && detailsComplete) {
        target = matches[0]!; result.trackId = id(target.id)!; result.outcome = 'confirmed';
        result.summary = '本次本人专辑目录中找到唯一同媒体编号记录，已确认对应声音，无需重复保存。';
      } else {
        result.summary = matches.length === 1 ? '找到同媒体编号候选，但目录或详情未读完，仍需核对。' : '本次读取未找到同媒体编号记录；不能据此认定未保存。';
      }
    }
    const duplicateCount = [...rows.entries()].filter(([trackId, title]) => title === task.input.title && trackId !== id(target?.id)).length;
    result.checks.push({ label: '入队标题同名记录', state: duplicateCount ? 'warning' : result.complete ? 'ok' : 'unknown', detail: duplicateCount ? `已读取目录中有 ${duplicateCount} 条${target ? '其他' : ''}同名记录；标题不用于确认保存。` : result.complete ? '本次已读取目录中未发现其他同名记录；目录不是事务快照。' : '尚未读完目录，不能判断是否存在同名记录。' });
    if (target) result.checks.push(...qualityChecks(target, album, task));
    else result.notes.push('未唯一定位声音，暂不对候选记录给出封面、媒体时长或公开状态结论。');
    if (!result.complete) result.notes.push('单次最多读取 5 页、100 条本人声音；列表变化、读取失败或超出范围均保持范围未完成。');
    result.notes.push('检查只依据接口中的已存字段，不获取音频、不验证图片可访问性，也不执行播放、购买、写入或删除。');
    return result;
  } catch (failure) {
    options.signal.throwIfAborted();
    result.notes.push(failureText(failure));
    return result;
  } finally { result.checkedAt = Date.now(); }
}
