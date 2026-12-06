<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId, watch } from 'vue';
import { transcriptsService, type TranscriptCue } from '../api/transcripts';
import { createLyricsPoster, posterCharacterLimit, posterCueLimit, posterSelectionError, type LyricsPosterSource } from '../utils/lyricsPoster';
import { formatTime } from '../utils/storage';
import { useOverlay } from '../composables/useOverlay';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ source: LyricsPosterSource; cues: TranscriptCue[]; position: number }>();
const emit = defineEmits<{ close: [] }>();
const titleId = useId();
const panel = ref<HTMLElement>();
const opened = ref(true);
const overlay = useOverlay({ open: () => opened.value, close: () => { opened.value = false; emit('close'); }, panel: () => panel.value, modal: true, dismissOutside: true });
const selected = ref<number[]>([]);
const rightsConfirmed = ref(false);
const includeCover = ref(false);
const busy = ref(false);
const error = ref('');
const notice = ref('');
const previewUrl = ref('');
const nearest = props.cues.findIndex(cue => cue.endMs > props.position * 1000);
const initial = Math.max(0, nearest < 0 ? props.cues.length - 1 : nearest);
const page = ref(Math.floor(initial / 20) + 1);
const pages = computed(() => Math.max(1, Math.ceil(props.cues.length / 20)));
const visible = computed(() => props.cues.slice((page.value - 1) * 20, page.value * 20).map((cue, index) => ({ cue, index: (page.value - 1) * 20 + index })));
const selection = computed(() => [...selected.value].sort((left, right) => left - right).map(index => props.cues[index]!).filter(Boolean));
const characterCount = computed(() => selection.value.reduce((count, cue) => count + Array.from(cue.text).length, 0));
const selectionError = computed(() => posterSelectionError(selection.value));
let generation = 0;
let controller: AbortController | undefined;

function invalidate() {
  generation++;
  controller?.abort();
  controller = undefined;
  busy.value = false;
  error.value = ''; notice.value = '';
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value);
  previewUrl.value = '';
}
watch([selected, includeCover, rightsConfirmed], invalidate, { flush: 'sync' });
watch([() => props.source, () => props.cues], () => overlay.close(false));
function choose(index: number, event: Event) {
  const checked = (event.target as HTMLInputElement).checked;
  const next = checked ? [...selected.value, index] : selected.value.filter(value => value !== index);
  const warning = next.length ? posterSelectionError(next.map(value => props.cues[value]!)) : '';
  if (warning) { (event.target as HTMLInputElement).checked = !checked; error.value = warning; return; }
  selected.value = next;
}
async function generate() {
  if (busy.value || !rightsConfirmed.value || selectionError.value) return;
  invalidate();
  const request = generation;
  const operation = new AbortController();
  controller = operation;
  busy.value = true;
  try {
    const source = { ...props.source };
    const picked = [...selected.value].sort((left, right) => left - right);
    const cues = selection.value.map(cue => ({ ...cue }));
    const response = await transcriptsService.published(source.trackId, operation.signal);
    if (operation.signal.aborted || request !== generation) return;
    if (response.data.available === false || response.data.revisionId !== source.revisionId || !Array.isArray(response.data.cues)
      || picked.some((index, order) => {
        const cue = response.data.cues[index];
        const selectedCue = cues[order]!;
        return !cue || cue.text !== selectedCue.text || cue.startMs !== selectedCue.startMs || cue.endMs !== selectedCue.endMs;
      })) throw new Error('发布字幕或访问状态已变化，请关闭海报并重新读取字幕。');
    const result = await createLyricsPoster({ ...source, sourceName: response.data.sourceName }, cues, includeCover.value, operation.signal);
    if (operation.signal.aborted || request !== generation) return;
    previewUrl.value = URL.createObjectURL(result.blob);
    notice.value = result.warning || `已生成${result.coverIncluded ? '含封面' : '无封面'}版 PNG 预览，尚未下载。`;
  } catch (failure) { if (request === generation) error.value = failure instanceof Error ? failure.message : '海报生成失败。'; }
  finally { if (request === generation) busy.value = false; }
}
function download() {
  if (!previewUrl.value || !rightsConfirmed.value || busy.value || selectionError.value) return;
  const anchor = document.createElement('a');
  anchor.href = previewUrl.value;
  anchor.download = `bookworm-lyrics-${props.source.trackId}.png`;
  document.body.appendChild(anchor);
  try { anchor.click(); notice.value = '已请求浏览器下载；文件是否保存由浏览器决定。'; }
  finally { anchor.remove(); }
}
onBeforeUnmount(invalidate);
</script>

<template>
  <Teleport to="body"><div class="lyrics-poster-backdrop" :style="overlay.style.value"><section ref="panel" class="lyrics-poster-dialog" role="dialog" aria-modal="true" :aria-labelledby="titleId">
    <header><div><h2 :id="titleId">手选字幕片段</h2><p>{{ source.title }} · 仅使用当前已发布字幕，不补写或翻译。</p></div><button type="button" class="icon-button" aria-label="关闭片段海报" @click="overlay.close()"><AppIcon name="X" :size="19" /></button></header>
    <div class="poster-body"><div class="poster-pick"><p class="poster-note">选择 1～{{ posterCueLimit }} 条、合计不超过 {{ posterCharacterLimit }} 字符；此处勾选不会跳转音频。</p><p class="poster-count" role="status">已选 {{ selected.length }} 条 · {{ characterCount }} 字符</p>
      <ol class="poster-cues"><li v-for="item in visible" :key="item.index"><label><input type="checkbox" :checked="selected.includes(item.index)" @change="choose(item.index, $event)" /><span><small>{{ formatTime(item.cue.startMs / 1000) }} — {{ formatTime(item.cue.endMs / 1000) }}</small><span>{{ item.cue.text }}</span></span></label></li></ol>
      <nav class="poster-pages" aria-label="字幕选择分页"><button type="button" :disabled="page <= 1" @click="page--">上一页</button><span>{{ page }} / {{ pages }} 页</span><button type="button" :disabled="page >= pages" @click="page++">下一页</button></nav>
      <label class="poster-check"><input v-model="includeCover" type="checkbox" :disabled="!source.cover" />尝试包含封面（不可安全绘制时使用无封面版）</label><label class="poster-check"><input v-model="rightsConfirmed" type="checkbox" />我确认所选字幕及启用的封面允许我导出和分享。</label>
      <p v-if="error" class="poster-error" role="alert">{{ error }}</p><p v-if="notice" class="poster-note" role="status">{{ notice }}</p>
      <div class="poster-actions"><button type="button" :disabled="busy || !rightsConfirmed || Boolean(selectionError)" @click="generate">{{ busy ? '正在生成…' : '生成 PNG 预览' }}</button><button type="button" :disabled="busy || !rightsConfirmed || !previewUrl || Boolean(selectionError)" @click="download">下载 PNG</button></div>
    </div><div class="poster-preview"><img v-if="previewUrl" :src="previewUrl" alt="所选字幕原文的片段海报预览" width="1080" height="1350" /><p v-else>手选后生成预览。<br />不会自动下载、上传或分享。</p></div></div>
  </section></div></Teleport>
</template>

<style scoped>
.lyrics-poster-backdrop{position:fixed;inset:0;display:grid;place-items:center;padding:20px;background:var(--scrim);overflow:auto;box-sizing:border-box}.lyrics-poster-dialog{width:min(900px,100%);max-height:calc(100dvh - 40px);overflow:auto;overscroll-behavior:contain;border:1px solid var(--line);border-radius:14px;padding:22px;background:var(--surface-overlay);color:var(--text);box-shadow:var(--shadow-overlay)}.lyrics-poster-dialog header{display:flex;align-items:flex-start;justify-content:space-between;gap:16px}.lyrics-poster-dialog h2{font-size:20px;margin:0 0 8px}.lyrics-poster-dialog header p,.poster-note{font-size:12px;line-height:1.7;color:var(--muted);overflow-wrap:anywhere}.poster-body{display:grid;grid-template-columns:minmax(0,1fr) minmax(180px,.7fr);gap:22px;margin-top:16px}.poster-pick{min-width:0}.poster-cues{list-style:none;margin:12px 0;padding:0;max-height:32dvh;overflow:auto;overscroll-behavior:contain;border:1px solid var(--line);border-radius:8px}.poster-cues li+li{border-top:1px solid var(--line)}.poster-cues label{display:flex;align-items:flex-start;gap:10px;padding:12px;cursor:pointer}.poster-cues label>span{min-width:0;white-space:pre-wrap;overflow-wrap:anywhere;font-size:13px;line-height:1.7}.poster-cues small{display:block;font-size:10px;color:var(--muted);font-variant-numeric:tabular-nums;margin-bottom:4px}.poster-cues input,.poster-check input{accent-color:var(--primary);flex-shrink:0}.poster-pages,.poster-actions{display:flex;align-items:center;gap:10px;flex-wrap:wrap}.poster-pages,.poster-count{font-size:11px;font-variant-numeric:tabular-nums;color:var(--muted)}.lyrics-poster-dialog button:not(.icon-button){border:1px solid var(--line);border-radius:999px;padding:8px 12px;min-height:34px;color:var(--text);font-size:12px}.lyrics-poster-dialog button:disabled{opacity:.4;cursor:not-allowed}.lyrics-poster-dialog :is(button,input):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.poster-check{display:flex;align-items:flex-start;gap:8px;font-size:12px;line-height:1.7;margin:14px 0}.poster-error{font-size:12px;line-height:1.7;color:var(--text)}.poster-preview{min-height:220px;display:grid;place-items:center;border:1px solid var(--line);border-radius:8px;overflow:hidden;background:var(--surface-base)}.poster-preview img{display:block;width:100%;height:auto;max-height:65dvh;object-fit:contain}.poster-preview p{text-align:center;font-size:12px;line-height:1.8;color:var(--muted);padding:20px}
@media(max-width:720px){.lyrics-poster-backdrop{padding:10px}.lyrics-poster-dialog{padding:16px;max-height:calc(100dvh - 20px)}.poster-body{grid-template-columns:1fr;gap:16px}.poster-preview img{max-height:45dvh}}
</style>
