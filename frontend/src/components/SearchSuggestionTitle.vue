<script setup lang="ts">
import { computed } from 'vue';
import { searchHighlight } from '../utils/searchHighlight';

const props = defineProps<{ title: string; highlight?: string | null }>();
const parts = computed(() => searchHighlight(props.title, props.highlight));
</script>

<template>
  <strong><template v-for="(part, index) in parts" :key="index"><mark v-if="part.highlighted">{{ part.text }}</mark><template v-else>{{ part.text }}</template></template></strong>
</template>

<style scoped>
mark{background:transparent;color:var(--primary);font-weight:750}
</style>
