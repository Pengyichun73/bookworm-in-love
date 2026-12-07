<script setup lang="ts">
import { ref } from 'vue';
import { internalRequest, validId, type Row } from './types';
import DataTable from './DataTable.vue';
defineProps<{ writable: boolean; blocked: boolean }>();
const emit = defineEmits<{ action: [label: string, path: string, method: string, body: object] }>();
const runId = ref('');
const report = ref<{ run: Row; reviewed: Row; cases: Row[]; note: string } | null>(null);
const error = ref('');
const loading = ref(false);
const prepared = ref<Record<string, unknown> | null>(null);
const allowModels = ref(false);
const maxProviderCalls = ref(6);
const review = ref('');
async function load() {
  const id = Number(runId.value); if (!validId(id)) { error.value = '请输入真实批次ID'; return; }
  loading.value = true; error.value = '';
  try { report.value = await internalRequest(`/api/ai/eval/${id}/report`); }
  catch (failure) { report.value = null; error.value = failure instanceof Error ? failure.message : '读取失败'; }
  finally { loading.value = false; }
}
async function choose(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0]; if (!file) return;
  try {
    if (file.size > 256 * 1024) throw new Error('批次文件不能超过256 KiB');
    const data = JSON.parse(await file.text());
    if (!data || typeof data.datasetVersion !== 'string' || !Array.isArray(data.cases) || data.cases.length < 1 || data.cases.length > 100) throw new Error('文件需包含datasetVersion和1至100条cases');
    if (data.cases.some((item: Record<string, unknown>) => item.userId != null || typeof item.question !== 'string' || typeof item.caseId !== 'string')) throw new Error('不得指定私人用户ID，题目需有caseId和question');
    prepared.value = { datasetVersion: data.datasetVersion, cases: data.cases };
    error.value = ''; allowModels.value = false;
  } catch (failure) { prepared.value = null; error.value = failure instanceof Error ? failure.message : '格式错误'; }
  finally { input.value = ''; }
}
function submitBatch() {
  if (prepared.value) emit('action', `运行评价批次（${allowModels.value ? '允许按需模型调用，会产生费用' : '禁止模型调用'}）`, '/api/ai/eval/run', 'POST', { ...prepared.value, allowModelCalls: allowModels.value, maxProviderCalls: maxProviderCalls.value });
}
function submitReview() {
  const id = Number(runId.value);
  try {
    if (!validId(id)) throw new Error('请输入批次ID');
    const body = JSON.parse(review.value);
    if (!body || typeof body.caseId !== 'string' || typeof body.note !== 'string' || !body.note.trim()) throw new Error('请填写真实caseId、判断依据及证据单元');
    emit('action', `保存批次 ${id} 的人工证据判分`, `/api/ai/eval/${id}/review`, 'POST', body);
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '标注格式错误'; }
}
</script>
<template><section><h2>评价批次与人工审核</h2><p class="boundary">100条候选题不是现成金标。先核对合法证据、版本和预期行为，未绑定题不得直接当成正确率样本。该页不自动发起请求或模型调用。</p><p v-if="error" class="error" role="alert">{{ error }}</p><div class="filters"><input v-model="runId" placeholder="真实评价批次 ID" aria-label="评价批次ID" /><button :disabled="loading" @click="load">读取批次与人工报告</button></div><template v-if="report"><p class="muted">{{ report.note }}</p><DataTable :rows="[report.reviewed]" :columns="[{key:'reviewedCases',label:'已复核题数'},{key:'answerCases',label:'答案判分分母'},{key:'answerAccuracy',label:'人工答案正确率'},{key:'citationCases',label:'引用判分分母'},{key:'citationCorrectness',label:'人工引用正确率'},{key:'refusalCases',label:'拒答判分分母'},{key:'refusalCorrectness',label:'拒答正确率'}]" /><DataTable :rows="report.cases" :columns="[{key:'case_id',label:'题号'},{key:'question',label:'问题'},{key:'answer',label:'实际回答'},{key:'latency_ms',label:'耗时ms'},{key:'note',label:'人工依据'}]" /></template><h3>准备执行已审核批次</h3><label class="file-button">读取本地批次JSON<input type="file" accept=".json,application/json" @change="choose" /></label><p v-if="prepared" class="muted">已读取 {{ prepared.datasetVersion }}；尚未提交。</p><label class="checkbox"><input v-model="allowModels" type="checkbox" />本次明确允许真实模型调用（最多100题、每题最多6次调用；执行前自行确认金额预算）</label><button :disabled="!writable || blocked || !prepared" @click="submitBatch">准备运行，不自动执行</button><h3>人工标注留档</h3><p class="muted">输入caseId、可为空的answerCorrect/citationCorrect/refusalCorrect/toolCorrect、unsupportedClaims、totalClaims、goldUnits、rankedUnits、k、note。空判定表示N/A，不按关键词自动填写。证据ID应包含版本，不能使用未经审核的候选或将不同K混在一批。</p><textarea v-model="review" rows="8" maxlength="30000" aria-label="人工判分JSON" /><button :disabled="!writable || blocked || !review.trim()" @click="submitReview">准备保存人工判分</button></section></template>
