<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { albumsService } from '../api';
import type { ListeningAlbum } from '../data/catalog';
import type { SubscribeAlbumsInterface } from '../api/albums/interfaces';
import { useLibraryStore, type ListeningHistory } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { demoChapters } from '../data/catalog';
import { formatTime } from '../utils/storage';
import { demoAudioUrl, isDemoMode } from '../config';
import AlbumCard from '../components/AlbumCard.vue';
import AppIcon from '../components/AppIcon.vue';
import PaginationControls from '../components/PaginationControls.vue';
import { useAuthStore } from '../stores/auth';
import ContentSkeleton from '../components/ContentSkeleton.vue';

const route = useRoute();
const library = useLibraryStore();
const player = usePlayerStore();
const auth = useAuthStore();
const isHistory = computed(() => route.path === '/history');
const tab = ref<'local' | 'remote' | 'purchases'>('local');
const failedCovers = reactive(new Set<string>());
const remoteAlbums = ref<ListeningAlbum[]>([]);
const purchases = ref<{ itemType: string; albumId: number; itemId: number; orderNo: string; purchasedAt: string; title: string; available: boolean }[]>([]);
const loading = ref(false);
const error = ref('');
const page = ref(1);
const pageSize = 20;
const remoteTotal = ref(0);
let requestVersion = 0;
const total = computed(() => isHistory.value ? library.history.length : tab.value === 'local' ? library.saved.length : remoteTotal.value);
const visibleHistory = computed(() => library.history.slice((page.value - 1) * pageSize, page.value * pageSize));
const visibleAlbums = computed(() => tab.value === 'local' ? library.saved.slice((page.value - 1) * pageSize, page.value * pageSize) : remoteAlbums.value);

function hasValidCover(url?: string) { return Boolean(url && !failedCovers.has(url)); }
function markCoverFailed(url?: string) { if (url) failedCovers.add(url); }
function progressRatio(record: ListeningHistory) { return Number.isFinite(record.position) && Number.isFinite(record.chapter.duration) && record.chapter.duration > 0 ? Math.min(1, Math.max(0, record.position / record.chapter.duration)) : 0; }
function isCurrentRecord(record: ListeningHistory) { return String(player.album?.id) === String(record.album.id) && String(player.chapter?.id) === String(record.chapter.id); }
function resumeRecord(record: ListeningHistory) {
  if (player.loading || record.album.demo && !demoAudioUrl) return;
  if (isCurrentRecord(record)) { void player.toggle(); return; }
  if (record.album.demo) {
    const list = demoChapters(record.album);
    void player.playAlbum(record.album, list, Math.max(0, list.findIndex(chapter => String(chapter.id) === String(record.chapter.id))));
  } else void player.playAlbum(record.album, [{ ...record.chapter, resumePosition: record.position }]);
}

async function chooseTab(value: 'local' | 'remote' | 'purchases') {
  requestVersion++;
  tab.value = value;
  page.value = 1;
  error.value = '';
  loading.value = false;
  if (value === 'purchases') { await loadPurchases(1); return; }
  if (value !== 'remote') return;
  await loadRemote(1);
}

async function loadRemote(requestPage: number) {
  const version = ++requestVersion;
  remoteAlbums.value = [];
  remoteTotal.value = 0;
  if (isDemoMode || !localStorage.getItem('token')) { error.value = '登录与内容服务接通后，这里将显示真实订阅。当前本地收藏不会自动上传。'; return; }
  loading.value = true;
  error.value = '';
  try {
    const response = await albumsService.getSubscribeAlbums({ page: requestPage, limit: pageSize });
    if (version !== requestVersion) return;
    const records: unknown = response.data.records;
    if (!Array.isArray(records)) throw new Error('订阅服务暂未返回专辑列表。');
    remoteTotal.value = Number(response.data.total);
    page.value = requestPage;
    const lastPage = Math.max(1, Number(response.data.pages));
    if (requestPage > lastPage) { await loadRemote(lastPage); return; }
    remoteAlbums.value = records.map((item: SubscribeAlbumsInterface) => ({ id: item.albumId, title: item.albumTitle, cover: item.coverUrl, count: item.includeTrackCount, category: '', creator: '', description: '', demo: false }));
  } catch (failure) { if (version === requestVersion) error.value = failure instanceof Error ? failure.message : '云端书架暂时无法加载'; }
  finally { if (version === requestVersion) loading.value = false; }
}
async function loadPurchases(requestPage: number) {
  const version = ++requestVersion;
  purchases.value = []; remoteTotal.value = 0; error.value = '';
  if (isDemoMode || !auth.isAuthenticated) { error.value = '登录后可查看本人真实购买记录。'; return; }
  loading.value = true;
  try {
    const response = await albumsService.getPurchases(requestPage, pageSize);
    if (version !== requestVersion) return;
    purchases.value = response.data.records; remoteTotal.value = response.data.total; page.value = requestPage;
  } catch (failure) { if (version === requestVersion) error.value = failure instanceof Error ? failure.message : '已购内容读取失败'; }
  finally { if (version === requestVersion) loading.value = false; }
}
function changePage(value: number) { if (!isHistory.value && tab.value === 'remote') void loadRemote(value); else if (!isHistory.value && tab.value === 'purchases') void loadPurchases(value); else page.value = value; }
watch([() => route.path, () => route.query.tab], () => {
  requestVersion++; page.value = 1; tab.value = 'local'; loading.value = false; error.value = '';
  if (!isHistory.value && (route.query.tab === 'remote' || route.query.tab === 'purchases')) void chooseTab(route.query.tab);
}, { immediate: true });
watch(total, value => { const lastPage = Math.max(1, Math.ceil(value / pageSize)); if (page.value > lastPage && (isHistory.value || tab.value === 'local')) page.value = lastPage; });
watch([() => auth.token, () => auth.isAuthenticated], () => {
  requestVersion++;
  remoteAlbums.value = [];
  purchases.value = [];
  remoteTotal.value = 0;
  loading.value = false;
  if (tab.value === 'remote') { page.value = 1; void loadRemote(1); }
  if (tab.value === 'purchases') { page.value = 1; void loadPurchases(1); }
});
onBeforeUnmount(() => { requestVersion++; });
</script>

<template>
  <div class="library-page">
  <section class="lib-heading"><div><span class="eyebrow">{{ isHistory ? 'PICK UP WHERE YOU LEFT OFF' : 'YOUR OWN LISTENING ROOM' }}</span><h1>{{ isHistory ? '最近收听' : '我的书架' }}</h1><p>{{ isHistory ? '每一段听过的声音，都有迹可循。' : '把喜欢的声音留下来，随时接着听。' }}</p></div><span class="quiet-tag">{{ isHistory || tab === 'local' ? '当前浏览器 · 本地记录' : tab === 'purchases' ? '当前账号 · 已购权益' : '当前账号 · 云端订阅' }}</span></section>
  <template v-if="isHistory">
    <div v-if="library.history.length" class="lib-history-list">
      <article v-for="record in visibleHistory" :key="record.album.id" class="lib-history-card" :class="{ 'is-current': isCurrentRecord(record) }"><RouterLink class="lib-history-cover" :to="`/album/${record.album.id}`" :aria-label="`查看专辑：${record.album.title}`"><img v-if="hasValidCover(record.album.cover)" :key="record.album.cover" :src="record.album.cover" :alt="record.album.title" width="72" height="72" loading="lazy" decoding="async" @error="markCoverFailed(record.album.cover)" /><AppIcon v-else name="BookOpen" :size="27" /></RouterLink><div class="lib-history-copy"><RouterLink :to="`/album/${record.album.id}`"><h2>{{ record.album.title }}</h2></RouterLink><p>{{ record.chapter.title }}</p><small>上次听到 {{ formatTime(record.position) }} · {{ new Date(record.updatedAt).toLocaleDateString('zh-CN') }}</small><span class="lib-progress" aria-hidden="true"><i :style="{ transform: `scaleX(${progressRatio(record)})` }" /></span></div><button class="lib-resume" :disabled="player.loading || Boolean(record.album.demo && !demoAudioUrl)" :aria-label="`${isCurrentRecord(record) && player.playing ? '暂停' : '继续收听'}：${record.chapter.title}`" @click="resumeRecord(record)"><AppIcon :name="isCurrentRecord(record) && player.playing ? 'Pause' : 'Play'" :size="17" /><span>{{ record.album.demo && !demoAudioUrl ? '无演示音源' : isCurrentRecord(record) && player.playing ? '暂停' : '继续收听' }}</span></button></article>
    </div>
    <section v-else class="empty-state"><AppIcon name="History" :size="42" /><h2>你的声音旅程，还没开始</h2><p>播放一个章节后，收听进度会自动保存在此浏览器。</p><RouterLink class="primary-button" to="/">去发现好声音<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  </template>
  <template v-else>
    <nav class="lib-tabs" aria-label="书架来源"><button :aria-pressed="tab === 'local'" @click="chooseTab('local')">本地收藏<span>{{ library.saved.length }}</span></button><button :aria-pressed="tab === 'remote'" @click="chooseTab('remote')">云端订阅</button><button :aria-pressed="tab === 'purchases'" @click="chooseTab('purchases')">我的已购</button></nav>
    <p v-if="error" class="soft-note lib-note" role="status">{{ error }}</p>
    <ContentSkeleton v-if="loading" :variant="tab === 'purchases' ? 'rows' : 'cards'" label="正在读取云端书架" />
    <section v-else-if="tab === 'purchases'" class="lib-purchases" aria-label="内容购买记录">
      <article v-for="item in purchases" :key="`${item.itemType}-${item.itemId}-${item.orderNo}`" class="lib-purchase"><span class="lib-purchase-icon"><AppIcon :name="item.itemType === '1001' ? 'Library' : 'AudioLines'" :size="23" /></span><div class="lib-purchase-copy"><strong>{{ item.title }}</strong><p>{{ item.itemType === '1001' ? '整专辑' : '单曲' }} · 已购买 · {{ item.purchasedAt }}</p><small>订单号：{{ item.orderNo }}</small></div><RouterLink v-if="item.available" class="lib-purchase-action" :to="`/album/${item.albumId}`">查看目录<AppIcon name="ArrowUpRight" :size="15" /></RouterLink><span v-else class="quiet-tag">暂不可用</span></article>
      <p v-if="!purchases.length && !error">暂无已到账的内容购买。VIP 套餐请到会员中心查看。</p>
    </section>
    <div v-else-if="visibleAlbums.length" class="browse-grid"><AlbumCard v-for="album in visibleAlbums" :key="album.id" :album="album" /></div>
    <section v-else-if="!error" class="empty-state"><AppIcon name="Library" :size="42" /><h2>给喜欢的声音，留一个位置</h2><p>{{ tab === 'local' ? '点击专辑卡片的爱心，就能加入本地书架。' : '这里暂时没有订阅专辑。' }}</p><RouterLink class="primary-button" to="/categories">发现下一本好书<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  </template>
  <PaginationControls :page="page" :page-size="pageSize" :total="total" :disabled="loading" :label="isHistory ? '条记录' : tab === 'purchases' ? '项内容' : '张专辑'" @change="changePage" />
  <p class="content-footnote">本地记录仅保存在当前浏览器。清理浏览器数据后不会保留，也不会被当作真实服务端订阅。</p>
  </div>
</template>

<style scoped>
.library-page{display:flex;flex-direction:column;gap:26px;min-width:0}.lib-heading{display:flex;align-items:flex-start;justify-content:space-between;gap:22px}.lib-heading>div{min-width:0}.lib-heading h1{font-size:clamp(28px,3.4vw,42px);font-weight:800;letter-spacing:-.04em;margin:12px 0}.lib-heading p{color:var(--muted);font-size:13px;line-height:1.8}.lib-heading>.quiet-tag{flex-shrink:0;margin-top:6px}
.lib-tabs{display:flex;flex-wrap:wrap;gap:8px;padding-bottom:18px;border-bottom:1px solid var(--border-subtle)}.lib-tabs button{display:flex;align-items:center;gap:8px;min-height:38px;padding:9px 16px;border-radius:var(--radius-pill);color:var(--muted);background:var(--surface-elevated);font-size:12px;transition:background-color var(--motion-hover),color var(--motion-hover)}.lib-tabs button:hover{background:var(--surface-hover);color:var(--text)}.lib-tabs button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}.lib-tabs button span{font-size:10px;font-variant-numeric:tabular-nums}.lib-note{margin:0}
.lib-history-list,.lib-purchases{display:grid;gap:12px;min-width:0}.lib-history-card{display:flex;align-items:center;gap:18px;min-width:0;padding:18px;border-radius:var(--radius-panel);background:var(--surface-elevated);transition:background-color var(--motion-hover)}.lib-history-card:hover{background:var(--surface-hover)}.lib-history-card.is-current .lib-history-copy h2{color:var(--primary)}.lib-history-cover{display:grid;place-items:center;width:72px;aspect-ratio:1;flex-shrink:0;background:var(--surface-hover);color:var(--muted);border-radius:var(--radius-md);overflow:hidden}.lib-history-cover img{width:100%;height:100%;object-fit:cover}.lib-history-copy{flex:1;min-width:0}.lib-history-copy h2{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:15px;font-weight:700}.lib-history-copy>a:hover{text-decoration:underline}.lib-history-copy p{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:12px;color:var(--muted);margin-top:7px}.lib-history-copy small{display:block;font-size:10px;color:var(--subdued);margin-top:8px;font-variant-numeric:tabular-nums;line-height:1.6}.lib-progress{display:block;max-width:420px;height:3px;background:var(--border-default);overflow:hidden;border-radius:var(--radius-pill);margin-top:12px}.lib-progress>i{display:block;width:100%;height:100%;background:var(--primary);transform-origin:left center}.lib-resume{display:inline-flex;justify-content:center;align-items:center;flex-shrink:0;gap:7px;padding:10px 15px;min-height:38px;border:1px solid var(--border-default);border-radius:var(--radius-pill);font-size:12px}.lib-resume:hover:not(:disabled){background:var(--surface-base)}.lib-resume:disabled{opacity:.45;cursor:not-allowed}
.lib-purchase{display:flex;align-items:center;gap:16px;min-width:0;padding:20px;border-radius:var(--radius-panel);background:var(--surface-elevated)}.lib-purchase-icon{width:42px;aspect-ratio:1;display:grid;place-items:center;flex-shrink:0;border-radius:var(--radius-md);background:var(--input-bg);color:var(--primary)}.lib-purchase-copy{min-width:0;flex:1}.lib-purchase-copy strong{display:block;font-size:14px;line-height:1.6;overflow-wrap:anywhere}.lib-purchase-copy p{margin-top:6px;font-size:11px;line-height:1.7;color:var(--muted);overflow-wrap:anywhere}.lib-purchase-copy small{display:block;margin-top:8px;font-size:10px;line-height:1.8;color:var(--subdued);overflow-wrap:anywhere;font-variant-numeric:tabular-nums}.lib-purchase-action{display:inline-flex;align-items:center;gap:6px;flex-shrink:0;color:var(--text);font-size:12px;white-space:nowrap}.lib-purchase-action:hover{color:var(--primary)}.lib-purchases>p{padding:24px;border-radius:var(--radius-panel);background:var(--surface-elevated);font-size:13px;line-height:1.8;color:var(--muted)}.library-page :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:720px){.library-page{gap:22px}.lib-heading{flex-direction:column;gap:4px}.lib-history-card{display:grid;grid-template-columns:54px minmax(0,1fr);gap:12px;padding:16px}.lib-history-cover{width:54px}.lib-history-copy h2{font-size:14px}.lib-resume{grid-column:2;justify-self:start;padding:7px 13px;font-size:11px}.lib-purchase{display:grid;grid-template-columns:36px minmax(0,1fr);gap:12px;padding:16px}.lib-purchase-icon{width:36px}.lib-purchase-action,.lib-purchase>.quiet-tag{grid-column:2;justify-self:start}.lib-tabs{gap:6px}.lib-tabs button{padding:8px 12px;font-size:11px}}
@media(prefers-reduced-motion:reduce){.lib-tabs button,.lib-history-card{transition:none}}
</style>
