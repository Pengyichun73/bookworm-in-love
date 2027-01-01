<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import type { Overview, Statistics } from '../api/study';
import { studyStatistics } from '../config';
import { useAuthStore } from '../stores/auth';
import { useStudySync } from '../stores/studySync';

const props = defineProps<{ report?: boolean }>();
const auth = useAuthStore(), sync = useStudySync();
const overview = ref<Overview>(), stats = ref<Statistics>();
const span = ref(7), loading = ref(false), error = ref('');
const status = { reported: '已统计', pending: '计算中', unknown: '暂无覆盖', incomplete: '部分覆盖', disabled: '未开启' };
const groups = ['independent','revealed'] as const;
const days = computed(() => stats.value?.days.slice().reverse() || []);
const rate = (group: Statistics['independent']) => group?.accuracy == null ? '暂无可计算成绩' : group.accuracy.toFixed(2) + '%';
function duration(ms: number | null) {
  if (ms == null) return '暂无覆盖';
  if (ms > 0 && ms < 1000) return '不足 1 秒';
  const seconds = Math.floor(ms / 1000);
  return (seconds >= 60 ? Math.floor(seconds / 60) + ' 分 ' : '') + seconds % 60 + ' 秒';
}
let version = 0;
async function refresh() {
  const id = ++version;
  overview.value = undefined; stats.value = undefined; error.value = '';
  if (!auth.isAuthenticated) return;
  loading.value = true;
  try {
    const api = sync.client();
    const data = await api.overview();
    if (version !== id) return;
    overview.value = data;
    if (!studyStatistics || !data.today?.enabled) return;
    const end = data.today.days[0]?.date;
    if (!props.report || !end) { stats.value = data.today; return; }
    const start = new Date(end + 'T00:00:00Z');
    start.setUTCDate(start.getUTCDate() - span.value + 1);
    const result = await api.statistics(start.toISOString().slice(0,10), end);
    if (version === id) stats.value = result;
  } catch (e) {
    if (version === id) error.value = e instanceof Error ? e.message : '学习统计暂不可用。';
  } finally { if (version === id) loading.value = false; }
}
let timer: ReturnType<typeof setTimeout> | undefined;
watch([() => auth.sessionRevision, () => auth.profile?.id, span], refresh, { immediate: true });
watch(() => sync.revision, () => {
  version++; stats.value = undefined; overview.value = undefined; loading.value = true;
  clearTimeout(timer); timer = setTimeout(refresh, 1200);
});
onBeforeUnmount(() => { version++; clearTimeout(timer); });
</script>

<template>
  <section class="study-report" aria-label="精听统计" :aria-busy="loading">
    <header>
      <h2>{{ report?'精听统计':'学习概览' }}</h2>
      <select v-if="report&&studyStatistics" v-model.number="span" aria-label="统计周期">
        <option v-for="n in [7,30,90]" :key="n" :value="n">近 {{ n }} 天</option>
      </select>
      <button :disabled="loading" @click="refresh">刷新</button>
    </header>
    <p v-if="loading" role="status">正在读取学习数据…</p>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <template v-if="overview">
      <p v-if="overview.reviews!=null">错句本 {{ overview.reviews }} 句　已掌握 {{ overview.mastered ?? '—' }} 句</p>
      <p v-else>{{ status[overview.status] }}</p>
    </template>
    <template v-if="stats?.enabled">
      <p>{{ report?'区间去重':'今天' }} · {{ status[stats.coverage || 'unknown'] }} · {{ stats.timezone }}</p>
      <div class="metrics">
        <div><small>完成句数</small><strong>{{ stats.completedCues ?? '—' }}</strong></div>
        <div v-for="g in groups" :key="g">
          <small>{{ g==='independent'?'独立听写':'看过答案' }}{{ stats[g]?' · '+stats[g]?.attempts+' 次':'' }}</small>
          <strong :class="{empty:stats[g]?.accuracy==null}">{{ rate(stats[g]) }}</strong>
        </div>
      </div>
      <template v-if="report">
        <details open>
          <summary>每日明细</summary>
          <ol>
            <li v-for="day in days" :key="day.date">
              <time :datetime="day.date">{{ day.date }}</time>
              <span v-if="day.status==='reported'">完成 {{ day.completedCues ?? '—' }} 句 · 复读 {{ day.completedRepeats ?? '—' }} 轮</span>
              <span v-else>{{ status[day.status] }}</span>
              <span>精听时长 · {{ day.timingStatus==='reported'?duration(day.eligibleWallMs):status[day.timingStatus] || '暂无覆盖' }}</span>
            </li>
          </ol>
        </details>
        <p>精听时长已包含在总收听时长中。复读轮次由客户端上报。成绩按有效字符加权，离线成果按首次受理日统计。缺失日期不计入汇总。</p>
      </template>
      <RouterLink v-else to="/listening-report">查看精听明细 →</RouterLink>
    </template>
  </section>
</template>

<style scoped>
.study-report{display:grid;gap:14px;padding:clamp(14px,3vw,24px);border-radius:16px;background:var(--surface-elevated);border:1px solid var(--line);min-width:0}
header,li{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
h2{font-size:20px;flex:1}
button,select{min-height:42px;border:1px solid var(--line);border-radius:12px;padding:6px 12px;background:var(--surface-elevated);color:var(--text);cursor:pointer}
p,small,li{color:var(--muted);font-size:14px;line-height:1.6;margin:0}
.metrics{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(145px,100%),1fr));gap:12px}
.metrics div{display:grid;align-content:start;gap:6px}
strong{font-size:24px;font-variant-numeric:tabular-nums}
strong.empty{font-size:15px;font-weight:500}
summary,a{cursor:pointer;font-weight:600;width:fit-content}
ol{margin-top:8px;max-height:310px;overflow:auto;padding:0}
li{padding:10px 0;border-top:1px solid var(--line);gap:4px 18px}
time{font-variant-numeric:tabular-nums;color:var(--text)}
li span:last-child{margin-left:auto}
@media(max-width:600px){li span:last-child{width:100%}.metrics{grid-template-columns:repeat(2,minmax(0,1fr))}}
</style>
