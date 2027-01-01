<script setup lang="ts">
import { computed, ref } from 'vue';
import DataTable from './DataTable.vue';
import LiveRecords from './LiveRecords.vue';
import EvaluationPanel from './EvaluationPanel.vue';
import { internalRequest, readSnapshot, sourceKinds, sourceStatus, validId, type Document, type Metrics, type Row, type Snapshot } from './types';

declare const __AI_OPS_WRITES__: boolean;
const writable = __AI_OPS_WRITES__;
const tab = ref('overview');
const tabs = [['overview', '同步概览'], ['documents', 'FAQ 维护'], ['sources', '来源与版本'], ['tasks', '任务与失败'], ['feedback', '反馈与知识缺口'], ['evaluation', '质量评价']];
const metrics = ref<Metrics | null>(null);
const documents = ref<Document[] | null>(null);
const snapshot = ref<Snapshot | null>(null);
const loading = ref(false);
const error = ref('');
const notice = ref('');
const refreshedAt = ref('');
const filter = ref('');
const kind = ref('');
const busy = ref(false);
const uncertain = ref(false);
const acknowledged = ref(false);
const confirmation = ref('');
const pendingAction = ref<{ label: string; path: string; method: string; body?: object } | null>(null);
const editor = ref<{ id: number | null; title: string; category: string; content: string; status: string } | null>(null);
const refreshKind = ref('faq');
const sourceId = ref('');
const sourceReading = ref(false);
const sourceReport = ref('');
let readVersion = 0;
const filteredDocuments = computed(() => documents.value?.filter(item => `${item.title} ${item.category || ''} ${item.id}`.toLowerCase().includes(filter.value.toLowerCase())) || []);
const sources = computed(() => (snapshot.value?.sources || []).filter(row => (!kind.value || row.source_kind === kind.value) && `${row.title || ''} ${row.source_id}`.includes(filter.value)));
const feedback = computed(() => snapshot.value?.feedback || []);
const negativeFeedback = computed(() => feedback.value.filter(row => row.helpful === 0));
const queueCount = (state: string) => metrics.value?.queue?.find(row => row.state === state)?.jobs ?? '—';
const sourceColumns = [{ key: 'source_kind', label: '来源' }, { key: 'source_id', label: '来源 ID' }, { key: 'title', label: '标题' }, { key: 'desired_revision', label: '期望版本' }, { key: 'active_revision', label: '有效版本' }, { key: 'state', label: '期望版本状态' }, { key: 'withdrawn', label: '已撤回' }, { key: 'source_time', label: '来源变更时间' }];
const taskColumns = [{ key: 'id', label: '版本 ID' }, { key: 'source_kind', label: '来源' }, { key: 'source_id', label: '来源 ID' }, { key: 'state', label: '构建状态' }, { key: 'attempts', label: '尝试次数' }, { key: 'cleanup_state', label: '清理状态' }, { key: 'last_error', label: '错误类型' }];
const feedbackColumns = [{ key: 'id', label: '反馈 ID' }, { key: 'question', label: '原问题' }, { key: 'reason', label: '反馈原因' }, { key: 'trace_id', label: '追溯号' }, { key: 'create_time', label: '记录时间' }];

async function refresh() {
  if (loading.value || busy.value) return;
  loading.value = true; error.value = '';
  const result = await Promise.allSettled([
    internalRequest<Metrics>('/api/ai/kb/metrics'), internalRequest<Document[]>('/api/ai/kb/documents'),
  ]);
  metrics.value = result[0].status === 'fulfilled' ? result[0].value : null;
  documents.value = result[1].status === 'fulfilled' && Array.isArray(result[1].value) ? result[1].value : null;
  error.value = result.filter(item => item.status === 'rejected').map(item => item.status === 'rejected' && item.reason instanceof Error ? item.reason.message : '读取失败').join('；');
  refreshedAt.value = new Date().toLocaleString('zh-CN', { hour12: false });
  loading.value = false;
}

async function importSnapshot(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) return;
  error.value = '';
  try { snapshot.value = await readSnapshot(file); notice.value = '本地快照已读取，未上传或写入数据库。快照不代表当前实时状态。'; }
  catch (failure) { error.value = failure instanceof Error ? failure.message : '快照读取失败'; }
  finally { input.value = ''; }
}

function prepare(label: string, path: string, method: string, body?: object) {
  if (!writable || busy.value || uncertain.value) return;
  pendingAction.value = { label, path, method, body };
  confirmation.value = ''; acknowledged.value = false; error.value = ''; notice.value = '';
}

function edit(document?: Document) {
  editor.value = document ? { id: document.id, title: document.title, category: document.category || '', content: document.content || '', status: document.status }
    : { id: null, title: '', category: '', content: '', status: 'active' };
}

function prepareSave() {
  const value = editor.value;
  if (!value || !value.title.trim() || !value.content.trim()) return;
  prepare(value.id === null ? '新建公共 FAQ 并暂存来源' : `更新 FAQ ${value.id} 并暂存来源`,
    `/api/ai/kb/documents${value.id === null ? '' : '/' + value.id}`, value.id === null ? 'POST' : 'PUT',
    { title: value.title.trim(), category: value.category.trim(), content: value.content, status: value.status });
}

function prepareRefresh() {
  const id = Number(sourceId.value);
  if (!validId(id) || !sourceKinds.includes(refreshKind.value)) { error.value = '请输入有效来源类型和正整数 ID'; return; }
  prepare(`回源暂存 ${refreshKind.value} ${id}`, `/api/ai/kb/sources/${refreshKind.value}/${id}/refresh`, 'POST');
}

async function readSource(type: string, id: number) {
  const version = ++readVersion;
  sourceReport.value = '';
  if (!validId(id) || !sourceKinds.includes(type)) {
    sourceReading.value = false;
    sourceReport.value = '请输入有效来源类型和正整数 ID。';
    return;
  }
  sourceReading.value = true;
  const label = `${type} #${id}`;
  try {
    const rows = await internalRequest<Row[]>(`/api/ai/kb/sources?kind=${type}&sourceId=${id}&page=1&size=1`);
    if (version !== readVersion) return;
    const row = rows.find(item => item.source_kind === type && Number(item.source_id) === id);
    sourceReport.value = row
      ? `${label} · ${sourceStatus(row)} · 期望版本 ${row.desired_revision ?? '—'} · 有效版本 ${row.active_revision ?? '—'} · 读取于 ${new Date().toLocaleTimeString('zh-CN')}`
      : `${label} 暂未读到对应的公开来源记录。`;
  } catch {
    if (version === readVersion) sourceReport.value = `${label} 状态读取失败，请重新查询状态。此次读取不会重发写操作。`;
  } finally {
    if (version === readVersion) sourceReading.value = false;
  }
}

function prepareRetry(id: unknown) {
  if (!validId(id)) return;
  prepare(`请求重试版本 ${id}`, `/api/ai/kb/revisions/${id}/retry`, 'POST');
}

async function execute() {
  const action = pendingAction.value;
  if (!action || !writable || busy.value || uncertain.value || !acknowledged.value || confirmation.value !== '确认') return;
  readVersion++;
  sourceReading.value = false;
  sourceReport.value = '';
  busy.value = true; error.value = ''; pendingAction.value = null;
  try {
    const saved = await internalRequest<unknown>(action.path, action.method, action.body);
    notice.value = `${action.label}已受理，请以回读的记录为准。`;
    const refreshTarget = action.path.match(/^\/api\/ai\/kb\/sources\/([a-z]+)\/(\d+)\/refresh$/);
    const documentTarget = action.path.match(/^\/api\/ai\/kb\/documents(?:\/(\d+))?$/);
    if (documentTarget) editor.value = null;
    if (refreshTarget || documentTarget) {
      const createdId = saved && typeof saved === 'object' && 'id' in saved ? saved.id : null;
      const id = Number(refreshTarget?.[2] ?? documentTarget?.[1] ?? createdId);
      if (validId(id)) {
        refreshKind.value = refreshTarget?.[1] ?? 'faq';
        sourceId.value = String(id);
        void readSource(refreshKind.value, id);
      }
    }
  } catch (failure) {
    uncertain.value = true;
    error.value = failure instanceof Error ? failure.message : '写入结果无法确认';
  } finally { busy.value = false; }
}

function releaseUncertain() {
  if (!window.confirm('请确认已经查看相关来源、版本或 FAQ，核对上一次操作是否已完成。释放锁定不会自动重试；仍无法确认时请选择取消。')) return;
  uncertain.value = false;
  notice.value = '已由本机操作者确认完成核对，允许准备下一次操作。';
}
</script>

<template>
  <main>
    <header class="masthead"><div><span class="eyebrow">BOOKWORM · LOCAL OPERATIONS</span><h1>知识运营工作台</h1><p>本机内网工具 · 不属于正式站点 · 不自动调用模型</p></div><span class="mode">{{ writable ? '已允许受控写操作' : '只读模式' }}</span></header>
    <div class="toolbar"><button :disabled="loading || busy" @click="refresh">{{ loading ? '读取中…' : '读取内网记录' }}</button><label class="file-button">导入本地只读快照<input type="file" accept="application/json,.json" @change="importSnapshot" /></label><button v-if="snapshot" class="quiet" @click="snapshot = null">清除快照</button><span>{{ refreshedAt ? `接口读取尝试：${refreshedAt}` : '尚未请求接口' }}</span></div>
    <p class="boundary">来源、版本和反馈支持实时读取。导入的快照仅供本机对照。读取不会触发重建。FAQ 列表可能包含私有文档，请勿将内容复制到公网或模型。</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p><p v-if="notice" class="notice" role="status">{{ notice }}</p>
    <p v-if="sourceReport || sourceReading" class="notice" role="status">{{ sourceReading ? '正在读取来源版本…' : sourceReport }}</p>
    <div v-if="uncertain" class="uncertain"><strong>上一次写操作待核对，已阻止再次写入。</strong><p>先读取 FAQ/指标，并在需要时重新导出来源快照；禁止直接重复创建。</p><button @click="releaseUncertain">我已检查记录</button></div>
    <nav aria-label="运营页面"><button v-for="item in tabs" :key="item[0]" :aria-current="tab === item[0] ? 'page' : undefined" @click="tab = item[0]; filter = ''">{{ item[1] }}</button></nav>

    <section v-if="tab === 'overview'"><h2>同步概览</h2><p class="muted">来自既有 metrics 接口；不是服务健康检查或答案准确率评价。</p>
      <div class="stats"><article v-for="state in ['pending','working','active','dead']" :key="state"><span>{{ state }}</span><strong>{{ queueCount(state) }}</strong></article></div>
      <p v-if="!metrics" class="empty">尚无可用指标，请主动读取内网记录。</p>
      <template v-else><h3>积压与清理</h3><DataTable :rows="metrics.lag || []" :columns="[{ key: 'source_kind', label: '来源' }, { key: 'sources', label: '待切换来源数' }, { key: 'maxPendingLagSeconds', label: '最大等待秒数' }]" /><DataTable :rows="metrics.cleanup || []" :columns="[{ key: 'cleanup_state', label: '清理状态' }, { key: 'revisions', label: '版本数' }]" /><h3>请求用量与延迟</h3><DataTable :rows="metrics.answers || []" :columns="[{ key: 'requests', label: '今日请求' }, { key: 'retrievalRequests', label: '检索请求' }, { key: 'retrievalHitRequests', label: '有引用请求' }, { key: 'unknownCostRequests', label: '费用未知请求' }, { key: 'avgKnownEstimatedCost', label: '已知费用平均估算' }]" /><DataTable :rows="metrics.answerLatency || []" :columns="[{ key: 'p50Ms', label: '完整回答 P50 ms' }, { key: 'p95Ms', label: '完整回答 P95 ms' }]" /><p class="muted">{{ metrics.note }} 指标缓冲 {{ metrics.pendingMetricSamples ?? '—' }}；丢失样本 {{ metrics.droppedMetricSamples ?? '—' }}。空费用不等于免费，引用非空不等于召回正确。</p></template>
    </section>

    <section v-else-if="tab === 'documents'"><div class="section-heading"><h2>FAQ 维护</h2><button :disabled="!writable || uncertain || busy" @click="edit()">新建 FAQ</button></div><p class="muted">当前接口最多返回 200 条，筛选仅作用于已加载列表。文档版本不是 Qdrant 的有效版本。停用使用既有更新接口，不提供删除或全量重建按钮。</p><input v-model="filter" class="search" placeholder="筛选已加载的标题、分类或 ID" aria-label="筛选 FAQ" />
      <p v-if="documents === null" class="empty">未取得 FAQ 列表，不能将它视为零文档。</p>
      <div v-for="document in filteredDocuments" :key="document.id" class="document"><div><strong>{{ document.title }}</strong><p class="muted">ID {{ document.id }} · {{ document.category || '未分类' }} · 文档 v{{ document.version }} · {{ document.status }}</p></div><button :disabled="!writable || uncertain || busy" @click="edit(document)">编辑 / 停用</button><details><summary>查看现有正文</summary><pre>{{ document.content }}</pre></details></div><p v-if="documents && !filteredDocuments.length" class="empty">已加载范围内没有匹配文档。</p>
      <form v-if="editor" class="editor" @submit.prevent="prepareSave"><h3>{{ editor.id === null ? '新建公共 FAQ' : `编辑 FAQ ${editor.id}` }}</h3><p class="boundary">填写实际来源依据和适用范围；禁止个人订单、余额、用户隐私和未经授权正文。active 不代表已审核或已向量化。已有文档的私人所有者/关联字段保持不变。</p><label>标题<input v-model="editor.title" maxlength="200" required /></label><label>分类<input v-model="editor.category" maxlength="50" /></label><label>正文<textarea v-model="editor.content" maxlength="100000" rows="12" required /></label><label v-if="editor.id !== null">来源状态<select v-model="editor.status"><option value="active">active</option><option value="inactive">inactive（停用）</option></select></label><div class="actions"><button type="submit" :disabled="busy || uncertain">准备保存</button><button type="button" class="quiet" @click="editor = null">关闭编辑</button></div></form>
    </section>

    <section v-else-if="tab === 'sources'">
      <h2>来源与版本</h2>
      <p class="muted">查询按类型和 ID 精确读取。声音资料与审核字幕共用声音 ID，分别维护版本。</p>
      <div class="filters">
        <select v-model="refreshKind" aria-label="目标来源类型">
          <option v-for="type in sourceKinds" :key="type" :value="type">{{ type }}</option>
        </select>
        <input v-model="sourceId" inputmode="numeric" placeholder="真实来源 ID" aria-label="真实来源 ID" />
        <button :disabled="busy || sourceReading" @click="readSource(refreshKind, Number(sourceId))">查询版本</button>
        <button class="quiet" :disabled="!writable || busy || uncertain || sourceReading" @click="prepareRefresh">准备暂存</button>
      </div>
      <p class="muted">暂存只回读已有来源。启用工作器后可能产生 Embedding 费用。暂存后会自动查询一次版本，来源撤回后仍需清理旧索引。</p>
      <template v-if="snapshot">
        <h3>历史快照</h3>
        <p class="muted">生成于 {{ snapshot.generatedAt }}，最多 500 条来源。</p>
        <div class="filters">
          <select v-model="kind" aria-label="快照来源类型">
            <option value="">全部来源</option>
            <option v-for="type in sourceKinds" :key="type" :value="type">{{ type }}</option>
          </select>
          <input v-model="filter" aria-label="筛选快照来源" placeholder="来源 ID 或标题" />
        </div>
        <DataTable :rows="sources" :columns="sourceColumns" empty="历史快照范围内无匹配来源" />
      </template>
    </section>


    <section v-else-if="tab === 'tasks'"><h2>任务与失败</h2><p class="muted">实时接口只提供最近 50 个失败记录；完整版本状态来自本地快照。状态变更可能早于当前页面。</p><h3>最近失败</h3><DataTable :rows="metrics?.recentFailures || []" :columns="taskColumns" :empty="metrics ? '接口返回的最近失败列表为空，不代表全部历史成功' : '尚未读取失败记录'" /><div v-for="row in metrics?.recentFailures || []" :key="String(row.id)" class="retry"><span>版本 {{ row.id }} · {{ row.last_error || row.state }}</span><button :disabled="!writable || busy || uncertain || row.last_error === 'document_too_large'" @click="prepareRetry(row.id)">准备重试</button></div><p class="muted">document_too_large 必须先修订来源。重试只重新排队，可能产生费用；不保证索引完成，不提供批量重试。</p><h3>版本快照</h3><DataTable :rows="snapshot?.revisions || []" :columns="taskColumns" :empty="snapshot ? '本次快照范围没有版本记录' : '尚未导入版本快照'" /></section>

    <section v-else-if="tab === 'feedback'"><h2>负面反馈与知识缺口</h2><p class="muted">实时反馈及人工处理在下方读取与维护，处理结果持久化到独立记录，不改原始用户反馈。</p><template v-if="snapshot"><p class="muted">历史快照共 {{ feedback.length }} 条反馈，其中 {{ negativeFeedback.length }} 条待改进，不代表全站问题量或准确率。</p><DataTable :rows="negativeFeedback" :columns="feedbackColumns" empty="本次快照范围内没有负面反馈" /></template><ol class="checklist"><li>结合原问题、追溯号和当前事实区分资料缺失、歧义、来源过期及权限拒答。</li><li>修订公共 FAQ 后记录真实来源 ID 与依据，不将私人数据写入共享知识。</li><li>处理状态由维护者明确确认，不自动归类或标记已解决。</li></ol></section>

    <EvaluationPanel v-else-if="tab === 'evaluation'" :writable="writable" :blocked="busy || uncertain" @action="prepare" />

    <section v-if="tab === 'sources' || tab === 'tasks' || tab === 'feedback'"><h2>实时内网记录</h2><p class="muted">由管理密钥保护，不经公网路由。上方快照仅为历史辅助材料，不能替代这里的当前记录。反馈处理状态通过独立记录持久化。</p><LiveRecords :kind="tab === 'tasks' ? 'revisions' : tab === 'sources' ? 'sources' : 'feedback'" :writable="writable" :blocked="busy || uncertain" @action="prepare" /></section>

    <section v-if="pendingAction" class="confirmation" aria-labelledby="confirm-title"><h2 id="confirm-title">确认操作：{{ pendingAction.label }}</h2><p>这会变更知识或任务状态。工作器开启时可能触发付费 Embedding。请先检查真实来源、权利和现有记录，避免重复创建。</p><label class="checkbox"><input v-model="acknowledged" type="checkbox" />已核对记录与来源，并确认有权执行</label><label>输入“确认”<input v-model="confirmation" autocomplete="off" /></label><div class="actions"><button :disabled="confirmation !== '确认' || !acknowledged || busy || uncertain" @click="execute">执行这一次操作</button><button class="quiet" @click="pendingAction = null">取消</button></div></section>
  </main>
</template>
