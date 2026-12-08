<script setup lang="ts">
import AppIcon from './AppIcon.vue';
import { ref, watch } from 'vue';
import { resolveMediaUrl } from '../utils/media';
const props = defineProps<{ cover?: string; disabled?: boolean }>();
const failed = ref(false);
watch(() => props.cover, () => { failed.value = false; });
defineEmits<{ click: [] }>();
</script>
<template><button type="button" class="reel-preview-entry" :disabled="disabled" title="滚动浏览此专辑或书架的曲目预览" aria-label="滚动预览曲目" @click="$emit('click')"><span class="reel-entry-cover"><img v-if="cover && !failed" :src="resolveMediaUrl(cover)" alt="" width="30" height="40" decoding="async" @error="failed = true" /><AppIcon v-else name="AudioLines" :size="17" /></span><span>滚动预览曲目</span></button></template>
<style scoped>
.reel-preview-entry{display:inline-flex;align-items:center;gap:10px;min-height:48px;padding:4px 14px 4px 6px;border-radius:999px;border:1px solid var(--border-interactive);background:transparent;color:var(--text);font-size:calc(12px * var(--font-scale,1));font-weight:600;flex-shrink:0}.reel-entry-cover{height:40px;width:30px;display:grid;place-items:center;overflow:hidden;border-radius:4px;background:var(--surface-elevated);box-shadow:inset 0 0 0 1px var(--line)}.reel-entry-cover img{width:100%;height:100%;object-fit:cover}.reel-preview-entry:hover:not(:disabled){background:var(--surface-elevated);border-color:var(--muted)}.reel-preview-entry:active:not(:disabled){transform:scale(.96)}.reel-preview-entry:disabled{opacity:.4;cursor:not-allowed}.reel-preview-entry:focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}
</style>
