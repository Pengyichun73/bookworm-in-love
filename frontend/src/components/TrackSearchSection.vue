<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import { creatorsApi, type PublicTrackMatch } from '../api/creators';
import { isDemoMode } from '../config';
import { formatTime } from '../utils/storage';
import SearchSuggestionArtwork from './SearchSuggestionArtwork.vue';
import ContentSkeleton from './ContentSkeleton.vue';
import AccessBadge from './AccessBadge.vue';

const props = defineProps<{ keyword: string; full: boolean; page: number }>();
const emit = defineEmits<{ loading: [boolean]; page: [number]; expand: [] }>();
const records = ref<PublicTrackMatch[]>([]);
const more = ref(false);
const error = ref('');
const busy = ref(false);
const retry = ref(0);
const query = computed(() => props.keyword.trim());
const page = computed(() => props.full ? props.page : 1);
watch([query, page, () => props.full, retry], async (_, __, onCleanup) => {
  const controller = new AbortController();
  onCleanup(() => controller.abort());
  error.value = '';
  busy.value = !!query.value && query.value.length <= 80 && !isDemoMode;
  emit('loading', busy.value);
  if (!busy.value) { records.value = []; more.value = false; return; }
  try {
    const response = await creatorsApi.searchTracks(query.value, page.value, props.full ? 20 : 4, controller.signal);
    if (controller.signal.aborted) return;
    records.value = response.data.records;
    more.value = response.data.hasMore;
  } catch (failure) {
    if (controller.signal.aborted) return;
    records.value = []; more.value = false;
    error.value = failure instanceof Error ? failure.message : '声音暂时无法读取';
  } finally {
    if (!controller.signal.aborted) { busy.value = false; emit('loading', false); }
  }
}, { immediate: true });
onBeforeUnmount(() => emit('loading', false));
</script>

<template>
  <section class="content-section" aria-label="匹配的声音" :aria-busy="busy">
    <header class="section-heading"><h2>声音</h2><button v-if="!full && more" class="text-link" :disabled="busy" @click="emit('expand')">查看全部声音</button></header>
    <p v-if="isDemoMode" class="empty-copy">连接内容服务后可搜索真实声音。</p>
    <p v-else-if="!query" class="empty-copy">输入曲名或声音标题开始搜索。</p>
    <p v-else-if="query.length > 80" class="empty-copy">请将声音关键词缩短至 80 字以内。</p>
    <p v-else-if="error" class="soft-note" role="alert">{{ error }} <button class="text-link" @click="retry++">重试</button></p>
    <ContentSkeleton v-else-if="busy && !records.length" variant="rows" label="正在查找声音" />
    <ul v-else-if="records.length" class="track-matches" :inert="busy">
      <li v-for="track in records" :key="track.trackId">
        <RouterLink :to="`/track/${track.trackId}`" class="match-link"><SearchSuggestionArtwork :cover="track.coverUrl" /><span><strong>{{ track.trackTitle }}</strong><small>{{ track.albumTitle }} · {{ track.creator || '暂无创作者信息' }}</small></span></RouterLink>
        <AccessBadge v-if="['0101', '0102', '0103'].includes(track.payType)" :state="track.payType !== '0101' && Number(track.freePreview) === 1 ? 'PREVIEW' : undefined" :pay-type="track.payType" :price-type="track.priceType" />
        <small v-else>查看收听条件</small>
        <span class="duration">{{ track.mediaDuration != null && track.mediaDuration > 0 ? formatTime(track.mediaDuration) : '—' }}</span>
      </li>
    </ul>
    <p v-else class="empty-copy">没有找到匹配的公开声音。</p>
    <nav v-if="full && (page > 1 || more) && query && !isDemoMode" class="track-pages" aria-label="声音分页">
      <button class="text-link" :disabled="busy || page <= 1" @click="emit('page', page - 1)">上一页</button><span>第 {{ page }} 页</span>
      <button class="text-link" :disabled="busy || !more || page >= 500" @click="emit('page', page + 1)">下一页</button>
      <small v-if="page === 500 && more">请缩小关键词以查找更多结果。</small>
    </nav>
  </section>
</template>

<style scoped>
.track-matches{list-style:none;margin:0;padding:0}.track-matches li{display:grid;grid-template-columns:minmax(0,1fr) auto 4ch;align-items:center;gap:12px;padding:8px;border-radius:8px}.track-matches li:hover,.track-matches li:focus-within{background:var(--surface-hover)}.match-link{display:flex;gap:12px;align-items:center;min-width:0}.match-link>span:last-child{min-width:0}.match-link strong,.match-link small{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.match-link small,.duration,.track-pages{color:var(--muted);font-size:12px}.duration,.track-pages{font-variant-numeric:tabular-nums}.track-pages{display:flex;gap:16px;align-items:center;margin-top:12px}.duration{text-align:right}@media(max-width:520px){.track-matches li{grid-template-columns:minmax(0,1fr) auto}.duration{display:none}}
</style>
