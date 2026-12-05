<script setup lang="ts">
import { ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { creatorsApi, type PublicCreator } from '../api/creators';
import { isDemoMode } from '../config';
import CreatorCard from './CreatorCard.vue';
import PaginationControls from './PaginationControls.vue';
import ContentSkeleton from './ContentSkeleton.vue';
const props = withDefaults(defineProps<{ keyword?: string; full?: boolean }>(), { keyword: '', full: false });
const route = useRoute();
const router = useRouter();
const records = ref<PublicCreator[]>([]);
const total = ref(0);
const current = ref(1);
const loading = ref(false);
const error = ref('');
let version = 0;
async function load() {
  const request = ++version;
  records.value = []; error.value = ''; total.value = 0;
  if (isDemoMode) { error.value = '连接内容服务后可查看真实创作者。'; return; }
  const parsed = props.full ? Number(route.query.page || 1) : 1;
  current.value = Number.isSafeInteger(parsed) && parsed > 0 && parsed <= 500 ? parsed : 1;
  loading.value = true;
  try {
    const response = await creatorsApi.search(props.keyword, current.value, props.full ? 20 : 6);
    if (request !== version) return;
    records.value = response.data.records; total.value = response.data.total;
  } catch (failure) { if (request === version) error.value = failure instanceof Error ? failure.message : '创作者读取失败'; }
  finally { if (request === version) loading.value = false; }
}
watch([() => props.keyword, () => props.full ? route.query.page : null], load, { immediate: true });
</script>
<template><section class="content-section"><header class="section-heading"><h2>{{ keyword ? '匹配的创作者' : '热门创作者' }}</h2><RouterLink v-if="!full" :to="{ path: '/creators', query: keyword ? { q: keyword } : {} }">查看全部</RouterLink></header><p class="soft-note">按公开专辑累计播放量排序，不代表月活听众或粉丝数。</p><ContentSkeleton v-if="loading" variant="creators" :count="6" label="正在读取创作者" /><div v-else-if="error" class="soft-note" role="alert">{{ error }} <button class="text-link" @click="load">重试</button></div><div v-else-if="records.length" class="creator-grid"><CreatorCard v-for="creator in records" :key="creator.id" :creator="creator" /></div><p v-else class="empty-copy">未找到有公开作品的匹配创作者。</p><PaginationControls v-if="full" :page="current" :page-size="20" :total="total" :disabled="loading" label="位创作者" @change="page => router.push({ query: { ...route.query, page } })" /></section></template>
<style scoped>.creator-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:16px;margin-top:18px}@media(max-width:600px){.creator-grid{grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}}</style>
