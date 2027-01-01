import { defineStore } from 'pinia';
import { computed, onScopeDispose, ref, watch } from 'vue';
import { studyEnabled, studyOfflineSync } from '../config';
import { failureDetail, messages, studyClient, type Detail, type Item, type Receipt, type StudyClient } from '../api/study';
import { RequestError } from '../utils/errors';
import { useAuthStore } from './auth';

interface Pending {
  id: string; at: number; trackId?: number; item?: Item;
  status: 'queued' | 'checking' | 'blocked' | 'unknown';
  message: string; erase?: 'ACCOUNT' | 'TRACK'; after?: string;
}
const lifetime = 7 * 86400000;
const fresh = (row: Pending) => row.at > Date.now() - lifetime;
function targets(item: Item) {
  const key = item.data.trackId + '/' + item.data.revisionId + '/';
  const cue = key + 'cue/' + item.data.cueIndex;
  if (item.operation === 'REVIEW') return [cue];
  return item.operation === 'ATTEMPT' ? [key + item.data.mode, cue] : [key + item.data.mode];
}
export const useStudySync = defineStore('studySync', () => {
  const auth = useAuthStore();
  const rows = ref<Pending[]>([]);
  const working = ref(false);
  const warning = ref('');
  const revision = ref(0);
  const erasure = ref<{ trackId?: number }>();
  const owner = computed(() => studyEnabled && auth.isAuthenticated ? auth.profile?.id : undefined);
  let controller = new AbortController();
  let retries = 0;
  let timer: ReturnType<typeof setTimeout> | undefined;
  function client() {
    if (!owner.value) throw new Error('请先登录。');
    return studyClient(auth.token, controller.signal);
  }
  const prefix = () => 'bookworm.study.v1.' + owner.value + '.';
  function restore() {
    if (!owner.value) return;
    try {
      const next: Pending[] = [];
      for (const key of Object.keys(localStorage).filter(k => k.startsWith(prefix()))) {
        const row: Pending = JSON.parse(localStorage.getItem(key) || 'null');
        if (!row || key !== prefix() + row.id) continue;
        if (fresh(row)) next.push(row);
        else { localStorage.removeItem(key); warning.value = '超过 7 天的待交项已过期。'; }
      }
      rows.value = next.sort((a,b) => a.at - b.at);
    } catch { warning.value = '本机暂不能读取学习队列。'; }
  }
  function put(row: Pending) {
    if (!owner.value) throw new Error('登录状态已变化。');
    try { localStorage.setItem(prefix() + row.id, JSON.stringify(row)); }
    catch { throw new Error('本机存储不可用，未能保存待核对项。'); }
    const index = rows.value.findIndex(r => r.id === row.id);
    if (index < 0) rows.value.push(row); else rows.value[index] = row;
  }
  function discard(id: string) {
    localStorage.removeItem(prefix() + id);
    rows.value = rows.value.filter(r => r.id !== id);
    for (const next of rows.value.filter(r => r.after === id)) {
      put({ ...next, after: undefined, status: 'blocked', message: '上一项未完成，请重新读取进度后练习。' });
    }
  }
  function purge(track?: number) {
    for (const row of rows.value.slice()) if (track == null || row.trackId === track) discard(row.id);
  }
  function accept(row: Pending, receipt: Receipt) {
    if (receipt?.requestId !== row.id) throw new Error('回执编号不符，请核对。');
    if (receipt.status === 'COMPLETED') {
      // 后继进度尚未发出，只允许使用本机前一条操作的正式回执确定版本。
      for (const next of rows.value.filter(r => r.after === row.id)) {
        const progress = receipt.progress;
        const item = next.item;
        if (progress && item?.operation === 'PROGRESS' && progress.trackId === item.data.trackId
            && progress.revisionId === item.data.revisionId && progress.mode === item.data.mode) {
          put({ ...next, after: undefined, item: { ...item, data: { ...item.data, version: progress.version } } });
        }
      }
      discard(row.id);
      if (row.erase) { purge(row.trackId); erasure.value = { trackId: row.trackId }; }
      retries = 0;
      revision.value++;
      return true;
    }
    if (receipt.status === 'UNKNOWN') put({ ...row, status: 'unknown', message: '尚未查到结果，请手动核对原编号。' });
    else if (receipt.status === 'REJECTED') blocked(row, receipt.errorType ? { errorType: receipt.errorType } : undefined);
    else put({ ...row, status: 'checking', message: '已受理，等待处理结果。' });
    return false;
  }
  function blocked(row: Pending, detail?: Detail) {
    if (detail?.errorType === 'RECORDS_CLEARED') { discard(row.id); revision.value++; return; }
    put({ ...row, status: 'blocked', message: detail ? messages[detail.errorType] : '未受理，请核对后再操作。' });
  }
  function schedule() {
    clearTimeout(timer);
    if (!owner.value || !navigator.onLine || retries >= 5 || !rows.value.some(r => r.status === 'checking' || (studyOfflineSync && r.status === 'queued'))) return;
    // 一批最多 20 条，正常补传按服务端每分钟 20 批的配额推进。
    timer = setTimeout(() => { void reconcile(); }, 3100 * 2 ** retries++);
  }
  async function submit(id: string, trackId: number | undefined, send: (api: StudyClient) => Promise<Receipt>, item?: Item, erase?: Pending['erase']) {
    if (working.value) throw new Error('正在处理上一项，请稍后操作。');
    const api = client(), session = controller;
    const row: Pending = { id, trackId, at: Date.now(), status: 'checking', message: '等待核对', erase };
    if (rows.value.some(r => r.erase && r.status !== 'blocked' && (r.trackId == null || r.trackId === trackId || erase === 'ACCOUNT')))
      throw new Error('清除结果待核对，请先检查学习数据。');
    if (rows.value.length >= 500 && !erase) throw new Error('本机已达到 500 条上限，请先处理待交项。');
    const waiting = item && rows.value.slice().reverse().find(r => r.item && targets(r.item).some(k => targets(item).includes(k)));
    if (!navigator.onLine || waiting) {
      if (!item || !studyOfflineSync) throw new Error('网络不可用或前一项待核对，尚未提交。');
      put({ ...row, item, after: item.operation === 'PROGRESS' ? waiting?.id : undefined, status: 'queued', message: '等待补传' });
      schedule();
      return;
    }
    if (item && studyOfflineSync) row.item = item;
    put(row);
    working.value = true;
    try {
      const receipt = await send(api);
      if (session !== controller) return;
      if (accept(row, receipt)) return receipt;
    } catch (error) {
      if (session !== controller) return;
      if (error instanceof RequestError && error.code && error.code < 500) {
        discard(id);
        throw error;
      }
      // 不明确的写入只查原编号，不能更换编号重发。
      if (!rows.value.some(r => r.id === id)) throw error;
    } finally {
      if (session === controller) { working.value = false; retries = 0; schedule(); }
    }
  }
  function write(item: Item) { return submit(item.data.requestId, item.data.trackId, api => api.write(item), item); }
  async function reconcile(manual = false) {
    if (!owner.value || working.value || !navigator.onLine) return;
    const session = controller, api = client();
    if (manual) retries = 0;
    working.value = true;
    try {
      restore();
      const stop = new Set<string>();
      const batch: Pending[] = [];
      let bytes = 16;
      let checked = 0;
      for (const row of rows.value.slice()) {
        if (session !== controller) return;
        if (!fresh(row)) { discard(row.id); continue; }
        const keys = row.item ? targets(row.item) : [];
        const held = keys.some(k => stop.has(k));
        keys.forEach(k => stop.add(k));
        if (held) continue;
        if (row.after) {
          if (!rows.value.some(r => r.id === row.after)) blocked(row);
          continue;
        }
        if (row.status === 'checking' || (manual && row.status === 'unknown')) {
          if (++checked > 20) continue;
          try {
            const receipt = await api.lookup(row.id);
            if (session !== controller) return;
            if (accept(row, receipt) && row.erase) return;
          } catch (error) {
            if (session !== controller) return;
            const detail = failureDetail(error);
            if (detail?.errorType !== 'RECORDS_CLEARED') throw error;
            blocked(row, detail);
          }
        } else if (row.status === 'queued' && row.item && studyOfflineSync && batch.length < 20) {
          const length = new TextEncoder().encode(JSON.stringify(row.item)).length + 1;
          if (length > 65536) { blocked(row, { errorType: 'INVALID_RANGE' }); continue; }
          if (bytes + length <= 524288) { batch.push(row); bytes += length; }
        }
      }
      if (!batch.length) return;
      const results = await api.sync(batch.map(row => row.item!));
      if (session !== controller) return;
      for (const row of batch) {
        const outcome = results.find(r => r.requestId === row.id);
        if (outcome?.result) accept(row, outcome.result);
        else if (outcome?.status === 'CONFLICT' || outcome?.status === 'REJECTED') blocked(row, outcome.error);
        else if (outcome?.status === 'ACCEPTED' || outcome?.status === 'DUPLICATE') put({ ...row, status: 'checking', message: '等待原回执' });
        else put({ ...row, message: '暂未确认，稍后按原编号重试。' });
      }
      warning.value = '';
    } catch (error) {
      if (session !== controller) return;
      if (error instanceof RequestError && [208,401,403].includes(error.code || 0)) retries = 5;
      warning.value = error instanceof Error ? error.message : '补传暂不可用。';
    } finally {
      if (session === controller) { working.value = false; schedule(); }
    }
  }
  function reconnect() { retries = 0; void reconcile(); }
  watch([owner, () => auth.sessionRevision, () => auth.token], () => {
    controller.abort(); controller = new AbortController();
    clearTimeout(timer); rows.value = []; working.value = false; warning.value = ''; retries = 0; erasure.value = undefined;
    if (owner.value) { restore(); schedule(); }
  }, { immediate: true, flush: 'sync' });
  window.addEventListener('online', reconnect);
  onScopeDispose(() => { controller.abort(); clearTimeout(timer); window.removeEventListener('online', reconnect); });
  return { rows, warning, working, revision, erasure, client, write, submit, reconcile, discard, purge };
});
