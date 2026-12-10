<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useAuthStore } from '../stores/auth';
import Service from '../utils/request';
import { resolveMediaUrl } from '../utils/media';
import type { ContentVisualFields } from '../api/albums/interfaces';
import AppIcon from './AppIcon.vue';

interface EditableTrack extends ContentVisualFields {
  id: number; albumId: number; mediaFileId: string; trackTitle: string;
  trackIntro?: string; trackRichIntro?: string; isOpen: string;
}
type CanvasDraft = Pick<ContentVisualFields, 'canvasUrl' | 'canvasType' | 'canvasPosterUrl' | 'canvasLoopMode'>;
const props = defineProps<{ tracks: { id: number; title: string }[]; disabled?: boolean }>();
const auth = useAuthStore();
const service = new Service();
const trackId = ref('');
const original = ref<EditableTrack>();
const draft = ref<CanvasDraft>({});
const busy = ref(false);
const error = ref('');
const notice = ref('');
const uncertain = ref(false);
const input = ref<HTMLInputElement>();
let generation = 0;
let controller: AbortController | undefined;
const canEdit = computed(() => !!original.value && !busy.value && !props.disabled && !uncertain.value);
function reset() {
  generation++; controller?.abort(); original.value = undefined; draft.value = {};
  busy.value = false; error.value = ''; notice.value = ''; uncertain.value = false;
}
async function load() {
  reset();
  if (!trackId.value || props.disabled) return;
  const revision = generation;
  controller = new AbortController(); busy.value = true;
  try {
    const result = await service.get<EditableTrack>({ url: `/api/album/trackInfo/getTrackInfo/${trackId.value}`, signal: controller.signal });
    if (generation !== revision) return;
    original.value = result.data;
    draft.value = { canvasUrl: result.data.canvasUrl ?? null, canvasType: result.data.canvasUrl ? result.data.canvasType : null,
      canvasPosterUrl: result.data.canvasPosterUrl ?? null, canvasLoopMode: result.data.canvasUrl ? result.data.canvasLoopMode : null };
  } catch (failure) { if (generation === revision) error.value = failure instanceof Error ? failure.message : '配置读取失败'; }
  finally { if (generation === revision) busy.value = false; }
}
async function upload(event: Event) {
  const element = event.target as HTMLInputElement;
  const file = element.files?.[0]; element.value = '';
  if (!file || !canEdit.value) return;
  const image = /\.(jpe?g|png|webp)$/i.test(file.name);
  if ((!image && !/\.(mp4|webm)$/i.test(file.name)) || !file.size || file.size > (image ? 3 : 8) * 1024 * 1024) {
    error.value = '请选择 3 MB 内图片，或 8 MB 内、3～8 秒的视频。'; return;
  }
  const revision = generation;
  controller = new AbortController(); busy.value = true; error.value = ''; notice.value = '';
  try {
    const result = await service.upload<CanvasDraft & { processed: boolean }>('/api/album/fileUpload/canvas', file, {}, { signal: controller.signal });
    if (generation !== revision) return;
    if (!result.data.processed) throw new Error('媒体未完成处理，原配置保持不变。');
    draft.value = { canvasUrl: result.data.canvasUrl, canvasType: result.data.canvasType,
      canvasPosterUrl: result.data.canvasPosterUrl || null, canvasLoopMode: 'continuous' };
    notice.value = '媒体已处理，点击保存后绑定声音。预览仅展示静态图片或视频首帧。';
  } catch (failure) {
    if (generation === revision) error.value = (failure instanceof Error ? failure.message : '上传未确认') + ' 若请求中断，请先核对服务端上传记录，不要连续重复上传。';
  } finally { if (generation === revision) busy.value = false; }
}
async function save() {
  if (!canEdit.value || !original.value) return;
  const track = original.value;
  const revision = generation;
  controller = new AbortController(); busy.value = true; error.value = ''; notice.value = '';
  try {
    await service.put({ url: `/api/album/trackInfo/${track.id}/canvas`, signal: controller.signal, data: draft.value });
    if (generation === revision) { await load(); if (generation === revision + 1 && original.value) notice.value = 'Canvas 已保存并重新读取。'; }
  } catch (failure) {
    if (generation === revision) { uncertain.value = true; error.value = (failure instanceof Error ? failure.message : '保存未确认') + ' 请重新读取核对后再操作。'; }
  } finally { if (generation === revision) busy.value = false; }
}
function clear() {
  draft.value = { canvasUrl: null, canvasType: null, canvasPosterUrl: null, canvasLoopMode: null };
  notice.value = '保存后恢复封面取色背景。'; error.value = '';
}
watch(trackId, load);
watch(() => auth.sessionRevision, () => { reset(); trackId.value = ''; });
watch(() => props.tracks, tracks => { if (trackId.value && !tracks.some(track => String(track.id) === trackId.value)) { reset(); trackId.value = ''; } });
onBeforeUnmount(reset);
</script>

<template>
  <section class="canvas-editor" :aria-busy="busy">
    <header><AppIcon name="Image" :size="18" /><h3>声音 Canvas</h3><span>独立于专辑背景</span></header>
    <label>选择当前页声音<select v-model="trackId" :disabled="disabled || busy"><option value="">请选择声音</option><option v-for="track in tracks" :key="track.id" :value="String(track.id)">{{ track.title }}</option></select></label>
    <p>图片 ≤3 MB；MP4 / WebM ≤8 MB、3～8 秒。视频由服务端去音轨并生成首帧，工具不可用时不接受视频。推荐竖幅 9:16。</p>
    <template v-if="original">
      <div class="canvas-poster"><img v-if="draft.canvasType === 'image' ? draft.canvasUrl : draft.canvasPosterUrl" :src="resolveMediaUrl((draft.canvasType === 'image' ? draft.canvasUrl : draft.canvasPosterUrl) || '')" alt="Canvas 静态预览" /><span v-else>封面取色 · 默认背景</span><small v-if="draft.canvasType === 'video'">视频首帧 · 此处不自动播放</small></div>
      <label>循环表现<select v-model="draft.canvasLoopMode" :disabled="!canEdit || !draft.canvasUrl"><option value="continuous">原素材循环</option><option value="rebound">轻微往复位移（非视频倒放）</option><option value="hardcut">边界直接循环</option></select></label>
      <div class="canvas-actions"><input ref="input" type="file" accept=".jpg,.jpeg,.png,.webp,.mp4,.webm" hidden @change="upload" /><button type="button" class="secondary-button" :disabled="!canEdit" @click="input?.click()">上传 Canvas</button><button type="button" class="text-link" :disabled="!canEdit" @click="clear">恢复默认</button><button type="button" class="primary-button" :disabled="!canEdit" @click="save">保存 Canvas</button></div>
    </template>
    <button v-if="trackId" type="button" class="text-link" :disabled="busy || disabled" @click="load">重新读取并核对</button>
    <p v-if="busy" role="status">正在处理，请稍候…</p><p v-if="error" role="alert" class="canvas-error">{{ error }}</p><p v-if="notice" role="status">{{ notice }}</p>
  </section>
</template>

<style scoped>
.canvas-editor{padding:20px;border:1px solid var(--border-subtle);border-radius:12px;background:var(--surface-base);display:grid;gap:14px;min-width:0}.canvas-editor header,.canvas-actions{display:flex;align-items:center;gap:12px;flex-wrap:wrap}.canvas-editor h3{font-size:16px}.canvas-editor p,.canvas-editor header span{font-size:12px;color:var(--muted);line-height:var(--body-leading,1.65)}.canvas-editor label{display:grid;gap:8px;font-size:13px}.canvas-editor select{max-width:100%;min-width:0;padding:10px;color:var(--text);background:var(--surface-elevated);border:1px solid var(--border-default);border-radius:6px}.canvas-poster{width:144px;aspect-ratio:9/16;position:relative;background:#121212;border-radius:8px;overflow:hidden;display:grid;place-items:center;color:var(--muted);font-size:12px;text-align:center}.canvas-poster img{width:100%;height:100%;object-fit:cover}.canvas-poster small{position:absolute;bottom:0;padding:12px;background:#121212dd;width:100%;font-size:12px}.canvas-editor :is(button,select):focus-visible{outline:2px solid white;outline-offset:3px}.canvas-editor .canvas-error{color:var(--error-text,#ffb4b4)}
</style>
