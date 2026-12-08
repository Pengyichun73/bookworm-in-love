<script setup lang="ts">
import { computed } from 'vue';
import type { RankingSnapshot } from '../../api/ai/interfaces';
import AppIcon from '../AppIcon.vue';
import { positiveIdentity, safeContentPath } from './navigation';

const props = defineProps<{ ranking: RankingSnapshot }>();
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
  <section class="ranking-card" aria-label="排行榜查询结果">
    <header><strong>{{ ranking.categoryName }} · {{ ranking.dimensionLabel }}</strong><RouterLink v-if="destination" :to="destination">查看榜单<AppIcon name="ArrowUpRight" :size="12" /></RouterLink></header>
    <small>查询于 {{ retrievedTime }}</small>
    <p v-if="ranking.defaultCategory" class="scope">未指定分类，本次使用默认分类：{{ ranking.categoryName }}</p>
    <ol v-if="ranking.entries.length">
      <li v-for="entry in ranking.entries" :key="`${entry.albumId}-${entry.rank}`">
        <span class="rank">{{ String(entry.rank).padStart(2, '0') }}</span>
        <div><RouterLink v-if="albumPath(entry.path, entry.albumId)" :to="entry.path">{{ entry.title }}</RouterLink><strong v-else>{{ entry.title }}</strong><small v-if="entry.creator">{{ entry.creator }}</small></div><small v-if="entry.value != null && Number.isFinite(entry.value)" class="ranking-value">{{ dimensions[ranking.dimension] || '指标' }} {{ entry.value.toLocaleString('zh-CN') }}</small>
      </li>
    </ol>
    <p v-else class="scope">当前没有可展示的榜单条目。</p>
  </section>
</template>

<style scoped>
.ranking-card{border:1px solid var(--line);border-radius:12px;padding:13px;margin-top:10px;background:var(--raised)}header{display:flex;align-items:center;justify-content:space-between;gap:10px;font-size:12px}header strong{overflow-wrap:anywhere;min-width:0}header a{display:flex;align-items:center;gap:3px;font-size:10px;color:var(--primary);white-space:nowrap}.ranking-card>small{display:block;font-size:10px;color:var(--muted);margin-top:7px}.scope{font-size:10px;color:var(--muted);line-height:1.7;margin:8px 0 0}ol{list-style:none;padding:0;margin:10px 0 0;display:grid;gap:10px}li{display:flex;align-items:flex-start;gap:10px;border-top:1px solid var(--line);padding-top:10px}.rank{font-size:19px;font-variant-numeric:tabular-nums;font-weight:600;color:var(--primary);line-height:1.4}li>div{min-width:0}li a,li strong{font-size:12px;line-height:1.7;overflow-wrap:anywhere}li small{display:block;font-size:10px;color:var(--muted);margin-top:4px}a:hover{text-decoration:underline}a:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.ranking-card{background:var(--surface-elevated)}li{display:grid;grid-template-columns:28px minmax(0,1fr) auto;align-items:start}.rank{color:var(--muted)}.ranking-card .ranking-value{padding:5px 8px;border-radius:999px;background:var(--surface-base);text-align:right;font-size:12px;font-variant-numeric:tabular-nums}li a,li strong{font-size:14px}li small,.ranking-card>small,.scope,header a{font-size:12px}@container ai-panel (max-width:410px){li{grid-template-columns:28px minmax(0,1fr)}.ranking-card .ranking-value{grid-column:2;justify-self:start}}
</style>
