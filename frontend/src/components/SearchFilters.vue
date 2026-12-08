<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter, type LocationQueryRaw } from 'vue-router';
import { courseService } from '../api';
import type { CategoryTreeInterface } from '../api/category/interfaces';
import type { AttributeListInterface } from '../api/albums/interfaces';
import { isDemoMode } from '../config';
import { categories } from '../data/catalog';
import { readSearchFilters, searchSortOptions } from '../utils/searchFilters';
import AppIcon from './AppIcon.vue';

const route = useRoute();
const emit = defineEmits<{ loading: [value: boolean] }>();
const router = useRouter();
const tree = ref<CategoryTreeInterface[]>([]);
const attributes = ref<AttributeListInterface[]>([]);
const treeLoading = ref(false);
const attributeLoading = ref(false);
const treeError = ref('');
const attributeError = ref('');
const filters = computed(() => readSearchFilters(route.query));
const level1 = computed(() => tree.value.find(item => item.categoryId === filters.value.category1Id));
const level2 = computed(() => level1.value?.categoryChild?.find(item => item.categoryId === filters.value.category2Id));
const active = computed(() => Boolean(route.query.category || route.query.category2 || route.query.category3 || filters.value.order || filters.value.attributeList.length));
let attributeVersion = 0;
let treeVersion = 0;
let controller: AbortController | undefined;

async function loadTree() {
  if (isDemoMode) return;
  const version = ++treeVersion;
  treeLoading.value = true;
  treeError.value = '';
  try {
    const response = await courseService.getAllCategory();
    if (version === treeVersion) tree.value = response.data as unknown as CategoryTreeInterface[];
  } catch (failure) { if (version === treeVersion) treeError.value = failure instanceof Error ? failure.message : '分类暂不可用'; }
  finally { if (version === treeVersion) treeLoading.value = false; }
}
async function loadAttributes() {
  const version = ++attributeVersion;
  controller?.abort();
  controller = undefined;
  attributes.value = [];
  attributeError.value = '';
  attributeLoading.value = false;
  if (isDemoMode || !filters.value.category1Id) return;
  const operation = new AbortController();
  controller = operation;
  attributeLoading.value = true;
  try {
    const response = await courseService.getAttrList(filters.value.category1Id, operation.signal);
    if (version === attributeVersion) attributes.value = response.data;
  } catch (failure) { if (version === attributeVersion) attributeError.value = failure instanceof Error ? failure.message : '标签暂不可用'; }
  finally { if (version === attributeVersion) attributeLoading.value = false; }
}
function value(event: Event) { return (event.target as HTMLSelectElement).value; }
function category(level: 1 | 2 | 3, selected: string) {
  const query: LocationQueryRaw = { ...route.query, page: undefined };
  if (level === 1) { query.category = selected || undefined; query.category2 = undefined; query.category3 = undefined; query.attribute = undefined; }
  else if (level === 2) { query.category2 = selected || undefined; query.category3 = undefined; }
  else query.category3 = selected || undefined;
  void router.push({ query });
}
function attribute(attributeId: number, selected: string) {
  const pairs = filters.value.attributeList.filter(pair => pair.split(':')[0] !== String(attributeId));
  if (selected) pairs.push(`${attributeId}:${selected}`);
  void router.push({ query: { ...route.query, attribute: pairs.length ? pairs : undefined, page: undefined } });
}
function selectedAttribute(attributeId: number) { return filters.value.attributeList.find(pair => pair.split(':')[0] === String(attributeId))?.split(':')[1] || ''; }
function reset() { void router.push({ query: { ...route.query, category: undefined, category2: undefined, category3: undefined, attribute: undefined, order: undefined, page: undefined } }); }
onMounted(() => { void loadTree(); });
watch(() => filters.value.category1Id, () => { void loadAttributes(); }, { immediate: true });
watch(() => treeLoading.value || attributeLoading.value, value => emit('loading', value), { immediate: true, flush: 'sync' });
onBeforeUnmount(() => { treeVersion++; attributeVersion++; controller?.abort(); emit('loading', false); });
</script>

<template>
  <section class="search-filter-panel" aria-labelledby="search-filter-title">
    <header><h2 id="search-filter-title"><AppIcon name="Filter" :size="16" />筛选专辑内容</h2><button type="button" :disabled="!active" @click="reset">清除筛选</button></header>
    <div class="search-filter-fields">
      <label><span>一级分类</span><select :value="isDemoMode ? String(route.query.category || '') : filters.category1Id || ''" :disabled="treeLoading || Boolean(treeError)" @change="category(1, value($event))"><option value="">全部分类</option><template v-if="isDemoMode"><option v-for="name in categories.slice(1)" :key="name" :value="name">{{ name }}</option></template><template v-else><option v-for="item in tree" :key="item.categoryId" :value="item.categoryId">{{ item.categoryName }}</option></template></select></label>
      <label v-if="level1?.categoryChild?.length"><span>二级分类</span><select :value="filters.category2Id || ''" @change="category(2, value($event))"><option value="">全部子分类</option><option v-for="item in level1.categoryChild" :key="item.categoryId" :value="item.categoryId">{{ item.categoryName }}</option></select></label>
      <label v-if="level2?.categoryChild?.length"><span>三级分类</span><select :value="filters.category3Id || ''" @change="category(3, value($event))"><option value="">全部细分分类</option><option v-for="item in level2.categoryChild" :key="item.categoryId" :value="item.categoryId">{{ item.categoryName }}</option></select></label>
      <label v-for="item in attributes" :key="item.id"><span>{{ item.attributeName }}</span><select :value="selectedAttribute(item.id)" @change="attribute(item.id, value($event))"><option value="">全部{{ item.attributeName }}</option><option v-for="option in item.attributeValueList" :key="option.id" :value="option.id">{{ option.valueName }}</option></select></label>
      <label v-if="!isDemoMode"><span>排序方式</span><select :value="filters.order" @change="router.push({ query: { ...route.query, order: value($event) || undefined, page: undefined } })"><option v-for="option in searchSortOptions" :key="option.value" :value="option.value">{{ option.label }}</option></select></label>
    </div>
    <p v-if="treeError" class="filter-error" role="status">{{ treeError }} <button type="button" @click="loadTree">重新读取分类</button></p>
    <p v-else-if="treeLoading || attributeLoading" role="status">正在读取可用筛选条件…</p>
    <p v-if="attributeError" class="filter-error" role="status">{{ attributeError }} <button type="button" @click="loadAttributes">重新读取标签</button></p>
    <p>{{ isDemoMode ? '离线模式仅演示分类筛选，不模拟真实排序。' : '分类与标签来自当前目录；条件作用于全部匹配专辑，而非只过滤当前页。创作者结果独立按关键词匹配。' }}</p>
  </section>
</template>

<style scoped>
.search-filter-panel{padding:18px 20px;border:1px solid var(--line);border-radius:var(--radius-panel);background:var(--surface-elevated)}.search-filter-panel header{display:flex;align-items:center;justify-content:space-between;gap:16px;margin-bottom:16px}.search-filter-panel h2{display:flex;align-items:center;gap:8px;font-size:14px;font-weight:650}.search-filter-panel header button,.filter-error button{font-size:11px;color:var(--text);text-decoration:underline;text-underline-offset:3px}.search-filter-panel button:disabled{opacity:.4;cursor:default}.search-filter-fields{display:flex;align-items:flex-end;flex-wrap:wrap;gap:12px}.search-filter-fields label{display:grid;gap:7px;flex:1 1 155px;min-width:0;max-width:280px}.search-filter-fields label>span{color:var(--muted);font-size:11px}.search-filter-fields select{font:inherit;font-size:12px;min-height:40px;width:100%;max-width:100%;padding:8px 28px 8px 12px;border:1px solid var(--line);border-radius:8px;background:var(--input-bg);color:var(--text)}.search-filter-panel>p{font-size:11px;color:var(--muted);line-height:1.8;margin-top:12px}.search-filter-panel :is(select,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}@media(max-width:720px){.search-filter-panel{padding:16px}.search-filter-fields{gap:12px 10px}.search-filter-fields label{flex-basis:calc(50% - 10px);max-width:none}}
</style>
