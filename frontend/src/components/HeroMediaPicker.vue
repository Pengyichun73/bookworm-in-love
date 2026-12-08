<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import Service from '../utils/request';
import { useAuthStore } from '../stores/auth';
import AppIcon from './AppIcon.vue';
import MediaHeroBackdrop from './MediaHeroBackdrop.vue';

export interface HeroMedia { url: string | null; type: 'image' | 'video' | null }
const props = defineProps<{ modelValue: HeroMedia; disabled?: boolean; cover?: string; title?: string }>();
const emit = defineEmits<{ 'update:modelValue': [value: HeroMedia]; busy: [value: boolean] }>();
const auth = useAuthStore();
const service = new Service();
const input = ref<HTMLInputElement>();
const uploading = ref(false);
const error = ref('');
let generation = 0;
let controller: AbortController | undefined;
function cancel() { generation++; controller?.abort(); uploading.value = false; emit('busy', false); error.value = ''; }
watch(() => auth.sessionRevision, cancel);
onBeforeUnmount(cancel);
async function upload(event: Event) {
  const element = event.target as HTMLInputElement;
  const file = element.files?.[0]; element.value = '';
  if (!file || props.disabled || uploading.value) return;
  error.value = '';
  const image = /\.(jpe?g|png|webp)$/i.test(file.name);
  const video = /\.(mp4|webm)$/i.test(file.name);
  if ((!image && !video) || !file.size || file.size > (image ? 10 : 20) * 1024 * 1024) {
    error.value = '请选择10 MB以内的 JPG / PNG / WebP 图片，或20 MB以内的 MP4 / WebM 视频。'; return;
  }
  const revision = ++generation;
  controller = new AbortController(); uploading.value = true; emit('busy', true);
  try {
    const response = await service.upload<HeroMedia>('/api/album/heroUpload', file, {}, { signal: controller.signal });
    if (revision === generation) emit('update:modelValue', response.data);
  } catch (failure) {
    if (revision === generation) error.value = failure instanceof Error ? failure.message : '背景上传失败，未替换原背景。';
  } finally { if (revision === generation) { uploading.value = false; emit('busy', false); } }
}
</script>
<template>
  <fieldset class="hero-media-picker" :disabled="disabled || uploading">
    <legend>页面背景</legend>
    <div class="hero-media-preview"><MediaHeroBackdrop :url="modelValue.url" :type="modelValue.type" :cover="cover" /><div><small>{{ modelValue.url ? modelValue.type === 'video' ? '动态视频背景' : '自定义图片背景' : '默认背景 · 封面取色' }}</small><strong>{{ title || '你的声音空间' }}</strong><span>背景预览 · 保存后生效</span></div></div>
    <div class="hero-media-actions"><button type="button" class="secondary-button" :aria-busy="uploading" @click="input?.click()"><AppIcon :name="uploading ? 'LoaderCircle' : 'Upload'" :size="16" />{{ uploading ? '正在上传…' : '上传图片 / 视频' }}</button><button type="button" class="text-link" :disabled="!modelValue.url" @click="emit('update:modelValue', { url: null, type: null }); error = ''">恢复默认背景</button></div>
    <input ref="input" hidden type="file" accept="image/jpeg,image/png,image/webp,video/mp4,video/webm" aria-label="选择页面背景媒体" @change="upload" />
    <p>图片 ≤10 MB；视频 ≤20 MB，建议短循环、无文字。后台与减弱动态效果模式下暂停视频。请仅上传有权使用的素材。</p><p v-if="error" class="error-panel" role="alert">{{ error }}</p>
  </fieldset>
</template>
<style scoped>
.hero-media-picker{min-width:0;border:0;padding:0;margin:16px 0;color:var(--text);font-size:calc(12px * var(--font-scale,1));line-height:var(--body-leading,1.65)}legend{font-weight:700;margin-bottom:12px;font-size:14px}.hero-media-preview{position:relative;isolation:isolate;overflow:hidden;border:1px solid var(--border-subtle);border-radius:12px;min-height:160px;display:flex;align-items:flex-end}.hero-media-preview>div:last-child{position:relative;z-index:1;padding:24px;min-width:0}.hero-media-preview strong{display:block;font-size:calc(clamp(22px,3cqi,34px) * var(--font-scale,1));letter-spacing:var(--heading-tracking);line-height:1.2;margin:12px 0;overflow-wrap:anywhere}.hero-media-preview small,.hero-media-preview span{font-size:12px;color:#e5e5e5}.hero-media-actions{display:flex;align-items:center;gap:14px;flex-wrap:wrap;margin:12px 0}.hero-media-actions button{display:inline-flex;gap:6px;align-items:center;font-size:12px}p{color:var(--muted);margin-top:8px}button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
