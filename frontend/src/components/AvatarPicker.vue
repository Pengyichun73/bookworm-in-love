<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import Service from '../utils/request';
import { resolveMediaUrl } from '../utils/media';
import { useAuthStore } from '../stores/auth';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ modelValue: string; disabled?: boolean }>();
const emit = defineEmits<{ 'update:modelValue': [value: string]; busy: [value: boolean] }>();
const auth = useAuthStore();
const service = new Service();
const input = ref<HTMLInputElement | null>(null);
const uploading = ref(false);
const failed = ref(false);
const failedPresets = ref<string[]>([]);
const error = ref('');
const presets = [
  { id: 'mint', label: '薄荷听友' }, { id: 'amber', label: '暖阳听友' },
  { id: 'sky', label: '晴空听友' }, { id: 'coral', label: '珊瑚听友' },
  { id: 'lilac', label: '暮色听友' }, { id: 'teal', label: '青绿听友' },
];
const preview = computed(() => resolveMediaUrl(props.modelValue || '/avatars/listener-mint.svg'));
watch(preview, () => { failed.value = false; });
watch(() => auth.profile?.id, () => { error.value = ''; });

async function upload(event: Event) {
  const element = event.target as HTMLInputElement;
  const file = element.files?.[0];
  element.value = '';
  if (!file || uploading.value || props.disabled) return;
  error.value = '';
  if (!/\.(png|jpe?g|webp|gif)$/i.test(file.name) || !['image/png', 'image/jpeg', 'image/webp', 'image/gif'].includes(file.type)) {
    error.value = '请选择 PNG、JPEG、WebP 或 GIF 图片。'; return;
  }
  if (file.size === 0 || file.size > 5 * 1024 * 1024) { error.value = '图片不能为空且不能超过 5 MB。'; return; }
  const owner = auth.profile?.id;
  uploading.value = true; emit('busy', true);
  try {
    const response = await service.upload<string>('/api/album/avatarUpload', file);
    if (owner === auth.profile?.id) emit('update:modelValue', response.data);
  } catch (failure) {
    if (owner === auth.profile?.id) error.value = failure instanceof Error ? failure.message : '头像上传失败，请重试。';
  } finally { uploading.value = false; emit('busy', false); }
}
</script>

<template>
  <fieldset class="avatar-picker" :disabled="disabled || uploading">
    <legend>个人头像</legend>
    <div class="avatar-current"><div class="avatar-preview"><img v-if="!failed" :src="preview" alt="待保存的头像预览" width="88" height="88" decoding="async" @error="failed = true" /><AppIcon v-else name="User" :size="32" /></div><div><strong>让大家记住你的声音</strong><p>选择默认头像，或上传一张喜欢的图片。</p><button type="button" class="secondary-button" :aria-busy="uploading" @click="input?.click()"><AppIcon :name="uploading ? 'LoaderCircle' : 'Upload'" :size="16" />{{ uploading ? '正在上传…' : '上传图片' }}</button></div></div>
    <input ref="input" class="avatar-file" type="file" accept="image/png,image/jpeg,image/webp,image/gif" aria-label="选择头像图片" @change="upload" />
    <div class="avatar-presets" role="group" aria-label="默认头像"><button v-for="preset in presets" :key="preset.id" type="button" :title="preset.label" :aria-label="preset.label" :aria-pressed="modelValue === `/avatars/listener-${preset.id}.svg`" @click="emit('update:modelValue', `/avatars/listener-${preset.id}.svg`); error = ''"><img v-if="!failedPresets.includes(preset.id)" :src="`/avatars/listener-${preset.id}.svg`" alt="" width="48" height="48" decoding="async" @error="failedPresets.push(preset.id)" /><AppIcon v-else name="User" :size="24" /><span v-if="modelValue === `/avatars/listener-${preset.id}.svg`"><AppIcon name="Check" :size="12" /></span></button></div>
    <p class="avatar-hint">PNG / JPEG / WebP / GIF · 不超过 5 MB。点击“保存资料”后生效。</p>
    <p v-if="error" class="error-panel" role="alert">{{ error }}</p>
  </fieldset>
</template>

<style scoped>
.avatar-picker{border:0;padding:0;margin:4px 0 12px;min-width:0}.avatar-picker legend{font-size:13px;font-weight:600;margin-bottom:18px}.avatar-current{display:flex;gap:20px;align-items:center}.avatar-current>div:last-child{min-width:0}.avatar-preview{width:88px;height:88px;aspect-ratio:1;flex-shrink:0;border-radius:50%;overflow:hidden;display:grid;place-items:center;background:var(--input-bg)}.avatar-preview img{width:100%;height:100%;object-fit:cover}.avatar-current strong{font-size:14px}.avatar-current p,.avatar-hint{font-size:12px;line-height:1.8;color:var(--muted)}.avatar-current p{margin:7px 0 12px}.avatar-current button{padding:8px 14px;font-size:12px}.avatar-file{display:none}.avatar-presets{display:flex;flex-wrap:wrap;gap:12px;margin:22px 0 12px}.avatar-presets>button{position:relative;display:grid;place-items:center;width:48px;height:48px;padding:3px;border-radius:50%;border:2px solid transparent;background:var(--input-bg);color:var(--muted);transition:background-color var(--motion-hover)}.avatar-presets>button:hover{border-color:var(--muted);background:var(--surface-hover)}.avatar-presets>button[aria-pressed=true]{border-color:var(--primary)}.avatar-presets img{width:100%;height:100%;aspect-ratio:1;border-radius:50%}.avatar-presets span{position:absolute;right:-3px;bottom:-2px;width:18px;height:18px;display:grid;place-items:center;border-radius:50%;background:var(--primary);color:var(--on-primary)}.avatar-picker:disabled{opacity:.65}.avatar-picker button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}.avatar-hint{margin:0}.avatar-picker .error-panel{margin-top:12px}@media(max-width:480px){.avatar-current{align-items:flex-start;gap:14px}.avatar-preview{width:70px;height:70px}.avatar-presets{gap:8px}.avatar-presets>button{width:44px;height:44px}}@media(prefers-reduced-motion:reduce){.avatar-presets>button{transition:none}}
</style>
