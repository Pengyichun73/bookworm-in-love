<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { user } from '../api';
import { useAuthStore } from '../stores/auth';
import { isDemoMode } from '../config';
import { resolveMediaUrl } from '../utils/media';
import { formatTime } from '../utils/storage';
import AppIcon from '../components/AppIcon.vue';
import PaginationControls from '../components/PaginationControls.vue';

const route = useRoute();
const auth = useAuthStore();
const collections = computed(() => route.query.tab === 'collections');
const page = ref(1);
const size = 20;
const total = ref(0);
const loading = ref(false);
const error = ref('');
const records = ref<{ trackId: number; albumId: number; title: string; cover: string; subtitle: string; available: boolean }[]>([]);
let generation = 0;

async function load() {
  const request = ++generation;
  records.value = []; total.value = 0; error.value = ''; loading.value = false;
  if (!auth.isAuthenticated || isDemoMode) return;
  loading.value = true;
  try {
    if (collections.value) {
      const response = await user.getCloudCollections(page.value, size);
      if (request !== generation) return;
      total.value = response.data.total;
      records.value = response.data.records.map(item => ({ trackId: item.trackId, albumId: item.albumId,
        title: item.trackTitle || '声音暂不可用', cover: resolveMediaUrl(item.coverUrl || ''), subtitle: '已收藏到当前账号', available: Boolean(item.trackTitle) }));
    } else {
      const response = await user.getCloudListens(page.value, size);
      if (request !== generation) return;
      total.value = response.data.total;
      records.value = response.data.records.map(item => ({ trackId: item.trackId, albumId: item.albumId, title: item.title,
        cover: resolveMediaUrl(item.coverUrl || ''), subtitle: `${item.albumTitle || '历史声音'} · 上次听到 ${formatTime(Number(item.position || 0))}${item.duration ? ` / ${formatTime(Number(item.duration))}` : ''}`, available: item.available }));
    }
  } catch (failure) { if (request === generation) error.value = failure instanceof Error ? failure.message : '云端记录暂不可用'; }
  finally { if (request === generation) loading.value = false; }
}

watch([() => route.query.tab, () => auth.token], () => { page.value = 1; void load(); }, { immediate: true });
function changePage(next: number) { if (!loading.value) { page.value = next; void load(); } }
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">同一账号 · 云端同步</span><h1>{{ collections ? '收藏声音' : '云端收听记录' }}</h1><p>这里展示当前账号的云端记录，与浏览器本地书架分别保存。</p></div><RouterLink class="text-link" to="/profile">个人主页<AppIcon name="ArrowRight" :size="14" /></RouterLink></section>
  <nav class="detail-tabs" aria-label="云端记录类型"><RouterLink :class="{ selected: !collections }" to="/activity?tab=history">收听记录</RouterLink><RouterLink :class="{ selected: collections }" to="/activity?tab=collections">收藏声音</RouterLink></nav>
  <section v-if="!auth.isAuthenticated || isDemoMode" class="empty-state"><AppIcon name="Lock" :size="36" /><h2>{{ isDemoMode ? '云端服务尚未连接' : '登录后查看自己的记录' }}</h2><RouterLink class="primary-button" to="/login">登录 / 注册</RouterLink></section>
  <div v-else-if="loading" class="loading-panel" role="status"><AppIcon name="LoaderCircle" class="spin" />正在读取云端记录…</div>
  <div v-else-if="error" class="error-panel" role="alert">{{ error }} <button class="text-link" @click="load">重新读取</button></div>
  <div v-else-if="records.length" class="cloud-activity-list"><article v-for="item in records" :key="item.trackId"><div class="cloud-activity-cover"><img v-if="item.cover" :src="item.cover" alt="" loading="lazy" /><AppIcon v-else name="Headphones" :size="25" /></div><div class="cloud-activity-copy"><RouterLink v-if="item.available" :to="`/track/${item.trackId}`"><h2>{{ item.title }}</h2></RouterLink><h2 v-else>{{ item.title }}</h2><p>{{ item.subtitle }}</p></div><RouterLink v-if="item.available" class="text-link" :to="`/track/${item.trackId}`">打开声音<AppIcon name="ArrowUpRight" :size="15" /></RouterLink><span v-else class="quiet-tag">暂不可用</span></article></div>
  <section v-else class="empty-state"><AppIcon :name="collections ? 'Heart' : 'History'" :size="36" /><h2>{{ collections ? '还没有收藏声音' : '云端旅程还没开始' }}</h2><RouterLink class="primary-button" to="/">发现好声音</RouterLink></section>
  <PaginationControls :page="page" :page-size="size" :total="total" :disabled="loading" label="条记录" @change="changePage" />
</template>

<style scoped>
.detail-tabs{gap:8px;margin-bottom:22px}.detail-tabs>a{padding:10px 18px;border-radius:24px;background:var(--surface);font-size:13px}.detail-tabs>a.selected{background:#fff;color:#121212}.cloud-activity-list{background:var(--surface);border-radius:8px;overflow:hidden}.cloud-activity-list>article{display:flex;align-items:center;gap:18px;padding:16px 20px}.cloud-activity-list>article:hover{background:var(--raised)}.cloud-activity-cover{width:58px;height:58px;display:grid;place-items:center;background:var(--raised);flex-shrink:0;overflow:hidden;border-radius:5px;color:var(--muted)}.cloud-activity-cover img{width:100%;height:100%;object-fit:cover}.cloud-activity-copy{flex:1;min-width:0}.cloud-activity-copy h2{font-size:15px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.cloud-activity-copy p{font-size:12px;color:var(--muted);margin-top:9px;line-height:1.6}.text-link{display:inline-flex;align-items:center;gap:6px;font-size:12px;white-space:nowrap}@media(max-width:720px){.cloud-activity-list>article{gap:12px;padding:14px}.cloud-activity-cover{width:44px;height:44px}.cloud-activity-copy h2{font-size:13px}.cloud-activity-list .text-link{font-size:0}.cloud-activity-copy p{font-size:10px}}
</style>
