<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { user } from '../api';
import { useAuthStore } from '../stores/auth';
import { usePlayerStore } from '../stores/player';
import { isDemoMode } from '../config';
import { resolveMediaUrl } from '../utils/media';
import { formatTime } from '../utils/storage';
import AppIcon from '../components/AppIcon.vue';
import PaginationControls from '../components/PaginationControls.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import CollectionToolbar from '../components/CollectionToolbar.vue';
import { useCollectionView } from '../composables/useCollectionView';
import { orderCollection } from '../utils/collection';

const route = useRoute();
const auth = useAuthStore();
const player = usePlayerStore();
const collections = computed(() => route.query.tab === 'collections');
const presentation = useCollectionView(() => collections.value ? 'cloud-collections' : 'cloud-history');
const filter = ref('');
const sort = ref('source');
const keyword = computed(() => filter.value.trim().toLocaleLowerCase());
const sortOptions = [{ value: 'source', label: '服务端原序（当前页）' }, { value: 'title-asc', label: '标题升序（当前页）' }, { value: 'title-desc', label: '标题降序（当前页）' }];
const page = ref(1);
const size = 20;
const total = ref(0);
const loading = ref(false);
const error = ref('');
const records = ref<{ trackId: number; albumId: number; title: string; cover: string; subtitle: string; available: boolean; progressRatio: number | null; position: number | null }[]>([]);
const visibleRecords = computed(() => orderCollection(records.value.filter(item => item.title.toLocaleLowerCase().includes(keyword.value)), sort.value, item => item.title));
const failedCovers = reactive(new Set<string>());
let generation = 0;
function hasValidCover(url: string) { return Boolean(url && !failedCovers.has(url)); }
function markCoverFailed(url: string) { if (url) failedCovers.add(url); }

async function load() {
  const request = ++generation;
  const sessionRevision = auth.sessionRevision;
  const userId = auth.profile?.id;
  const valid = () => request === generation && sessionRevision === auth.sessionRevision && userId === auth.profile?.id;
  records.value = []; total.value = 0; error.value = ''; loading.value = false;
  if (!auth.isAuthenticated || isDemoMode) return;
  loading.value = true;
  try {
    if (collections.value) {
      const response = await user.getCloudCollections(page.value, size);
      if (!valid()) return;
      total.value = response.data.total;
      records.value = response.data.records.map(item => ({ trackId: item.trackId, albumId: item.albumId,
        title: item.trackTitle || '声音暂不可用', cover: resolveMediaUrl(item.coverUrl || ''), subtitle: '已收藏到当前账号', available: Boolean(item.trackTitle), progressRatio: null, position: null }));
    } else {
      const response = await user.getCloudListens(page.value, size);
      if (!valid()) return;
      total.value = response.data.total;
      records.value = response.data.records.map(item => {
        const position = Number(item.position || 0);
        const duration = Number(item.duration || 0);
        return { trackId: item.trackId, albumId: item.albumId, title: item.title,
          cover: resolveMediaUrl(item.coverUrl || ''), subtitle: `${item.albumTitle || '历史声音'} · 上次听到 ${formatTime(position)}${duration > 0 ? ` / ${formatTime(duration)}` : ''}`, available: item.available,
          progressRatio: Number.isFinite(position) && Number.isFinite(duration) && duration > 0 ? Math.min(1, Math.max(0, position / duration)) : null,
          position: typeof item.position === 'number' && Number.isFinite(position) && position >= 0 ? position : null };
      });
    }
  } catch (failure) { if (valid()) error.value = failure instanceof Error ? failure.message : '云端记录暂不可用'; }
  finally { if (valid()) loading.value = false; }
}

watch([() => route.query.tab, () => auth.token, () => auth.isAuthenticated, () => auth.sessionRevision, () => auth.profile?.id], () => { page.value = 1; filter.value = ''; sort.value = 'source'; void load(); }, { immediate: true });
function changePage(next: number) { if (!loading.value) { page.value = next; void load(); } }
onBeforeUnmount(() => { generation++; });
</script>

<template>
  <div class="cloud-page" :class="`collection-view-${presentation.view.value}`">
  <section class="cloud-heading"><div><span class="eyebrow">同一账号 · 云端同步</span><h1>{{ collections ? '收藏声音' : '云端收听记录' }}</h1><p>这里展示当前账号的云端记录，与浏览器本地书架分别保存。</p></div><RouterLink class="cloud-profile-link" to="/profile">个人主页<AppIcon name="ArrowRight" :size="14" /></RouterLink></section>
  <nav class="cloud-tabs" aria-label="云端记录类型"><RouterLink :aria-current="!collections ? 'page' : undefined" to="/activity?tab=history">收听记录</RouterLink><RouterLink :aria-current="collections ? 'page' : undefined" to="/activity?tab=collections">收藏声音</RouterLink></nav>
  <template v-if="auth.isAuthenticated && !isDemoMode"><CollectionToolbar :view="presentation.view.value" :filter="filter" :sort="sort" :sort-options="sortOptions" filter-label="仅筛选当前页声音标题" :disabled="loading" :storage-error="presentation.storageError.value" @update:view="presentation.select" @update:filter="filter = $event" @update:sort="sort = $event" /><p class="cloud-scope-note" role="status">来源：当前账号 · {{ collections ? '云端收藏' : '云端收听' }}。仅处理第 {{ page }} 页已载入 {{ records.length }} 项，当前页匹配 {{ visibleRecords.length }} 项；筛选不代表全库搜索，分页总数仍为服务端 {{ total }} 项。</p></template>
  <div v-if="auth.isAuthenticated && !isDemoMode && !collections" class="cloud-resume-tools"><button class="cloud-open" type="button" :disabled="player.loading" @click="player.resumeLatest()"><AppIcon name="Play" :size="15" />继续最近收听</button><p>比较当前账号的本机与云端最近记录；播放仍需通过权限校验。</p></div>
  <section v-if="!auth.isAuthenticated || isDemoMode" class="empty-state"><AppIcon name="Lock" :size="36" /><h2>{{ isDemoMode ? '云端服务尚未连接' : '登录后查看自己的记录' }}</h2><RouterLink class="primary-button" to="/login">登录 / 注册</RouterLink></section>
  <ContentSkeleton v-else-if="loading" :variant="presentation.view.value === 'grid' ? 'cards' : 'rows'" :count="6" label="正在读取云端记录" />
  <div v-else-if="error" class="error-panel" role="alert">{{ error }} <button class="text-link" @click="load">重新读取</button></div>
  <div v-else-if="visibleRecords.length" class="cloud-records">
    <article v-for="item in visibleRecords" :key="item.trackId" class="cloud-row">
      <div class="cloud-cover"><img v-if="hasValidCover(item.cover)" :key="item.cover" :src="item.cover" alt="" width="58" height="58" loading="lazy" decoding="async" @error="markCoverFailed(item.cover)" /><AppIcon v-else name="Headphones" :size="25" /></div>
      <div class="cloud-copy"><RouterLink v-if="item.available" :to="`/track/${item.trackId}`"><h2>{{ item.title }}</h2></RouterLink><h2 v-else>{{ item.title }}</h2><p>{{ item.subtitle }}</p><span v-if="item.progressRatio !== null" class="cloud-progress" aria-hidden="true"><i :style="{ transform: `scaleX(${item.progressRatio})` }" /></span></div>
      <div v-if="item.available" class="cloud-row-actions"><button v-if="!collections && item.position !== null" class="cloud-open" type="button" :disabled="player.loading" :aria-label="`从云端记录 ${formatTime(item.position)} 继续：${item.title}`" @click="player.resumeCloudRecord(item.albumId, item.trackId, item.position)">从此处继续</button><RouterLink class="cloud-open" :to="`/track/${item.trackId}`" :aria-label="`打开声音：${item.title}`"><span class="cloud-open-full">打开声音</span><span class="cloud-open-short" aria-hidden="true">打开</span><AppIcon name="ArrowUpRight" :size="15" /></RouterLink></div><span v-else class="quiet-tag">暂不可用</span>
    </article>
  </div>
  <section v-else-if="keyword" class="empty-state"><AppIcon name="Search" :size="32" /><h2>当前页没有匹配的声音</h2><p>这不代表全部云端记录为空，可清空筛选或使用下方分页查看其他页。</p><button type="button" class="secondary-button" @click="filter = ''">清空当前页筛选</button></section>
  <section v-else class="empty-state"><AppIcon :name="collections ? 'Heart' : 'History'" :size="36" /><h2>{{ collections ? '还没有收藏声音' : '云端旅程还没开始' }}</h2><RouterLink class="primary-button" to="/">发现好声音</RouterLink></section>
  <PaginationControls :page="page" :page-size="size" :total="total" :disabled="loading" label="条记录" @change="changePage" />
  </div>
</template>

<style scoped>
.cloud-scope-note{font-size:11px;color:var(--muted);line-height:1.8;font-variant-numeric:tabular-nums;margin:0}
.cloud-resume-tools,.cloud-row-actions{display:flex;align-items:center;gap:8px;flex-wrap:wrap}.cloud-resume-tools p{font-size:12px;color:var(--muted);line-height:1.7}.cloud-resume-tools button:disabled,.cloud-row-actions button:disabled{opacity:.45;cursor:not-allowed}.cloud-row-actions{justify-content:flex-end}
.cloud-page{display:flex;flex-direction:column;gap:26px;min-width:0}.cloud-heading{display:flex;align-items:flex-start;justify-content:space-between;gap:22px}.cloud-heading>div{min-width:0}.cloud-heading h1{font-size:clamp(28px,3.4vw,42px);font-weight:800;letter-spacing:-.04em;margin:12px 0}.cloud-heading p{font-size:13px;color:var(--muted);line-height:1.8}.cloud-profile-link{display:inline-flex;align-items:center;gap:6px;flex-shrink:0;padding:9px 14px;border:1px solid var(--border-default);border-radius:var(--radius-pill);font-size:12px;margin-top:6px}.cloud-profile-link:hover{color:var(--primary)}
.cloud-tabs{display:flex;flex-wrap:wrap;gap:8px}.cloud-tabs a{padding:10px 18px;border-radius:var(--radius-pill);background:var(--surface-elevated);color:var(--muted);font-size:12px;transition:background-color var(--motion-hover),color var(--motion-hover)}.cloud-tabs a:hover{background:var(--surface-hover);color:var(--text)}.cloud-tabs a[aria-current=page]{background:var(--selected-bg);color:var(--selected-text)}
.cloud-records{display:grid;gap:10px;min-width:0}.cloud-row{display:flex;align-items:center;gap:18px;padding:18px 20px;border-radius:var(--radius-panel);background:var(--surface-elevated);min-width:0;transition:background-color var(--motion-hover)}.cloud-row:hover{background:var(--surface-hover)}.cloud-cover{width:58px;aspect-ratio:1;display:grid;place-items:center;background:var(--surface-hover);flex-shrink:0;overflow:hidden;border-radius:var(--radius-md);color:var(--muted)}.cloud-cover img{width:100%;height:100%;object-fit:cover}.cloud-copy{flex:1;min-width:0}.cloud-copy h2{font-size:15px;font-weight:650;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.cloud-copy>a:hover{text-decoration:underline}.cloud-copy p{font-size:11px;color:var(--muted);margin-top:8px;line-height:1.7;overflow-wrap:anywhere;font-variant-numeric:tabular-nums}.cloud-progress{display:block;max-width:420px;height:3px;margin-top:12px;border-radius:var(--radius-pill);overflow:hidden;background:var(--border-default)}.cloud-progress>i{display:block;width:100%;height:100%;transform-origin:left center;background:var(--primary)}.cloud-open{display:inline-flex;align-items:center;gap:5px;flex-shrink:0;padding:8px 12px;border:1px solid var(--border-default);border-radius:var(--radius-pill);font-size:12px;white-space:nowrap}.cloud-open:hover{color:var(--primary)}.cloud-open-short{display:none}.cloud-page :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:720px){.cloud-page{gap:22px}.cloud-heading{flex-direction:column;gap:4px}.cloud-row{gap:10px;padding:14px 12px}.cloud-cover{width:46px}.cloud-copy h2{font-size:13px}.cloud-copy p{font-size:10px}.cloud-open{padding:7px 9px;font-size:11px}.cloud-open-full{display:none}.cloud-open-short{display:inline}.cloud-row>.quiet-tag{font-size:10px}}
@media(prefers-reduced-motion:reduce){.cloud-tabs a,.cloud-row{transition:none}}
@media(max-width:720px){.cloud-row{flex-wrap:wrap}.cloud-row-actions{width:100%}.cloud-copy{flex-basis:calc(100% - 56px)}}
.collection-view-grid .cloud-records{grid-template-columns:repeat(auto-fill,minmax(min(100%,220px),1fr));align-items:stretch}.collection-view-grid .cloud-row{flex-direction:column;align-items:stretch;gap:14px;padding:16px}.collection-view-grid .cloud-cover{width:100%;aspect-ratio:1}.collection-view-grid .cloud-copy{flex:1;flex-basis:auto}.collection-view-grid .cloud-row-actions{justify-content:flex-start;width:auto}.collection-view-grid .cloud-row>.quiet-tag{align-self:flex-start}
.collection-view-compact .cloud-records{gap:6px}.collection-view-compact .cloud-row{padding:10px 12px;gap:10px;border-radius:8px}.collection-view-compact .cloud-cover{width:36px}.collection-view-compact .cloud-copy h2{font-size:12px}.collection-view-compact .cloud-copy p{font-size:10px;margin-top:3px}.collection-view-compact .cloud-progress{margin-top:6px}.collection-view-compact .cloud-open{min-height:32px;padding:6px 8px;font-size:10px}
@media(max-width:720px){.collection-view-compact .cloud-copy{flex-basis:calc(100% - 46px)}}
@media(min-width:721px){.cloud-copy p,.cloud-open,.cloud-row-actions,.cloud-scope-note{font-size:12px;line-height:var(--body-leading,1.65)}}
</style>
