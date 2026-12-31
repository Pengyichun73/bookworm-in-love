<script setup lang="ts">
import AiPageHelpButton from './ai/AiPageHelpButton.vue';
import { computed } from 'vue';
import { TRACK_UPLOAD_STATUS_LABEL } from '../composables/useTrackUploadQueue';
import type { TrackUploadTask } from '../composables/useTrackUploadQueue';
import AppIcon from './AppIcon.vue';
import UploadInspectionReport from './UploadInspectionReport.vue';

const props = defineProps<{
  tasks: TrackUploadTask[];
  activeCount: number;
  queuedCount: number;
  savedCount: number;
  disabled: boolean;
  checkingId: string;
}>();
const emit = defineEmits<{
  start: []; retry: [id: string]; cancel: [id: string]; cancelAll: [];
  remove: [id: string]; clear: []; inspect: [albumId: number];
  choose: [id: string, trackId: number];
  check: [id: string]; cancelCheck: [];
  rename: [id: string, title: string];
  attach: [id: string, file: File];
}>();
const clearable = computed(() => props.tasks.some(task => !task.controller && task.id !== props.checkingId && ['saved', 'cancelled'].includes(task.status)));
function uploaded(task: TrackUploadTask) { return Boolean(task.mediaFileId); }
function attach(event: Event, id: string) {
  const input = event.target as HTMLInputElement;
  if (input.files?.[0]) emit('attach', id, input.files[0]);
  input.value = '';
}
function rename(event: Event, task: TrackUploadTask) {
  const input = event.target as HTMLInputElement;
  const value = input.value.trim();
  if (!value || value.length > 100) { input.value = task.input.title; input.setCustomValidity('章节名称请输入1～100个字符。'); input.reportValidity(); return; }
  input.setCustomValidity(''); emit('rename', task.id, value);
}
</script>

<template>
  <section class="upload-tasks" aria-labelledby="upload-tasks-title">
    <header class="upload-tasks-heading"><div><span class="upload-tasks-kicker">YOUR UPLOAD QUEUE</span><h2 id="upload-tasks-title">上传任务</h2><p role="status">{{ tasks.length }} 条任务 · {{ activeCount }} 条处理中 · {{ savedCount }} 条已保存</p></div><div class="upload-tasks-actions"><button type="button" class="primary-button" :disabled="disabled || !queuedCount || Boolean(checkingId)" @click="$emit('start')"><AppIcon name="Upload" :size="16" />开始上传</button><button type="button" class="secondary-button" :disabled="!activeCount && !queuedCount" @click="$emit('cancelAll')">取消未完成任务</button><button type="button" class="text-link" :disabled="!clearable" @click="$emit('clear')">清理已保存 / 已取消记录</button></div></header>
    <p class="upload-tasks-note">最多同时处理 2 条，保存依次执行。状态表示处理阶段；当前接口不提供字节进度。清理仅移除本页记录，不删除云端内容。</p>
    <p class="upload-tasks-note">上传任务结束后可手动核对保存与质量；单次最多读取 100 条本人声音、60 秒后停止。核对中暂停启动上传，读取未完成时不宣称没有重名或没有保存。</p>
    <ol class="upload-task-list">
      <li v-for="task in tasks" :key="task.id" class="upload-task" :class="[`is-${task.status}`]" :aria-busy="Boolean(task.controller)">
        <div class="upload-task-top"><AppIcon :name="task.status === 'saved' ? 'Check' : task.status === 'review' || task.status === 'failed' ? 'CircleAlert' : 'AudioLines'" :size="20" /><div class="upload-task-title"><h3>{{ task.input.title }}</h3><p>{{ task.fileName }} · {{ (task.fileSize / 1024 / 1024).toFixed(2) }} MB · 专辑 #{{ task.input.albumId }} · {{ task.input.isOpen === '1' ? '公开' : '不公开' }}</p></div><span class="upload-task-status">{{ task.status === 'uploaded' ? '已上传 · 等待保存' : TRACK_UPLOAD_STATUS_LABEL[task.status] }}</span></div>
        <label v-if="!task.input.file && !task.mediaFileId && task.status === 'cancelled'">重新选择原文件<input type="file" :disabled="disabled" @change="attach($event, task.id)" /></label>
        <label v-if="task.status === 'queued' && !task.controller && !task.mediaFileId" class="upload-rename">章节名称<input :value="task.input.title" maxlength="100" :disabled="disabled" :aria-label="`修改待上传章节名称：${task.fileName}`" @input="($event.target as HTMLInputElement).setCustomValidity('')" @change="rename($event, task)" /></label>
        <div class="upload-phase-progress" role="progressbar" aria-label="媒资上传与声音保存两个流程步骤，不是字节百分比" :aria-valuemin="0" :aria-valuemax="2" :aria-valuenow="Number(uploaded(task)) + Number(task.status === 'saved')"><span :style="{ transform: `scaleX(${(Number(uploaded(task)) + Number(task.status === 'saved')) / 2})` }"></span></div>
        <div class="upload-task-stages" :aria-label="`上传：${uploaded(task) ? '已确认' : '未确认'}，保存：${task.status === 'saved' ? '已确认' : '未确认'}`"><span :class="{ done: uploaded(task) }"><AppIcon :name="uploaded(task) ? 'Check' : 'Upload'" :size="13" />媒资{{ uploaded(task) ? '已上传' : '待上传' }}</span><i aria-hidden="true"></i><span :class="{ done: task.status === 'saved' }"><AppIcon :name="task.status === 'saved' ? 'Check' : 'BookOpen'" :size="13" />声音{{ task.status === 'saved' ? `已保存 #${task.trackId}` : '未确认保存' }}</span></div>
        <p v-if="task.error" class="upload-task-error" role="status">{{ task.error }}</p>
        <AiPageHelpButton v-if="['failed', 'review', 'cancelled'].includes(task.status)" label="解释上传状态" :topic="{ kind: 'upload', title: task.input.title, status: task.status, hasMedia: !!task.mediaFileId, trackId: task.trackId, inspection: task.inspection?.result?.summary }" :inspect="task.status === 'review' && !disabled && !activeCount && !checkingId ? () => emit('check', task.id) : undefined" />
        <p v-if="task.mediaFileId && task.status !== 'saved'" class="upload-task-media">已返回媒体编号：{{ task.mediaFileId }}</p>
        <div class="upload-task-actions"><button v-if="task.controller || task.status === 'queued'" type="button" class="text-link" :disabled="Boolean(task.controller?.signal.aborted)" @click="$emit('cancel', task.id)">{{ task.controller?.signal.aborted ? '正在取消…' : '取消本项' }}</button><button v-if="!task.controller && ['failed', 'cancelled'].includes(task.status)" type="button" class="secondary-button" :disabled="disabled || Boolean(checkingId)" @click="$emit('retry', task.id)">{{ task.mediaFileId ? '复用媒资继续保存' : '重试上传本项' }}</button><button v-if="task.status === 'review' || task.status === 'saved'" type="button" class="text-link" :disabled="disabled" @click="$emit('inspect', task.input.albumId)">查看所属专辑声音</button><RouterLink v-if="task.status === 'saved' && task.trackId" class="text-link" :to="`/track/${task.trackId}`">打开声音<AppIcon name="ArrowUpRight" :size="13" /></RouterLink><button v-if="!task.controller && !['review', 'saved'].includes(task.status)" type="button" class="text-link" @click="$emit('remove', task.id)">移除本页任务</button></div>
        <div v-if="!task.controller && ['review', 'saved'].includes(task.status)" class="upload-task-actions"><button type="button" class="secondary-button" :disabled="disabled || Boolean(activeCount) || Boolean(checkingId)" @click="$emit('check', task.id)"><AppIcon name="ShieldCheck" :size="14" />{{ task.status === 'review' ? '核对上传与保存结果' : '核对保存与质量' }}</button><button v-if="checkingId === task.id" type="button" class="text-link" @click="$emit('cancelCheck')">停止核对</button></div>
        <small v-if="task.status === 'review' && task.requestId">上传请求号 {{ task.requestId }}</small>
        <div v-if="task.candidates?.length" class="upload-task-actions">
          <button v-for="row in task.candidates" :key="row.trackId" type="button" class="secondary-button"
            :disabled="disabled || Boolean(checkingId) || row.albumId !== task.input.albumId"
            @click="$emit('choose', task.id, row.trackId)">关联 {{ row.trackTitle }} · 声音 {{ row.trackId }} · 专辑 {{ row.albumId }}</button>
        </div>
        <UploadInspectionReport v-if="task.inspection" :inspection="task.inspection" />
        <p v-if="task.status === 'review'" class="upload-tasks-note">结果未明确前不提供重复保存入口。请核对声音与媒体编号；标题相同不能证明是本次保存。</p>
      </li>
    </ol>
  </section>
</template>

<style scoped>
.upload-tasks{padding:24px;border:1px solid var(--border-subtle);border-radius:14px;background:var(--surface-elevated);min-width:0}.upload-tasks-heading{display:flex;justify-content:space-between;align-items:flex-start;gap:20px}.upload-tasks-kicker{font-size:9px;letter-spacing:.13em;color:var(--subdued)}.upload-tasks h2{font-size:21px;letter-spacing:-.03em;margin-top:8px}.upload-tasks-heading p{font-size:12px;color:var(--muted);margin-top:10px;font-variant-numeric:tabular-nums}.upload-tasks-actions,.upload-task-actions{display:flex;align-items:center;flex-wrap:wrap;gap:12px}.upload-tasks-actions{justify-content:flex-end}.upload-tasks-note{font-size:11px;color:var(--muted);line-height:1.8;margin:14px 0 0}.upload-task-list{list-style:none;display:grid;gap:12px;margin:20px 0 0;padding:0}.upload-task{padding:18px;border:1px solid var(--border-default);border-radius:10px;background:var(--input-bg);min-width:0}.upload-task-top{display:flex;align-items:center;gap:12px}.upload-task-top>svg{color:var(--primary);flex-shrink:0}.upload-task-title{min-width:0;flex:1}.upload-task-title h3{font-size:14px;line-height:1.6;overflow-wrap:anywhere}.upload-task-title p,.upload-task-media{font-size:11px;line-height:1.8;color:var(--muted);overflow-wrap:anywhere;margin-top:5px;font-variant-numeric:tabular-nums}.upload-task-status{font-size:11px;color:var(--muted);flex-shrink:0}.is-saved .upload-task-status{color:var(--primary)}.is-review .upload-task-status,.is-failed .upload-task-status{color:var(--error-text,#ffb4b4)}.upload-task-stages{display:flex;align-items:center;gap:12px;margin:16px 0;color:var(--muted);font-size:11px}.upload-task-stages span{display:inline-flex;align-items:center;gap:6px}.upload-task-stages i{width:40px;height:1px;background:var(--border-default)}.upload-task-stages .done{color:var(--primary)}.upload-task-error{font-size:12px;line-height:1.8;color:var(--error-text,#ffb4b4);overflow-wrap:anywhere;white-space:pre-line;margin-bottom:10px}.upload-task-actions{margin-top:12px}.upload-task-actions .text-link{display:inline-flex;align-items:center;gap:6px;font-size:12px}.upload-tasks button:disabled{opacity:.5;cursor:not-allowed}.upload-tasks :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
@media(max-width:720px){.upload-tasks{padding:18px 16px}.upload-tasks-heading{flex-direction:column}.upload-tasks-actions{justify-content:flex-start}.upload-task{padding:14px}.upload-task-top{flex-wrap:wrap}.upload-task-status{width:100%;padding-left:32px}.upload-task-stages{flex-wrap:wrap;gap:8px}.upload-task-stages i{width:20px}}
.upload-rename{display:flex;align-items:center;gap:12px;margin-top:14px;font-size:12px;color:var(--muted)}.upload-rename input{flex:1;min-width:0;padding:9px 12px;font:inherit;font-size:14px;color:var(--text);background:var(--surface-base);border:1px solid var(--border-interactive);border-radius:6px}.upload-rename input:focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}.upload-tasks-note,.upload-task-status,.upload-task-title p,.upload-task-media,.upload-task-stages{font-size:12px}
.upload-phase-progress{height:3px;background:var(--border-default);border-radius:3px;overflow:hidden;margin-top:16px}.upload-phase-progress>span{display:block;height:100%;background:var(--primary);transform-origin:left;transition:transform var(--dur-slow) var(--ease-spotify)}@media(prefers-reduced-motion:reduce){.upload-phase-progress>span{transition:none}}
</style>
