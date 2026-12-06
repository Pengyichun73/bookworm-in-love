<script setup lang="ts">
defineProps<{ selecting: boolean; selected: boolean; title: string }>();
const emit = defineEmits<{ select: [checked: boolean] }>();
</script>

<template><div class="local-selection-item" :class="{ selecting, selected: selecting && selected }"><label v-if="selecting" class="local-item-check"><input type="checkbox" :checked="selected" :aria-label="`选择：${title}`" @change="emit('select', ($event.target as HTMLInputElement).checked)" /><span>{{ selected ? '已选择' : '选择此项' }}</span></label><slot /></div></template>

<style scoped>
.local-selection-item{display:contents}.local-selection-item.selecting{display:flex;flex-direction:column;gap:8px;min-width:0;border:1px solid var(--line);border-radius:12px;padding:6px}.local-selection-item.selecting.selected{border-color:var(--primary)}.local-item-check{display:flex;align-items:center;gap:8px;min-height:32px;font-size:11px;color:var(--muted);padding:4px 8px;cursor:pointer}.local-item-check input{accent-color:var(--primary);width:16px;height:16px}.local-item-check input:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.local-selection-item.selecting>:last-child{flex:1}
</style>
