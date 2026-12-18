<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { certificationsApi } from '../api/certifications';
const props = defineProps<{ userId?: number; previewType?: 'singer' | 'official' }>();
const label = ref('');
const displayLabel = computed(() => props.previewType ? props.previewType === 'singer' ? '歌手认证' : '官方账号认证' : label.value);
watch(() => props.userId, (id, _, onCleanup) => {
  label.value = '';
  if (!id) return;
  const controller = new AbortController();
  onCleanup(() => controller.abort());
  void certificationsApi.badge(id, controller.signal).then(result => {
    if (!controller.signal.aborted) label.value = result.data.label || '';
  }).catch(() => { if (!controller.signal.aborted) label.value = ''; });
}, { immediate: true });
</script>
<template><span v-if="displayLabel" class="certification-badge" :title="previewType ? '仅样式预览，不代表已获得认证' : '身份由平台人工核验；不代表所有作品版权均已核验'">✓ {{ displayLabel }}</span></template>
<style scoped>.certification-badge{display:inline-flex;align-items:center;padding:4px 10px;border-radius:999px;font-size:12px;font-weight:600;background:var(--accent-soft);color:var(--primary);line-height:1.5}</style>
