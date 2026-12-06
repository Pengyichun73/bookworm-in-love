<script setup lang="ts">
import type { TrackUploadTask } from '../composables/useTrackUploadQueue';
import AppIcon from './AppIcon.vue';

defineProps<{ inspection: NonNullable<TrackUploadTask['inspection']> }>();
const stateLabels = { ok: '字段已核对', warning: '需要留意', unknown: '暂未知' };
</script>

<template>
  <section class="upload-inspection" aria-label="保存核对与质量检查" :aria-busy="inspection.state === 'checking'">
    <p v-if="inspection.state === 'checking'" role="status">正在读取本人目录和声音详情。只核对已存字段，不会上传、保存、购买或删除数据。</p>
    <p v-else-if="inspection.state === 'error'" class="inspection-error" role="status">{{ inspection.error }} 未修改原保存状态，可稍后重新核对。</p>
    <template v-else-if="inspection.result">
      <header><strong :class="{ 'inspection-error': inspection.result.outcome !== 'confirmed' }">{{ inspection.result.summary }}</strong><small>核对于 {{ new Date(inspection.result.checkedAt).toLocaleString('zh-CN') }}</small></header>
      <p class="inspection-scope">本人专辑目录：已读取 {{ inspection.result.listed }} / {{ inspection.result.total ?? '未知' }} 条 · {{ inspection.result.complete ? '本次分页已读完' : '目录范围未完成' }} · 成功读取 {{ inspection.result.detailsRead }} 条声音详情</p>
      <ul v-if="inspection.result.checks.length" class="inspection-checks"><li v-for="check in inspection.result.checks" :key="check.label" :class="`check-${check.state}`"><AppIcon :name="check.state === 'ok' ? 'Check' : 'CircleAlert'" :size="14" /><div><span><strong>{{ check.label }}</strong><small>{{ stateLabels[check.state] }}</small></span><p>{{ check.detail }}</p></div></li></ul>
      <ul class="inspection-notes"><li v-for="(note, index) in inspection.result.notes" :key="index">{{ note }}</li></ul>
    </template>
  </section>
</template>

<style scoped>
.upload-inspection{margin-top:16px;padding:16px;border:1px solid var(--border-default);border-radius:8px;background:var(--surface-elevated);font-size:12px;line-height:1.8;min-width:0;overflow-wrap:anywhere}.upload-inspection header{display:grid;gap:6px}.upload-inspection header strong{font-size:12px}.upload-inspection header small,.inspection-scope{color:var(--muted);font-size:11px;font-variant-numeric:tabular-nums}.inspection-scope{margin-top:8px}.inspection-error{color:var(--error-text,#ffb4b4)}.inspection-checks{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));list-style:none;padding:0;margin:14px 0 0;gap:14px 20px}.inspection-checks li{display:flex;align-items:flex-start;gap:8px;min-width:0}.inspection-checks li>svg{margin-top:4px;flex-shrink:0;color:var(--muted)}.inspection-checks .check-ok>svg{color:var(--primary)}.inspection-checks .check-warning>svg{color:var(--error-text,#ffb4b4)}.inspection-checks li>div{flex:1;min-width:0}.inspection-checks li span{display:flex;flex-wrap:wrap;align-items:center;gap:8px}.inspection-checks strong{font-size:12px}.inspection-checks small{font-size:10px;color:var(--muted)}.inspection-checks p{font-size:11px;color:var(--muted);margin-top:3px}.inspection-notes{padding-left:17px;margin:14px 0 0;font-size:11px;color:var(--muted)}.inspection-notes:empty{display:none}
@media(max-width:720px){.upload-inspection{padding:12px}.inspection-checks{grid-template-columns:1fr;gap:12px}}
</style>
