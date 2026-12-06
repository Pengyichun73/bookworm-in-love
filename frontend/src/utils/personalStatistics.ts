import type { ProfileOverview } from '../api/user/interfaces';

export const personalMetrics = [
  { key: 'subscriptions', section: 'subscriptions', title: '云端订阅', icon: 'Library', to: '/library?tab=remote', definition: '当前账号的 MongoDB 订阅记录条数。' },
  { key: 'collections', section: 'collections', title: '收藏声音', icon: 'Heart', to: '/activity?tab=collections', definition: '当前账号的 MongoDB 声音收藏记录条数。' },
  { key: 'listeningRecords', section: 'history', title: '声音断点记录', icon: 'History', to: '/activity?tab=history', definition: '可见且声音 ID 大于 0 的进度记录条数，不是播放次数或听完集数。' },
  { key: 'purchases', section: 'purchases', title: '已购内容', icon: 'ShieldCheck', to: '/library?tab=purchases', definition: '未删除的专辑与声音购买权益记录之和，不含 VIP，不是订单数或消费金额。' },
  { key: 'createdAlbums', section: 'creations', title: '创作专辑', icon: 'Mic', to: '/studio', definition: '当前账号未删除的专辑条数，包含非公开专辑。' },
] as const;

export type PersonalMetricKey = typeof personalMetrics[number]['key'];

export function personalMetricCount(overview: ProfileOverview | null, key: PersonalMetricKey): number | null {
  const metric = personalMetrics.find(item => item.key === key);
  if (!overview || !metric || !Array.isArray(overview.unavailableSections) || overview.unavailableSections.includes(metric.section)) return null;
  const count = overview.counts?.[key];
  return typeof count === 'number' && Number.isSafeInteger(count) && count >= 0 ? count : null;
}
