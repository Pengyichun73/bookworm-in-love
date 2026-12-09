<script setup lang="ts">
import { computed } from 'vue';
import type { MediaCard, RankingSnapshot } from '../../api/ai/interfaces';
import AiMediaArtwork from './AiMediaArtwork.vue';
import AppIcon from '../AppIcon.vue';
import { positiveIdentity, safeContentPath } from './navigation';

const props = defineProps<{ ranking: RankingSnapshot; mediaCards?: MediaCard[] }>();
const artwork = computed(() => new Map(props.mediaCards?.filter(card => card.kind === 'album').map(card => [card.id, card])));
const rows = computed(() => props.ranking.entries.map(entry => ({ ...entry, artwork: artwork.value.get(entry.albumId) || {
  kind: 'album' as const, id: entry.albumId, path: entry.path, title: entry.title, creator: entry.creator,
  meta: null, coverUrl: null, coverStatus: 'fallback' as const,
} })));
const dimensions: Record<string, string> = { playStatNum: '播放', subscribeStatNum: '订阅', buyStatNum: '购买', commentStatNum: '评论', hotScore: '热度' };
const destination = computed(() => positiveIdentity(props.ranking.categoryId) && Object.hasOwn(dimensions, props.ranking.dimension)
  ? { path: '/ranking', query: { category: props.ranking.categoryId, dimension: props.ranking.dimension } } : null);
const retrievedTime = computed(() => {
  const date = new Date(props.ranking.retrievedAt);
  return Number.isNaN(date.getTime()) ? '读取时间暂缺' : date.toLocaleString('zh-CN', { hour12: false });
});
function albumPath(path: string, id: number) {
  return positiveIdentity(id) && path === `/album/${id}` ? safeContentPath(path) : null;
}
</script>

<template>
  <section class="ai-ranking-card" aria-label="排行榜查询结果">
    <header><div><strong>{{ ranking.categoryName }} · {{ ranking.dimensionLabel }}</strong><small>查询于 {{ retrievedTime }}</small></div><RouterLink v-if="destination" :to="destination">查看榜单<AppIcon name="ArrowUpRight" :size="12" /></RouterLink></header>
    <p v-if="ranking.defaultCategory" class="scope">未指定分类，本次使用默认分类：{{ ranking.categoryName }}</p>
    <ol v-if="ranking.entries.length">
      <li v-for="entry in rows" :key="`${entry.albumId}-${entry.rank}`" class="ranking-row with-thumb">
        <span class="rank">{{ String(entry.rank).padStart(2, '0') }}</span>
        <AiMediaArtwork :card="entry.artwork" compact />
        <div class="rank-identity">
          <div><RouterLink v-if="albumPath(entry.path, entry.albumId)" :to="entry.path">{{ entry.title }}</RouterLink><strong v-else>{{ entry.title }}</strong><small v-if="entry.creator">{{ entry.creator }}</small></div>
        </div><small v-if="entry.value != null && Number.isFinite(entry.value)" class="ranking-value">{{ dimensions[ranking.dimension] || '指标' }} {{ entry.value.toLocaleString('zh-CN') }}</small>
      </li>
    </ol>
    <p v-else class="scope">当前没有可展示的榜单条目。</p>
  </section>
</template>

<style scoped>
.rank-identity { min-width: 0; }
.rank-identity > div { min-width: 0; }
.rank-identity a,.rank-identity strong,.rank-identity small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ranking-row.with-thumb { grid-template-columns: 26px 40px minmax(0,1fr) auto; align-items: center; gap: 10px; }
.ranking-row .ranking-value { white-space: nowrap; }
@container ai-panel (max-width:419px) { .ranking-row.with-thumb { grid-template-columns: 24px 36px minmax(0,1fr); } .ranking-row.with-thumb .ranking-value { grid-column: 3; justify-self: start; margin-top: 4px; } }
.ai-ranking-card{display:flex;flex-direction:column;align-items:stretch;gap:10px;min-width:0;border:1px solid var(--border-subtle);border-radius:var(--radius-md);padding:14px;margin-top:10px;background:var(--surface-elevated);line-height:var(--body-leading)}header{display:flex;align-items:flex-start;justify-content:space-between;gap:10px}header>div{min-width:0}header strong{display:block;overflow-wrap:anywhere;font-size:calc(14px * var(--font-scale,1));font-weight:700}header small{display:block;margin-top:4px;font-size:12px;color:var(--muted);font-variant-numeric:tabular-nums}header a{display:flex;align-items:center;gap:3px;font-size:12px;color:var(--primary);white-space:nowrap}.scope{font-size:12px;color:var(--muted);padding:6px 10px;border-radius:6px;background:rgba(255,255,255,.04);margin:0}ol{list-style:none;padding:0;margin:0;display:grid;gap:10px}li{display:grid;grid-template-columns:30px minmax(0,1fr) auto;align-items:start;gap:10px;border-top:1px solid var(--line);padding-top:10px}.rank{font-size:19px;font-variant-numeric:tabular-nums;font-weight:600;color:var(--muted)}li>div{min-width:0}li a,li strong{font-size:calc(14px * var(--font-scale,1));overflow-wrap:anywhere}li small{display:block;font-size:12px;color:var(--muted);margin-top:4px}.ranking-value{padding:5px 8px;border-radius:999px;background:var(--surface-base);text-align:right;font-variant-numeric:tabular-nums}a:hover{text-decoration:underline}a:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}@container ai-panel (max-width:410px){li{grid-template-columns:30px minmax(0,1fr)}.ranking-value{grid-column:2;justify-self:start}header{flex-wrap:wrap}}
</style>
