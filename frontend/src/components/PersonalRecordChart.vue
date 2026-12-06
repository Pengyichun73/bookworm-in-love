<script setup lang="ts">
import { computed, useId } from 'vue';
import type { ProfileOverview } from '../api/user/interfaces';
import { personalMetricCount, personalMetrics } from '../utils/personalStatistics';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ overview: ProfileOverview | null }>();
const headingId = useId();
const entries = computed(() => personalMetrics.map(metric => ({ ...metric, count: personalMetricCount(props.overview, metric.key) })));
const scale = computed(() => Math.max(1, ...entries.value.map(item => item.count ?? 0)));
</script>

<template>
  <section class="record-chart" :aria-labelledby="headingId"><header><h2 :id="headingId">当前账号记录快照</h2><p>不同口径分别展示，可能重叠，不可相加。条长以本页最大已知记录数为参考，表示当前条数，不代表年度增长或占比。</p></header>
    <ul><li v-for="entry in entries" :key="entry.key"><div class="record-chart-label"><RouterLink :to="entry.to"><AppIcon :name="entry.icon" :size="16" />{{ entry.title }}<AppIcon name="ArrowUpRight" :size="13" /></RouterLink><strong>{{ entry.count === null ? '未知' : `${entry.count.toLocaleString('zh-CN')} 条` }}</strong></div><div class="record-chart-track" :class="{ unknown: entry.count === null }" aria-hidden="true"><span v-if="entry.count !== null" :style="{ transform: `scaleX(${entry.count / scale})` }"></span></div><p>{{ entry.definition }}</p></li></ul>
    <p class="record-chart-note">未知不等于 0。缺少来源、来源失败或返回无效计数时不绘制数值条；0 条记录正常显示为 0。</p>
  </section>
</template>

<style scoped>
.record-chart{padding:24px;border:1px solid var(--line);border-radius:var(--radius-panel);background:var(--surface-elevated);min-width:0}.record-chart h2{font-size:21px;letter-spacing:-.025em}.record-chart header p,.record-chart-note{font-size:12px;line-height:1.8;color:var(--muted);margin-top:10px}.record-chart ul{list-style:none;padding:0;margin:24px 0;display:grid;gap:22px}.record-chart-label{display:flex;align-items:center;justify-content:space-between;gap:14px}.record-chart-label a{display:inline-flex;align-items:center;gap:7px;font-size:13px}.record-chart-label a:hover{text-decoration:underline}.record-chart-label strong{font-size:18px;font-variant-numeric:tabular-nums;flex-shrink:0}.record-chart-track{height:7px;background:var(--input-bg);border-radius:999px;overflow:hidden;margin-top:12px}.record-chart-track span{display:block;width:100%;height:100%;transform-origin:left;background:var(--primary);border-radius:inherit}.record-chart-track.unknown{border:1px dashed var(--line);background:transparent}.record-chart li>p{font-size:11px;color:var(--muted);line-height:1.8;margin-top:8px}.record-chart-note{padding-top:15px;border-top:1px solid var(--line)}.record-chart a:focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:720px){.record-chart{padding:20px 16px}.record-chart-label{align-items:flex-start}.record-chart-label a{flex-wrap:wrap}.record-chart-label strong{font-size:16px}}
</style>
