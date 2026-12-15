<script setup lang="ts">
import { ref, watch } from 'vue';
import { certificationsApi } from '../api/certifications';
const props = defineProps<{ userId?: number }>();
const label = ref('');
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
<template><span v-if="label" class="certification-badge" title="身份由平台人工核验；不代表所有作品版权均已核验">✓ {{ label }}</span></template>
<style scoped>.certification-badge{display:inline-flex;align-items:center;padding:4px 10px;border-radius:999px;font-size:12px;font-weight:600;background:var(--accent-soft);color:var(--primary);line-height:1.5}</style>
