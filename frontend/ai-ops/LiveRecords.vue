<script setup lang="ts">
import { ref, watch } from 'vue';
import DataTable from './DataTable.vue';
import { internalRequest, sourceStatus, validId, type Row } from './types';
const props = defineProps<{ kind: 'sources' | 'revisions' | 'feedback'; writable: boolean; blocked: boolean }>();
const emit = defineEmits<{ action: [label: string, path: string, method: string, body: object] }>();
const rows = ref<Row[] | null>(null);
const page = ref(1);
const loading = ref(false);
const error = ref('');
const feedbackId = ref('');
const state = ref('reviewed');
const note = ref('');
const faqId = ref('');
let generation = 0;
watch(() => props.kind, () => { generation++; loading.value = false; page.value = 1; rows.value = null; error.value = ''; feedbackId.value = ''; faqId.value = ''; note.value = ''; });
async function load() {
  const version = ++generation;
  loading.value = true; error.value = ''; rows.value = null;
  try {
    const result = await internalRequest<Row[]>(`/api/ai/kb/${props.kind}?page=${page.value}&size=50`);
    if (version !== generation) return;
    rows.value = props.kind === 'sources' ? result.map(row => ({ ...row, statusLabel: sourceStatus(row) })) : result;
  }
  catch (failure) { if (version === generation) { rows.value = null; error.value = failure instanceof Error ? failure.message : '读取失败'; } }
  finally { if (version === generation) loading.value = false; }
}
function resolve() {
  const id = Number(feedbackId.value);
  const linked = faqId.value.trim() ? Number(faqId.value) : null;
  if (!validId(id) || linked !== null && !validId(linked) || !note.value.trim()) { error.value = '请填写有效反馈 ID、处理说明及可选公共 FAQ ID'; return; }
  emit('action', `记录反馈 ${id} 的处理结果`, `/api/ai/kb/feedback/${id}/resolution`, 'PUT', { state: state.value, note: note.value, faqId: linked });
}
const sourceColumns = [{ key: 'source_kind', label: '来源' }, { key: 'source_id', label: '来源 ID' }, { key: 'title', label: '标题' }, { key: 'statusLabel', label: '同步进度' }, { key: 'desired_revision', label: '期望版本' }, { key: 'active_revision', label: '有效版本' }, { key: 'state', label: '构建状态' }, { key: 'withdrawn', label: '撤回' }, { key: 'source_time', label: '来源时间' }, { key: 'synced_at', label: '最近切换时间' }];
const revisionColumns = [{ key: 'id', label: '版本 ID' }, { key: 'source_kind', label: '来源' }, { key: 'source_id', label: '来源 ID' }, { key: 'state', label: '构建状态' }, { key: 'attempts', label: '尝试' }, { key: 'cleanup_state', label: '清理状态' }, { key: 'last_error', label: '错误类型' }];
const feedbackColumns = [{ key: 'id', label: '反馈 ID' }, { key: 'helpful', label: '是否有帮助' }, { key: 'question', label: '问题' }, { key: 'reason', label: '原因' }, { key: 'trace_id', label: '追溯号' }, { key: 'resolution_state', label: '处理状态' }, { key: 'note', label: '处理说明' }, { key: 'faq_id', label: '关联 FAQ' }];
</script>
<template><div><div class="toolbar"><button :disabled="loading" @click="load">读取本页内网记录</button><button class="quiet" :disabled="loading || page <= 1" @click="page--; load()">上一页</button><span>第 {{ page }} 页，每页最多 50 条</span><button class="quiet" :disabled="loading || rows === null || rows.length < 50" @click="page++; load()">下一页</button></div><p v-if="error" class="error" role="alert">{{ error }}</p><DataTable :rows="rows || []" :columns="kind === 'sources' ? sourceColumns : kind === 'revisions' ? revisionColumns : feedbackColumns" :empty="rows === null ? '尚未取得本页数据，不等于没有记录' : '本页为空'" /><form v-if="kind === 'feedback'" @submit.prevent="resolve"><h3>人工记录知识缺口处理</h3><p class="muted">记录会保存到数据库；不自动修订知识、调用模型或把负面反馈当准确率。</p><label>反馈 ID<input v-model="feedbackId" inputmode="numeric" required /></label><label>处理状态<select v-model="state"><option value="open">待核对</option><option value="reviewed">已核对</option><option value="knowledge_updated">已修订公共知识</option><option value="not_a_gap">并非知识缺口</option></select></label><label>关联公共 FAQ ID（修订知识时必填）<input v-model="faqId" inputmode="numeric" /></label><label>真实处理依据<textarea v-model="note" required maxlength="1000" rows="3" /></label><button :disabled="!writable || blocked">准备记录处理结果</button></form></div></template>
