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
const pageSize = computed(() => props.full ? 20 : 4);
const firstRank = computed(() => (page.value - 1) * pageSize.value + 1);
const matches = computed(() => {
  if (!records.value.length) return [];
  const literal = new RegExp(query.value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'iu');
  return records.value.map(track => {
    const title = track.trackTitle;
    const hit = literal.exec(title);
    return { track, before: hit ? title.slice(0, hit.index) : title, hit: hit?.[0],
      after: hit ? title.slice(hit.index + hit[0].length) : '' };
  });
});
watch([query, page, () => props.full, retry], async (_, __, onCleanup) => {
  const controller = new AbortController();
  onCleanup(() => controller.abort());
  error.value = '';
  records.value = [];
  more.value = false;
  busy.value = !!query.value && query.value.length <= 80 && !isDemoMode;
  emit('loading', busy.value);
  if (!busy.value) return;
  try {
    const response = await creatorsApi.searchTracks(query.value, page.value, pageSize.value, controller.signal);
    if (controller.signal.aborted) return;
    records.value = response.data.records;
    more.value = response.data.hasMore;
  } catch (failure) {
    if (controller.signal.aborted) return;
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
    <ContentSkeleton v-else-if="busy" variant="rows" label="正在查找声音" />
    <template v-else-if="matches.length">
      <p class="match-order" role="status">第 {{ firstRank }}–{{ firstRank + matches.length - 1 }} 条 · 完整曲名优先，同类结果按命中位置排序</p>
      <ol class="track-matches" :start="firstRank">
        <li v-for="({ track, before, hit, after }, index) in matches" :key="track.trackId">
          <RouterLink :to="`/track/${track.trackId}`" class="match-link">
            <span class="match-rank" aria-hidden="true">{{ firstRank + index }}</span>
            <SearchSuggestionArtwork kind="track" :cover="track.coverUrl" :priority="index === 0 ? 'high' : index >= 4 ? 'low' : undefined" />
            <span class="match-copy">
              <strong :title="track.trackTitle">{{ before }}<mark v-if="hit">{{ hit }}</mark>{{ after }}</strong>
              <small>{{ track.albumTitle }} · {{ track.creator ? '创作者 ' + track.creator : '暂无创作者信息' }}</small>
            </span>
          </RouterLink>
          <AccessBadge v-if="['0101', '0102', '0103'].includes(track.payType)" :state="track.payType !== '0101' && Number(track.freePreview) === 1 ? 'PREVIEW' : undefined" :pay-type="track.payType" :price-type="track.priceType" />
          <small v-else>查看收听条件</small>
          <span class="duration">{{ track.mediaDuration != null && track.mediaDuration > 0 ? formatTime(track.mediaDuration) : '—' }}</span>
        </li>
      </ol>
    </template>
    <p v-else class="empty-copy" role="status">{{ page > 1 ? '本页暂无声音，请返回上一页。' : '没有找到匹配的公开声音。' }}</p>
    <nav v-if="full && (page > 1 || more) && query && !isDemoMode" class="track-pages" aria-label="声音分页">
      <button class="text-link" :disabled="busy || page <= 1" @click="emit('page', page - 1)">上一页</button><span>第 {{ page }} 页</span>
      <button class="text-link" :disabled="busy || !more || page >= 500" @click="emit('page', page + 1)">下一页</button>
      <small v-if="page === 500 && more">请缩小关键词以查找更多结果。</small>
    </nav>
  </section>
</template>

<style scoped>
.match-order{margin:0 0 8px;color:var(--muted);font-size:12px;line-height:1.6}
.match-rank{flex:none;min-width:2ch;font-size:12px;color:var(--muted);font-variant-numeric:tabular-nums;text-align:right}
.track-matches[start="1"] li:first-child .match-rank,.match-copy mark{color:var(--primary);font-weight:700;background:transparent}
.match-link:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px;border-radius:4px}
@media(max-width:520px){.track-matches .match-link{gap:7px}.track-matches li .match-copy strong{white-space:normal;overflow-wrap:anywhere;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical}.track-pages{flex-wrap:wrap}}
.track-matches{list-style:none;margin:0;padding:0}.track-matches li{display:grid;grid-template-columns:minmax(0,1fr) auto 4ch;align-items:center;gap:12px;padding:8px;border-radius:8px}.track-matches li:hover,.track-matches li:focus-within{background:var(--surface-hover)}.match-link{display:flex;gap:12px;align-items:center;min-width:0}.match-link>span:last-child{min-width:0}.match-link strong,.match-link small{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.match-link small,.duration,.track-pages{color:var(--muted);font-size:12px}.duration,.track-pages{font-variant-numeric:tabular-nums}.track-pages{display:flex;gap:16px;align-items:center;margin-top:12px}.duration{text-align:right}@media(max-width:520px){.track-matches li{grid-template-columns:minmax(0,1fr) auto}.duration{display:none}}
</style>
