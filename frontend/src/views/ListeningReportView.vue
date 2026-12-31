<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { user } from '../api';
import type { ProfileOverview } from '../api/user/interfaces';
import { useAuthStore } from '../stores/auth';
import { isDemoMode, studyStatistics } from '../config';
import StudyStatistics from '../components/StudyStatistics.vue';
import { formatTime } from '../utils/storage';
import AppIcon from '../components/AppIcon.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import PersonalRecordChart from '../components/PersonalRecordChart.vue';
import ListeningActivityChart from '../components/ListeningActivityChart.vue';
import { listeningService, type ListeningStatistics } from '../api/listening';

const auth = useAuthStore();
const overview = ref<ProfileOverview | null>(null);
const loading = ref(false);
const error = ref('');
const receivedAt = ref<number | null>(null);
let generation = 0;
let controller: AbortController | undefined;
const statistics = ref<ListeningStatistics | null>(null);
const statisticsError = ref('');
const connected = computed(() => !isDemoMode && auth.isAuthenticated);
const recentAvailable = computed(() => overview.value && Array.isArray(overview.value.recentListens) && !overview.value.unavailableSections.includes('recentListens'));
const recent = computed(() => recentAvailable.value ? overview.value!.recentListens : []);
const coverage = [
  { label: '年度实际收听时长', explanation: '现有断点只表示最后位置，不能相加计算全年收听。' },
  { label: '每日趋势与年度热力图', explanation: '尚未采集独立的播放时间区间，未知日期不画成零值。' },
  { label: '听完集数与全书完成率', explanation: '拖到末尾或存在进度记录，都不能证明完整听完。' },
];

async function load() {
  const request = ++generation;
  controller?.abort();
  overview.value = null; receivedAt.value = null; error.value = ''; loading.value = false; statistics.value = null; statisticsError.value = '';
  if (!connected.value) return;
  const operation = new AbortController(); controller = operation; loading.value = true;
  const session = { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined };
  const year = new Date().getFullYear();
  void listeningService.statistics(`${year}-01-01`, `${year}-12-31`, { signal: operation.signal, session }).then(response => {
    if (request === generation) statistics.value = response.data;
  }).catch(failure => { if (request === generation && !operation.signal.aborted) statisticsError.value = failure instanceof Error ? failure.message : '上报统计暂不可用'; });
  try {
    const response = await user.getProfileOverview({ signal: operation.signal, session });
    if (request !== generation || operation.signal.aborted) return;
    overview.value = response.data; receivedAt.value = Date.now();
  } catch (failure) {
    if (request === generation && !operation.signal.aborted) error.value = failure instanceof Error ? failure.message : '账号记录暂时无法读取。';
  } finally { if (request === generation) { loading.value = false; controller = undefined; } }
}

function time(value: number | null) { return typeof value === 'number' && Number.isFinite(value) && value >= 0 ? formatTime(value) : '未知'; }
function date(value: string | null) { const timestamp = value ? new Date(value).getTime() : NaN; return Number.isFinite(timestamp) ? new Date(timestamp).toLocaleString('zh-CN') : '更新时间未知'; }
watch([() => auth.token, () => auth.profile?.id, connected], () => { void load(); }, { immediate: true, flush: 'sync' });
onBeforeUnmount(() => { generation++; controller?.abort(); });
</script>

<template>
  <div class="listening-report">
    <header class="report-heading"><div><span class="eyebrow">YOUR LISTENING RECORDS</span><h1>你的收听记录报告</h1><p>回看当前账号留下的记录。这里的快照不按年度筛选，也不是全年收听统计。</p></div><RouterLink class="secondary-button" to="/profile"><AppIcon name="User" :size="16" />个人主页</RouterLink></header>
    <section v-if="!connected" class="report-guest"><AppIcon name="BarChart3" :size="36" /><h2>登录后查看自己的账号记录</h2><p>{{ isDemoMode ? '离线展示没有账号数据，不使用示例数字或曲线填充报告。' : '本页只读取当前登录账号的云端记录，不把浏览器共享历史计入个人报告。' }}</p><RouterLink class="primary-button" to="/login?redirect=/listening-report">登录 / 注册<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
    <template v-else>
      <div class="report-refresh"><span>{{ loading ? '正在读取当前账号记录…' : receivedAt ? `本页接收于 ${new Date(receivedAt).toLocaleString('zh-CN')}` : '尚未取得云端资料' }}</span><button type="button" class="secondary-button" :disabled="loading" @click="load"><AppIcon :name="loading ? 'LoaderCircle' : 'RotateCw'" :size="15" />重新读取</button></div>
      <p v-if="error" class="error-panel" role="alert">{{ error }} 读取失败不表示记录为零。</p>
      <p v-if="overview?.unavailableSections.length" class="soft-note" role="status">部分数据源暂不可用，对应指标显示未知。可以重新读取，未使用本地历史补算。</p>
      <ContentSkeleton v-if="loading" variant="rows" :count="5" label="正在读取账号记录快照" />
      <PersonalRecordChart v-else :overview="overview" />
      <ListeningActivityChart v-if="statistics?.enabled" :statistics="statistics" />
      <StudyStatistics v-if="studyStatistics" report />
      <p v-if="statisticsError" class="soft-note" role="status">{{ statisticsError }}。上报统计未知，原账号记录仍独立展示。</p>
      <section class="report-recent" aria-labelledby="report-recent-title"><header><div><h2 id="report-recent-title">最近云端断点</h2><p>概览接口最多返回 12 条最近记录；时间是最后更新，不是首次收听或播放次数。按当前浏览器时区显示。</p></div><RouterLink to="/activity?tab=history" class="text-link">查看分页历史<AppIcon name="ArrowRight" :size="14" /></RouterLink></header>
        <ContentSkeleton v-if="loading" variant="rows" :count="3" label="正在读取最近云端断点" />
        <p v-else-if="!recentAvailable" class="report-empty" role="status">尚未取得可用的断点数据，不能判断是否存在记录。</p>
        <p v-else-if="!recent.length" class="report-empty">本次概览没有返回可展示的最近断点，不代表全年没有收听。</p>
        <ol v-else class="report-recent-list"><li v-for="item in recent" :key="item.trackId"><div><RouterLink :to="`/track/${item.trackId}`">{{ item.title }}</RouterLink><small>{{ item.albumTitle || '专辑信息未知' }} · {{ item.available ? '内容目录可用，播放仍需鉴权' : '内容暂不可用' }}</small></div><div><span>位置 {{ time(item.position) }} / 时长 {{ time(item.duration) }}</span><small>{{ date(item.updatedAt) }}</small></div></li></ol>
      </section>
      <section v-if="!statistics?.enabled" class="report-coverage" aria-labelledby="report-coverage-title"><header><span class="eyebrow">ANNUAL DATA COVERAGE</span><h2 id="report-coverage-title">年度报告的数据覆盖</h2><p>统计采集尚未启用或来源不可用。当前账号记录数不能替代某一年的时长或趋势。</p></header><div class="report-coverage-grid"><article v-for="item in coverage" :key="item.label"><h3>{{ item.label }}</h3><strong aria-label="尚未采集">—</strong><span>尚未采集</span><p>{{ item.explanation }}</p></article></div><p class="report-footnote">缺失历史不回填，不生成示例曲线、全年零值日历或虚构完成率。</p></section>
      <details class="report-method"><summary>这份报告如何读取数据</summary><p>记录快照复用个人主页概览接口。不同指标来自不同数据源，不保证为同一事务时点；本页接收时间仅说明浏览器何时收到响应。本页不保存历史快照，不提供同比、环比或年度增长推算。</p><p>本地收藏和本机历史是浏览器共享记录，不计入该账号报告；个人主页保留独立来源说明。查询失败、字段缺失或来源不可用显示未知，不将未知替换为 0。</p><RouterLink to="/profile">返回个人主页查看指标口径<AppIcon name="ArrowUpRight" :size="14" /></RouterLink></details>
    </template>
  </div>
</template>

<style scoped>
.listening-report{display:grid;gap:26px;max-width:1200px;margin-inline:auto;min-width:0}.report-heading{display:flex;align-items:flex-start;justify-content:space-between;gap:24px}.report-heading h1{font-size:clamp(28px,3.5vw,44px);line-height:1.25;letter-spacing:-.04em;margin:12px 0}.report-heading p,.report-guest p{font-size:13px;color:var(--muted);line-height:1.8}.report-heading>a{flex-shrink:0}.report-refresh{display:flex;align-items:center;justify-content:space-between;gap:14px;font-size:11px;color:var(--muted);font-variant-numeric:tabular-nums}.report-refresh button:disabled{opacity:.5;cursor:not-allowed}.report-guest{display:grid;justify-items:start;gap:18px;padding:30px;border:1px solid var(--line);border-radius:var(--radius-panel);background:var(--surface-elevated)}.report-guest>svg{color:var(--primary)}.report-guest h2{font-size:23px}.report-recent,.report-coverage,.report-method{padding:24px;border:1px solid var(--line);border-radius:var(--radius-panel);background:var(--surface-elevated);min-width:0}.report-recent>header{display:flex;justify-content:space-between;align-items:flex-start;gap:20px}.report-recent h2,.report-coverage h2{font-size:21px;letter-spacing:-.025em}.report-recent header p,.report-coverage header p,.report-footnote,.report-method p{font-size:12px;line-height:1.8;color:var(--muted);margin-top:10px}.report-recent header>a{display:flex;align-items:center;gap:6px;flex-shrink:0;font-size:12px}.report-empty{font-size:12px;color:var(--muted);padding:22px 0 0;line-height:1.8}.report-recent-list{list-style:none;margin:20px 0 0;padding:0}.report-recent-list li{display:flex;align-items:center;justify-content:space-between;gap:20px;padding:16px 0;border-top:1px solid var(--line);min-width:0}.report-recent-list li>div{min-width:0}.report-recent-list a{font-size:13px;overflow-wrap:anywhere}.report-recent-list a:hover{text-decoration:underline}.report-recent-list small{display:block;font-size:11px;line-height:1.8;color:var(--muted);margin-top:6px;overflow-wrap:anywhere}.report-recent-list li>div:last-child{font-size:12px;font-variant-numeric:tabular-nums;text-align:right;flex-shrink:0}.report-coverage h2{margin-top:12px}.report-coverage-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:14px;margin-top:22px}.report-coverage-grid article{padding:20px;background:var(--input-bg);border:1px dashed var(--line);border-radius:10px}.report-coverage-grid h3{font-size:13px;line-height:1.7}.report-coverage-grid strong{display:block;font-size:35px;font-variant-numeric:tabular-nums;color:var(--muted);margin:16px 0 8px}.report-coverage-grid span{font-size:11px;color:var(--muted)}.report-coverage-grid p{font-size:11px;line-height:1.8;color:var(--muted);margin-top:12px}.report-footnote{padding-top:16px;margin-top:20px;border-top:1px solid var(--line)}.report-method summary{font-size:13px;cursor:pointer}.report-method a{display:inline-flex;align-items:center;gap:6px;font-size:12px;margin-top:16px}.listening-report :is(a,button,summary):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:720px){.report-heading{flex-direction:column;gap:14px}.report-refresh{flex-wrap:wrap}.report-recent,.report-coverage,.report-method,.report-guest{padding:20px 16px}.report-coverage-grid{grid-template-columns:1fr}.report-recent>header{flex-wrap:wrap;gap:12px}.report-recent-list li{align-items:flex-start;flex-direction:column;gap:10px}.report-recent-list li>div:last-child{text-align:left;flex-shrink:1}.report-coverage-grid article{padding:18px}}
@media(min-width:721px){.report-recent-list small,.report-coverage-grid span,.report-coverage-grid p,.report-footnote,.report-refresh{font-size:12px;line-height:var(--body-leading,1.65)}}
</style>
