<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId, watch } from 'vue';
import { transcriptsService, type TranscriptCue } from '../api/transcripts';
import { usePlayerStore } from '../stores/player';
import { detailsSuspended } from '../composables/useTranscriptSidebar';
import { useOverlay } from '../composables/useOverlay';
import { formatSubtitleTime, parseTranscript, transcriptFile, validateTranscript } from '../utils/transcriptEditing';
import AppIcon from './AppIcon.vue';

export interface TranscriptEditorDraft {
  cues: TranscriptCue[];
  source: string;
  submission?: { state: 'submitted' | 'unconfirmed'; revisionId?: number };
}
const props = defineProps<{ trackId: number; title: string; durationMs: number; canSubmit: boolean; draft: TranscriptEditorDraft }>();
const emit = defineEmits<{ close: []; change: [draft: TranscriptEditorDraft]; submitted: [revisionId: number] }>();
const player = usePlayerStore();
const panel = ref<HTMLElement>();
const opened = ref(true);
const overlay = useOverlay({ open: () => opened.value && !detailsSuspended.value, close: () => { if (detailsSuspended.value) return; opened.value = false; emit('close'); }, panel: () => panel.value, modal: true });
const headingId = useId();
let sequence = 0;
const rows = ref(props.draft.cues.map(cue => ({ ...cue, key: ++sequence })));
const source = ref(props.draft.source);
const submission = ref(props.draft.submission);
const rights = ref(false);
const busy = ref(false);
const importing = ref(false);
const error = ref('');
const notice = ref('');
const page = ref(1);
const chosen = ref(rows.value[0]?.key || 0);
const offset = ref(0);
const offsetAll = ref(true);
const clipEnd = ref<number | null>(null);
let clipPosition = 0;
let clipStarting = false;
let generation = 0;
let controller: AbortController | undefined;
const cues = computed<TranscriptCue[]>(() => rows.value.map(row => ({ startMs: row.startMs, endMs: row.endMs, text: row.text })));
const pages = computed(() => Math.max(1, Math.ceil(rows.value.length / 20)));
const visible = computed(() => rows.value.slice((page.value - 1) * 20, page.value * 20));
const selected = computed(() => rows.value.find(row => row.key === chosen.value));
const connected = computed(() => !player.album?.demo && Number(player.chapter?.id) === props.trackId && player.duration > 0 && !player.loading);
const validation = computed(() => validateTranscript(cues.value, props.durationMs));
const blocked = computed(() => busy.value || importing.value);
function snapshot() { emit('change', { cues: cues.value.map(cue => ({ ...cue })), source: source.value, submission: submission.value ? { ...submission.value } : undefined }); }
watch([rows, source, submission], snapshot, { deep: true, flush: 'sync' });
watch(pages, count => { page.value = Math.min(page.value, count); });
function stopClip() {
  const active = clipEnd.value !== null;
  clipEnd.value = null;
  if (active && connected.value && player.playing && !player.loading) void player.toggle();
}
watch([() => player.position, () => player.playing, () => player.chapter?.id, () => player.loading], () => {
  if (clipEnd.value === null || clipStarting) return;
  const position = player.readPosition();
  if (!connected.value || !player.playing) { clipEnd.value = null; return; }
  if (position < clipPosition - .1 || position - clipPosition > 2 * player.speed) clipEnd.value = null;
  else if (position * 1000 >= clipEnd.value) stopClip();
  clipPosition = position;
});
function changed() { if (submission.value?.state === 'submitted') submission.value = undefined; error.value = ''; notice.value = ''; stopClip(); }
function addCue() {
  if (blocked.value || rows.value.length >= 5000) return;
  changed();
  const start = connected.value ? Math.round(player.readPosition() * 1000) : 0;
  const row = { key: ++sequence, startMs: start, endMs: Math.min(props.durationMs, start + 1000), text: '' };
  rows.value.push(row); chosen.value = row.key; page.value = pages.value;
}
function removeCue(key: number) {
  if (blocked.value || !window.confirm('仅删除编辑副本中的这一条字幕？已发布内容不会改变。')) return;
  changed(); rows.value = rows.value.filter(row => row.key !== key); chosen.value = rows.value[0]?.key || 0;
}
function stamp(edge: 'startMs' | 'endMs') {
  if (!connected.value || !selected.value || blocked.value) return;
  changed(); selected.value[edge] = Math.round(player.readPosition() * 1000);
}
function shift() {
  if (blocked.value) return;
  if (!Number.isSafeInteger(offset.value)) { error.value = '偏移量须为整数毫秒，可正可负。'; return; }
  const targets = offsetAll.value ? rows.value : selected.value ? [selected.value] : [];
  if (!targets.length) { error.value = '请先选择片段。'; return; }
  const shifted = targets.map(row => ({ ...row, startMs: row.startMs + offset.value, endMs: row.endMs + offset.value }));
  if (shifted.some(row => ![row.startMs, row.endMs].every(Number.isSafeInteger) || row.startMs < 0 || row.endMs <= row.startMs || row.endMs > props.durationMs)) { error.value = '偏移后时间超出音频范围或区间无效，未修改任何片段。'; return; }
  changed(); targets.forEach((row, index) => { row.startMs = shifted[index]!.startMs; row.endMs = shifted[index]!.endMs; });
}
async function importFile(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0]; input.value = '';
  if (!file || blocked.value) return;
  if (rows.value.length && !window.confirm('将本地字幕文件载入为新的编辑副本？当前本页副本会被替换，服务端版本不变。')) return;
  const version = generation;
  importing.value = true; error.value = '';
  try {
    if (!file.size || file.size > 1024 * 1024) throw new Error('字幕文件须非空且不超过 1 MB。');
    const raw = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer());
    if (version !== generation) return;
    const imported = parseTranscript(raw, file.name.split('.').at(-1)?.toLowerCase() || '', props.durationMs);
    changed(); rows.value = imported.map(cue => ({ ...cue, key: ++sequence })); chosen.value = rows.value[0]?.key || 0; page.value = 1;
    notice.value = '已载入本地编辑副本，尚未上传。';
  } catch (failure) { if (version === generation) error.value = failure instanceof Error ? failure.message : '导入失败，请检查 UTF-8 编码和时间轴。'; }
  finally { if (version === generation) importing.value = false; }
}
async function previewCue() {
  const cue = selected.value;
  if (!cue || !connected.value || blocked.value) return;
  const warning = validateTranscript([cue], props.durationMs);
  if (warning) { error.value = warning; return; }
  stopClip();
  const version = generation;
  clipStarting = true;
  player.seek(cue.startMs / 1000); clipPosition = player.readPosition(); clipEnd.value = cue.endMs;
  try { if (!player.playing) await player.toggle(); }
  finally { clipStarting = false; if (version !== generation || !connected.value || !player.playing) clipEnd.value = null; }
}
function download() {
  if (blocked.value || !rights.value) return;
  try {
    const url = URL.createObjectURL(transcriptFile(props.trackId, cues.value, props.durationMs));
    const anchor = document.createElement('a'); anchor.href = url; anchor.download = `track-${props.trackId}-subtitle-draft.srt`;
    document.body.appendChild(anchor);
    try { anchor.click(); notice.value = '已请求浏览器下载 SRT 副本，尚未上传或发布。'; }
    finally { anchor.remove(); setTimeout(() => URL.revokeObjectURL(url), 1000); }
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '导出失败。'; }
}
async function submit() {
  if (blocked.value || !props.canSubmit || !rights.value || submission.value) return;
  error.value = ''; notice.value = '';
  let file: File;
  try {
    if (!source.value.trim() || source.value.trim().length > 200) throw new Error('请填写 200 字以内的来源说明。');
    file = transcriptFile(props.trackId, cues.value, props.durationMs);
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '请修正字幕。'; return; }
  stopClip();
  const version = generation;
  const operation = new AbortController(); controller = operation; busy.value = true;
  try {
    const response = await transcriptsService.submit(props.trackId, file, source.value.trim(), true, operation.signal);
    if (generation !== version) return;
    if (!Number.isSafeInteger(response.data) || response.data <= 0) throw new Error('提交响应缺少审核版本编号。');
    submission.value = { state: 'submitted', revisionId: response.data }; rights.value = false;
    notice.value = `已提交审核版本 #${response.data}；尚未发布。`; emit('submitted', response.data);
  } catch (failure) {
    if (generation !== version) return;
    submission.value = { state: 'unconfirmed' };
    error.value = `${failure instanceof Error ? failure.message : '提交未完成'}。提交结果未确认，已保留副本并暂停重复提交，请核对审核记录。`;
  } finally { if (generation === version) { busy.value = false; controller = undefined; } }
}
onBeforeUnmount(() => {
  if (busy.value) { submission.value = { state: 'unconfirmed' }; snapshot(); }
  generation++; controller?.abort(); stopClip();
});
</script>

<template>
  <Teleport to="body"><div v-show="!detailsSuspended" class="transcript-editor-backdrop" :style="overlay.style.value"><section ref="panel" class="transcript-editor" role="dialog" aria-modal="true" :aria-labelledby="headingId" tabindex="-1">
    <header><div><span class="editor-kicker">SUBTITLE TIMELINE</span><h2 :id="headingId">字幕时间轴编辑副本</h2><p>{{ title }} · 服务端时长 {{ formatSubtitleTime(durationMs) }}</p></div><button type="button" class="icon-button" aria-label="关闭编辑器，保留本页副本" @click="overlay.close()"><AppIcon name="X" :size="19" /></button></header>
    <div class="editor-body"><p class="editor-note">修改仅在本页副本生效，关闭后可从字幕管理恢复；切换声音、账号或刷新页面会丢失。允许片段重叠，不生成或补写歌词。新增片段默认持续最多 1 秒，请手动调整。</p>
      <div class="editor-toolbar"><label class="secondary-button">导入本地字幕<input type="file" accept=".lrc,.srt,.vtt" :disabled="blocked" @change="importFile" /></label><button type="button" class="secondary-button" :disabled="blocked || rows.length >= 5000" @click="addCue">添加片段</button><button type="button" class="secondary-button" :disabled="blocked || !rows.length" @click="changed(); rows.sort((left, right) => left.startMs - right.startMs)">按开始时间排序</button><span>{{ rows.length }} / 5000 条</span></div>
      <fieldset class="editor-controls" :disabled="blocked"><legend>选中片段与播放打点</legend><p>{{ connected ? `当前播放位置 ${formatSubtitleTime(Math.round(player.position * 1000))}` : '先在主播放器载入本声音，才能播放打点和试听。编辑与导出不要求播放。' }}</p><div><button type="button" :disabled="!connected || !selected" @click="stamp('startMs')">当前位置设为开始</button><button type="button" :disabled="!connected || !selected" @click="stamp('endMs')">当前位置设为结束</button><button type="button" :disabled="!connected || !selected" @click="previewCue">试听选中片段</button><button type="button" :disabled="clipEnd === null" @click="stopClip">停止片段试听</button></div><div><label>偏移（ms）<input v-model.number="offset" type="number" step="1" /></label><label><input v-model="offsetAll" type="checkbox" />作用于全部片段</label><button type="button" @click="shift">应用偏移</button></div></fieldset>
      <p v-if="validation" class="editor-warning" role="status">{{ validation }}</p><p v-if="error" class="editor-error" role="alert">{{ error }}</p><p v-if="notice" class="editor-note" role="status">{{ notice }}</p>
      <div class="editor-timeline" aria-label="当前页片段在完整音频中的位置"><button v-for="row in visible.filter(item => Number.isFinite(item.startMs) && Number.isFinite(item.endMs) && item.startMs >= 0 && item.endMs > item.startMs && item.endMs <= durationMs)" :key="row.key" type="button" :style="{ left: `${row.startMs / durationMs * 100}%`, width: `${(row.endMs - row.startMs) / durationMs * 100}%` }" :class="{ selected: chosen === row.key }" :aria-label="`选择片段 ${rows.findIndex(item => item.key === row.key) + 1}`" :aria-pressed="chosen === row.key" @click="chosen = row.key"></button></div>
      <fieldset class="editor-rows" :disabled="blocked"><legend class="sr-only">当前页字幕片段</legend><article v-for="(row, index) in visible" :key="row.key" :class="{ selected: chosen === row.key }"><header><button type="button" :aria-pressed="chosen === row.key" @click="chosen = row.key">片段 {{ (page - 1) * 20 + index + 1 }}</button><button type="button" @click="removeCue(row.key)">删除副本片段</button></header><div class="editor-times"><label>开始（ms）<input v-model.number="row.startMs" type="number" step="1" min="0" :max="durationMs" @input="changed" /></label><label>结束（ms）<input v-model.number="row.endMs" type="number" step="1" min="0" :max="durationMs" @input="changed" /></label></div><label>字幕文字<textarea v-model="row.text" rows="2" maxlength="1000" @input="changed" /></label></article></fieldset>
      <nav class="editor-pagination" aria-label="字幕编辑分页"><button type="button" :disabled="page <= 1" @click="page--">上一页</button><span>{{ page }} / {{ pages }} 页 · 每页 20 条</span><button type="button" :disabled="page >= pages" @click="page++">下一页</button></nav>
      <label class="editor-source">来源或制作说明<input v-model="source" maxlength="200" :disabled="blocked" @input="changed" /></label><label class="editor-rights"><input v-model="rights" type="checkbox" :disabled="blocked" />我确认有权导出、提交并在本平台展示这些文字。</label><p v-if="!canSubmit" class="editor-note">当前播放权限或声音资料尚未确认，提交不可用；仍可编辑本地副本。</p><p v-if="submission" class="editor-warning">{{ submission.state === 'submitted' ? `版本 #${submission.revisionId} 已进入审核。修改后可提交另一个版本。` : '上次提交结果未确认，请先核对审核记录；本副本不会再次提交。' }}</p>
      <footer><button type="button" class="secondary-button" :disabled="blocked || !rights || Boolean(validation)" @click="download">导出 SRT 副本</button><button type="button" class="primary-button" :disabled="blocked || !canSubmit || !rights || !source.trim() || Boolean(validation) || Boolean(submission)" @click="submit">{{ busy ? '提交中…' : '提交新审核版本' }}</button></footer>
    </div>
  </section></div></Teleport>
</template>

<style scoped>
.transcript-editor-backdrop{position:fixed;inset:0;display:grid;place-items:center;padding:16px;background:var(--scrim)}.transcript-editor{display:flex;flex-direction:column;width:min(920px,100%);max-height:calc(100dvh - 32px);background:var(--surface-overlay);border:1px solid var(--line);border-radius:14px;color:var(--text);box-shadow:var(--shadow-overlay);outline:none}.transcript-editor>header{display:flex;justify-content:space-between;gap:20px;padding:22px;border-bottom:1px solid var(--line)}.editor-kicker{font-size:9px;letter-spacing:.13em;color:var(--muted)}.transcript-editor h2{font-size:22px;margin:8px 0}.transcript-editor p{font-size:12px;line-height:1.8;overflow-wrap:anywhere}.transcript-editor>header p,.editor-note{color:var(--muted)}.editor-body{min-height:0;overflow:auto;overscroll-behavior:contain;padding:20px 22px}.editor-toolbar,.editor-controls>div,footer,.editor-pagination{display:flex;align-items:center;flex-wrap:wrap;gap:10px;margin:16px 0}.editor-toolbar>label{position:relative;cursor:pointer}.editor-toolbar>label input{position:absolute;width:1px;height:1px;opacity:0}.editor-toolbar>label:focus-within{outline:2px solid var(--focus-ring);outline-offset:3px}.editor-toolbar>span,.editor-pagination{font-size:11px;color:var(--muted);font-variant-numeric:tabular-nums}.transcript-editor fieldset{min-width:0;margin:0;padding:14px;border:1px solid var(--line);border-radius:8px}.transcript-editor legend{font-size:12px;padding:0 6px}.transcript-editor button:not(.icon-button){min-height:34px;padding:8px 12px;font-size:12px;border:1px solid var(--line);border-radius:999px}.transcript-editor button:disabled{opacity:.45;cursor:not-allowed}.transcript-editor label{font-size:12px;line-height:1.7}.transcript-editor input:not([type=checkbox]):not([type=file]),.transcript-editor textarea{display:block;width:100%;min-width:0;padding:9px 10px;border:1px solid var(--line);border-radius:6px;background:var(--input-bg);color:var(--text);font:inherit;font-size:13px;font-variant-numeric:tabular-nums}.editor-controls input[type=number]{max-width:150px}.editor-controls label{display:flex;align-items:center;gap:8px}.editor-warning,.editor-error{margin:12px 0;color:var(--warning,#e5c586)}.editor-error{color:var(--danger)}.transcript-editor .editor-rows{display:grid;gap:14px;padding:0;border:0}.editor-rows article{border:1px solid var(--line);border-radius:8px;padding:14px}.editor-rows article.selected{border-color:var(--primary)}.editor-rows article>header{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:10px}.editor-times{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;margin-bottom:10px}.editor-rows textarea{resize:vertical;min-height:64px}.editor-source{display:grid;gap:8px}.editor-rights{display:flex;align-items:flex-start;gap:8px;margin:14px 0}.editor-rights input{margin-top:4px;accent-color:var(--primary)}.editor-timeline{position:relative;height:32px;background:var(--input-bg);border:1px solid var(--line);border-radius:5px;margin:16px 0;overflow:hidden}.transcript-editor .editor-timeline button{position:absolute;top:3px;height:24px;min-height:0;min-width:3px;padding:0;background:var(--surface-hover);border:1px solid var(--primary);border-radius:2px}.editor-timeline button.selected{background:var(--primary)}.transcript-editor :is(button,input,textarea):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
@media(max-width:720px){.transcript-editor-backdrop{padding:8px}.transcript-editor{max-height:calc(100dvh - 16px)}.transcript-editor>header,.editor-body{padding:16px}.editor-times{grid-template-columns:1fr}.transcript-editor input:not([type=checkbox]):not([type=file]),.transcript-editor textarea{font-size:16px}}
</style>
