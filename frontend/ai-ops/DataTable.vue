<script setup lang="ts">
import type { Row } from './types';
defineProps<{ rows: Row[]; columns: { key: string; label: string }[]; empty?: string }>();
</script>
<template><div class="table-wrap"><table v-if="rows.length"><thead><tr><th v-for="column in columns" :key="column.key" scope="col">{{ column.label }}</th></tr></thead><tbody><tr v-for="(row, index) in rows" :key="index"><td v-for="column in columns" :key="column.key">{{ row[column.key] ?? '—' }}</td></tr></tbody></table><p v-else class="empty">{{ empty || '当前数据范围内没有记录' }}</p></div></template>
