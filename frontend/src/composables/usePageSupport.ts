import { computed, onScopeDispose, shallowRef, type ComputedRef } from 'vue';
import type { TrackUploadStatus } from './useTrackUploadQueue';

export type SupportTopic =
  | { kind: 'access'; title: string; state?: string; label?: string; albumId: string | number; trackId: string | number; priceType?: string | null }
  | { kind: 'order'; title: string; status: string; balance: boolean; fulfillment: string; unavailable: boolean; itemType: string; itemId?: number }
  | { kind: 'upload'; title: string; status: TrackUploadStatus; hasMedia: boolean; trackId?: number; inspection?: string };

export function explainTopic(topic: SupportTopic) {
  const actions: { label: string; to: string }[] = [];
  let answer: string;
  let source: string;
  const link = (label: string, to: string) => actions.push({ label, to });
  const id = (value: unknown) => /^[1-9]\d*$/.test(String(value)) && Number.isSafeInteger(Number(value));
  if (topic.kind === 'access') {
    source = '当前声音的收听资格';
    answer = topic.label || '当前未取得明确的收听资格，请在声音详情重新核对。';
    if (topic.state === 'VIP_REQUIRED') answer = '这段声音支持会员收听。当前资格查询尚未确认可直接收听，你可以查看会员状态或购买条件。';
    if (topic.state === 'PURCHASE_REQUIRED') answer = topic.priceType === '0201' ? '这段声音按单曲收费。当前资格查询未发现可用的收听权益；如果已经付款，可先核对订单的到账状态。' : '当前资格查询未发现这段声音的收听权益。如果已经付款，可先核对所属专辑的订单状态。';
    if (topic.state === 'UNAVAILABLE') answer = '这段声音当前不可用。现有资料不足以确认具体原因。';
    if (topic.state === 'VIP_REQUIRED') link('查看会员权益', '/membership');
    if (['VIP_REQUIRED', 'PURCHASE_REQUIRED'].includes(topic.state || '') && id(topic.albumId) && id(topic.trackId) && ['0201', '0202'].includes(topic.priceType || '')) {
      const single = topic.priceType === '0201';
      link(single ? '查看本曲结算信息' : '查看专辑结算信息', `/checkout?itemType=${single ? '1002' : '1001'}&itemId=${single ? topic.trackId : topic.albumId}&albumId=${topic.albumId}`);
      link('核对已购订单', '/orders');
    }
  } else if (topic.kind === 'order') {
    source = '本人订单与权益状态';
    if (topic.status === '0901') answer = '订单当前为未支付，尚未确认到账。';
    else if (topic.status === '0903') answer = '订单已取消。可在我的订单中核对其他购买记录。';
    else if (topic.status !== '0902') answer = '当前订单状态尚不能确认是否已支付。';
    else if (!topic.balance || topic.unavailable || !['pending','completed'].includes(topic.fulfillment)) answer = '订单显示已支付，权益到账情况暂未核实。请回订单详情重新查询，避免重复购买。';
    else if (topic.fulfillment === 'pending') answer = '已支付，权益正在处理。订单页会再次查询，可以稍后从我的订单回来查看。';
    else {
      answer = '订单显示已支付，权益查询也已确认到账。';
      if (topic.itemType === '1003') link('查看会员权益', '/membership');
      else if (id(topic.itemId) && ['1001','1002'].includes(topic.itemType)) link('查看已购内容', `/${topic.itemType === '1002' ? 'track' : 'album'}/${topic.itemId}`);
    }
    link('我的订单', '/orders');
  } else {
    source = '本次上传任务记录';
    const explanations: Record<TrackUploadStatus, string> = {
      queued: '文件仍在排队。可以在任务列表启动上传。', uploading: '上传请求进行中，请等待媒资编号返回。',
      uploaded: '已取得媒资编号，声音记录正在等待保存。', saving: '保存请求已经发出，请等待结果。',
      review: '已取得媒资编号，保存结果待核对。请先核对本人专辑内的记录；同名声音不足以证明保存成功。',
      failed: '未确认云端是否已收到文件。请先检查已有媒资，再决定是否重试。',
      cancelled: topic.hasMedia ? '任务已取消，已返回的媒资编号仍可在任务列表复用。' : '任务已取消。若上传请求已经发出，云端结果仍需核对。',
      saved: '声音记录已保存。是否公开和字幕是否发布，需要分别查看作品状态。',
    };
    answer = explanations[topic.status];
    if (topic.inspection) answer += ` 最近核对：${topic.inspection}`;
    if (topic.status === 'saved' && id(topic.trackId)) link('查看声音', `/track/${topic.trackId}`);
  }
  return { title: topic.title, source, answer, actions };
}

export const pageHelp = shallowRef<{ topic: ComputedRef<SupportTopic>; trigger: HTMLElement; inspect: ComputedRef<(() => void) | undefined> } | null>(null);
export const supportPage = shallowRef<ComputedRef<{ path: string; title: string } | null> | null>(null);
export function useSupportPage(read: () => { path: string; title: string } | null) {
  const page = computed(read);
  supportPage.value = page;
  onScopeDispose(() => { if (supportPage.value === page) supportPage.value = null; });
}
export function usePageHelpTrigger(read: () => SupportTopic, inspection: () => (() => void) | undefined) {
  const topic = computed(read);
  const inspect = computed(inspection);
  onScopeDispose(() => { if (pageHelp.value?.topic === topic) pageHelp.value = null; });
  return (event: MouseEvent) => { if (event.currentTarget instanceof HTMLElement) pageHelp.value = { topic, trigger: event.currentTarget, inspect }; };
}
