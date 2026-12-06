<script setup lang="ts">
import { useId } from 'vue';
import type { CollectionView } from '../composables/useCollectionView';
import AppIcon from './AppIcon.vue';

defineProps<{ view: CollectionView; filter: string; sort: string; filterLabel: string; sortOptions: { value: string; label: string }[]; disabled?: boolean; storageError?: boolean }>();
const emit = defineEmits<{ 'update:view': [view: CollectionView]; 'update:filter': [filter: string]; 'update:sort': [sort: string] }>();
const filterId = useId();
const sortId = useId();
const views: { value: CollectionView; label: string; icon: string }[] = [
  { value: 'grid', label: '网格', icon: 'LayoutGrid' }, { value: 'list', label: '列表', icon: 'ListMusic' }, { value: 'compact', label: '紧凑', icon: 'Menu' },
];
</script>

<template>
  <section class="collection-toolbar" aria-label="馆藏显示和筛选">
    <div class="collection-view-switch" role="group" aria-label="内容布局"><button v-for="item in views" :key="item.value" type="button" :aria-pressed="view === item.value" :aria-label="`${item.label}视图`" @click="emit('update:view', item.value)"><AppIcon :name="item.icon" :size="15" /><span>{{ item.label }}</span></button></div>
    <div class="collection-filter"><label :for="filterId">{{ filterLabel }}</label><div><input :id="filterId" :value="filter" type="search" maxlength="200" :disabled="disabled" placeholder="输入筛选关键词…" @input="emit('update:filter', ($event.target as HTMLInputElement).value)" /><button v-if="filter" type="button" @click="emit('update:filter', '')">清空</button></div></div>
    <label class="collection-sort" :for="sortId"><span>排序</span><select :id="sortId" :value="sort" :disabled="disabled" @change="emit('update:sort', ($event.target as HTMLSelectElement).value)"><option v-for="option in sortOptions" :key="option.value" :value="option.value">{{ option.label }}</option></select></label>
    <p v-if="storageError" class="collection-storage-note" role="status">布局已切换，但浏览器无法保存显示偏好。</p>
  </section>
</template>

<style scoped>
.collection-toolbar{display:flex;align-items:flex-end;gap:16px;flex-wrap:wrap;min-width:0}.collection-view-switch{display:flex;gap:3px;background:var(--surface-elevated);padding:4px;border:1px solid var(--line);border-radius:999px;flex-shrink:0}.collection-view-switch button{display:flex;align-items:center;gap:5px;padding:8px 10px;border-radius:999px;color:var(--muted);font-size:11px;min-height:34px}.collection-view-switch button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}.collection-filter{flex:1;min-width:min(200px,100%)}.collection-filter>label,.collection-sort>span{display:block;font-size:11px;color:var(--muted);margin-bottom:6px}.collection-filter>div{display:flex;align-items:center;gap:8px}.collection-filter input,.collection-sort select{background:var(--surface-elevated);border:1px solid var(--line);border-radius:18px;color:var(--text);padding:9px 12px;min-height:38px;font:inherit;font-size:12px;min-width:0}.collection-filter input{width:100%;max-width:360px}.collection-filter button{font-size:12px;color:var(--muted);white-space:nowrap;padding:8px}.collection-sort select{max-width:100%}.collection-toolbar :is(button,input,select):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.collection-toolbar :disabled{opacity:.45;cursor:not-allowed}.collection-storage-note{flex-basis:100%;color:var(--muted);font-size:11px;line-height:1.7;margin:0}
@media(max-width:720px){.collection-toolbar{gap:12px}.collection-view-switch{width:fit-content}.collection-filter{flex-basis:100%}.collection-filter input{max-width:none}.collection-sort{max-width:100%}}
</style>
