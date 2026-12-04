<script setup lang="ts">
import { computed } from 'vue';

const props = withDefaults(defineProps<{ page: number; pageSize: number; total: number; disabled?: boolean; label?: string }>(), { disabled: false, label: '条内容' });
const emit = defineEmits<{ change: [page: number] }>();
const pages = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)));
const first = computed(() => props.total ? (props.page - 1) * props.pageSize + 1 : 0);
const last = computed(() => Math.min(props.total, props.page * props.pageSize));
</script>

<template>
  <nav v-if="total > 0" class="pagination-controls" aria-label="分页">
    <span>共 {{ total }} {{ label }} · {{ first }}–{{ last }}</span>
    <div><button type="button" :disabled="disabled || page <= 1" @click="emit('change', page - 1)">上一页</button><span aria-live="polite">第 {{ page }} / {{ pages }} 页</span><button type="button" :disabled="disabled || page >= pages" @click="emit('change', page + 1)">下一页</button></div>
  </nav>
</template>

<style scoped>
.pagination-controls { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 14px; margin: 24px 0; padding-top: 16px; border-top: 1px solid var(--line); font-size: 12px; color: var(--muted); }
.pagination-controls div { display: flex; align-items: center; gap: 14px; }
button { border: 1px solid var(--line); border-radius: 7px; padding: 8px 12px; color: var(--text); }
button:disabled { opacity: .4; cursor: not-allowed; }
</style>
