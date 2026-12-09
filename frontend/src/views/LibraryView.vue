<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { albumsService } from '../api';
import type { ListeningAlbum } from '../data/catalog';
import type { SubscribeAlbumsInterface } from '../api/albums/interfaces';
import { useLibraryStore, type ListeningHistory } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { demoChapters } from '../data/catalog';
import { formatTime } from '../utils/storage';
import { demoAudioUrl, isDemoMode } from '../config';
import AlbumCard from '../components/AlbumCard.vue';
import AtmosphereImage from '../components/AtmosphereImage.vue';
import { photoSoundscapes } from '../data/soundscapes';
import AppIcon from '../components/AppIcon.vue';
import PaginationControls from '../components/PaginationControls.vue';
import { useAuthStore } from '../stores/auth';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import { useSubscriptionsStore } from '../stores/subscriptions';
import CollectionToolbar from '../components/CollectionToolbar.vue';
import CollectionAlbumRow from '../components/CollectionAlbumRow.vue';
import { useCollectionView, type CollectionScope } from '../composables/useCollectionView';
import { orderCollection } from '../utils/collection';
import PlaylistLibrary from '../components/PlaylistLibrary.vue';
import LocalLibraryToolbar from '../components/LocalLibraryToolbar.vue';
import LocalSelectionItem from '../components/LocalSelectionItem.vue';
import { downloadLocalLibrary, localLibraryChoice, localLibraryKey, type LocalLibrarySelection } from '../utils/localLibrary';

const route = useRoute();
const router = useRouter();
const library = useLibraryStore();
const player = usePlayerStore();
const auth = useAuthStore();
const subscriptions = useSubscriptionsStore();
const filter = ref('');
const sort = ref('source');
const keyword = computed(() => filter.value.trim().toLocaleLowerCase());
const collection = ref('all');
const collectionSaved = computed(() => collection.value === 'linked' ? library.savedWithHistory : collection.value === 'unlinked' ? library.savedWithoutHistory : library.saved);
const collectionHistory = computed(() => collection.value === 'linked' ? library.historyInSaved : collection.value === 'unlinked' ? library.historyOutsideSaved : library.history);
const filteredSaved = computed(() => orderCollection(collectionSaved.value.filter(item => `${item.title} ${item.creator}`.toLocaleLowerCase().includes(keyword.value)), sort.value, item => item.title, { creator: item => item.creator }));
const filteredHistory = computed(() => orderCollection(collectionHistory.value.filter(item => `${item.album.title} ${item.album.creator} ${item.chapter.title}`.toLocaleLowerCase().includes(keyword.value)), sort.value, item => item.album.title, { time: item => item.updatedAt }));
const isHistory = computed(() => route.path === '/history');
const tab = ref<'local' | 'remote' | 'purchases'>('local');
const scope = computed<CollectionScope>(() => isHistory.value ? 'history' : tab.value === 'local' ? 'saved' : tab.value === 'remote' ? 'subscriptions' : 'purchases');
const presentation = useCollectionView(() => scope.value);
const localSource = computed(() => isHistory.value || tab.value === 'local');
const localKind = computed(() => isHistory.value ? 'history' as const : 'saved' as const);
const localRelationError = computed(() => library.savedStorageError || library.historyStorageError);
const localStorageError = computed(() => (isHistory.value ? library.historyStorageError : library.savedStorageError) || (collection.value !== 'all' ? localRelationError.value : ''));
const fixedCollections = computed(() => isHistory.value
  ? [{ id: 'all', label: '全部本机历史', count: library.historyStorageError ? null : library.history.length }, { id: 'linked', label: '所属专辑在收藏中', count: localRelationError.value ? null : library.historyInSaved.length }, { id: 'unlinked', label: '所属专辑不在收藏中', count: localRelationError.value ? null : library.historyOutsideSaved.length }]
  : [{ id: 'all', label: '全部本地收藏', count: library.savedStorageError ? null : library.saved.length }, { id: 'linked', label: '有本机历史', count: localRelationError.value ? null : library.savedWithHistory.length }, { id: 'unlinked', label: '无本机历史', count: localRelationError.value ? null : library.savedWithoutHistory.length }]);
const selecting = ref(false);
const selection = ref<LocalLibrarySelection[]>([]);
const confirmingRemove = ref(false);
const localTools = ref<HTMLElement>();
const sourceLabel = computed(() => isHistory.value ? '本机历史 · 共享旧记录' : tab.value === 'local' ? '本地收藏' : tab.value === 'purchases' ? '当前账号 · 已购权益' : '当前账号 · 云端订阅');
const sortOptions = computed(() => [
  ...(isHistory.value ? [{ value: 'recent', label: '最近收听时间' }, { value: 'oldest', label: '较早收听时间' }]
    : tab.value === 'local' ? [{ value: 'source', label: '保存顺序（原序）' }, { value: 'reverse', label: '保存顺序（倒序）' }]
      : [{ value: 'source', label: '服务端原序（当前页）' }]),
  { value: 'title-asc', label: isHistory.value ? '专辑标题升序' : localSource.value ? '标题升序' : '标题升序（当前页）' },
  { value: 'title-desc', label: isHistory.value ? '专辑标题降序' : localSource.value ? '标题降序' : '标题降序（当前页）' },
  ...(tab.value === 'local' && !isHistory.value ? [{ value: 'creator-asc', label: '创作者名称' }] : []),
]);
const failedCovers = reactive(new Set<string>());
const remoteAlbums = ref<ListeningAlbum[]>([]);
const purchases = ref<{ itemType: string; albumId: number; itemId: number; orderNo: string; purchasedAt: string; title: string; available: boolean }[]>([]);
const loading = ref(false);
const error = ref('');
const page = ref(1);
const pageSize = 20;
const remoteTotal = ref(0);
const filteredRemoteAlbums = computed(() => orderCollection(remoteAlbums.value.filter(item => `${item.title} ${item.creator}`.toLocaleLowerCase().includes(keyword.value)), sort.value, item => item.title));
const visiblePurchases = computed(() => orderCollection(purchases.value.filter(item => item.title.toLocaleLowerCase().includes(keyword.value)), sort.value, item => item.title));
const currentPageMatches = computed(() => tab.value === 'purchases' ? visiblePurchases.value.length : filteredRemoteAlbums.value.length);
const currentPageLoaded = computed(() => tab.value === 'purchases' ? purchases.value.length : remoteAlbums.value.length);
let requestVersion = 0;
const total = computed(() => isHistory.value ? filteredHistory.value.length : tab.value === 'local' ? filteredSaved.value.length : remoteTotal.value);
const visibleHistory = computed(() => filteredHistory.value.slice((page.value - 1) * pageSize, page.value * pageSize));
const visibleAlbums = computed(() => tab.value === 'local' ? filteredSaved.value.slice((page.value - 1) * pageSize, page.value * pageSize) : filteredRemoteAlbums.value);
const localResults = computed(() => isHistory.value ? filteredHistory.value : filteredSaved.value);
const localChoices = computed(() => selecting.value && localSource.value ? localResults.value.map(item => localLibraryChoice(localKind.value, item)) : []);
const visibleChoices = computed(() => selecting.value && localSource.value ? (isHistory.value ? visibleHistory.value : visibleAlbums.value).map(item => localLibraryChoice(localKind.value, item)) : []);
const selectedKeys = computed(() => new Set(selection.value.map(item => item.key)));
const selectedTitles = computed(() => localChoices.value.filter(item => selectedKeys.value.has(item.key)).map(item => item.title));
const pageSelected = computed(() => visibleChoices.value.length > 0 && visibleChoices.value.every(item => selectedKeys.value.has(item.key)));
function selectLocal(key: string, checked: boolean) {
  if (!selecting.value || !localSource.value) return;
  const item = localChoices.value.find(choice => choice.key === key);
  if (!item) return;
  selection.value = [...selection.value.filter(choice => choice.key !== key), ...(checked ? [{ key: item.key, fingerprint: item.fingerprint }] : [])];
}
function selectPage() {
  const keys = new Set(visibleChoices.value.map(item => item.key));
  selection.value = pageSelected.value ? selection.value.filter(item => !keys.has(item.key))
    : [...selection.value.filter(item => !keys.has(item.key)), ...visibleChoices.value.map(item => ({ key: item.key, fingerprint: item.fingerprint }))];
}
function resetSelection() { selecting.value = false; selection.value = []; confirmingRemove.value = false; }
function chooseCollection(value: string) { if ((value === 'all' || !localRelationError.value) && fixedCollections.value.some(item => item.id === value)) collection.value = value; }
function reloadLocalData() { library.reloadLocal('saved'); library.reloadLocal('history'); }
function exportLocal(selected: boolean) {
  if (!localSource.value || localStorageError.value) return;
  const keys = new Set(selection.value.map(item => item.key));
  const records = localResults.value.filter(item => !selected || keys.has(localLibraryKey(localKind.value, item)));
  if (!records.length) { library.notify('没有可导出的本地记录。'); return; }
  const requested = downloadLocalLibrary(localKind.value, `${collection.value}:${selected ? 'selection' : 'filtered-results'}`, records);
  library.notify(requested ? '已请求浏览器下载本地记录 JSON；是否保存由浏览器决定。' : '导出未完成，请检查浏览器下载权限。');
}
async function removeSelected() {
  if (!localSource.value || !confirmingRemove.value || !selection.value.length || localStorageError.value) return;
  const targets = selection.value.map(item => ({ ...item }));
  if (library.removeLocalSelection(localKind.value, targets)) selection.value = [];
  confirmingRemove.value = false;
  await nextTick();
  localTools.value?.querySelector<HTMLButtonElement>('button[aria-pressed="true"]')?.focus({ preventScroll: true });
}
watch(selection, () => { confirmingRemove.value = false; }, { flush: 'sync' });
watch(localChoices, choices => {
  const valid = new Map(choices.map(item => [item.key, item.fingerprint]));
  const next = selection.value.filter(item => valid.get(item.key) === item.fingerprint);
  if (next.length !== selection.value.length) selection.value = next;
}, { flush: 'sync' });
watch([filter, collection], () => { selection.value = []; confirmingRemove.value = false; if (localSource.value) page.value = 1; }, { flush: 'sync' });
watch([scope, () => auth.sessionRevision, () => auth.profile?.id], () => { collection.value = 'all'; resetSelection(); }, { flush: 'sync' });
watch([filter, sort], () => { if (localSource.value) page.value = 1; });
watch(scope, () => { filter.value = ''; sort.value = isHistory.value ? 'recent' : 'source'; }, { immediate: true, flush: 'sync' });
watch(() => subscriptions.revision, () => { if (!isHistory.value && tab.value === 'remote') void loadRemote(1); });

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

function chooseTab(value: 'local' | 'remote' | 'purchases') {
  void router.push({ path: '/library', query: { ...route.query, tab: value } });
}

async function loadRemote(requestPage: number) {
  const version = ++requestVersion;
  const sessionRevision = auth.sessionRevision;
  const userId = auth.profile?.id;
  const valid = () => version === requestVersion && sessionRevision === auth.sessionRevision && userId === auth.profile?.id;
  remoteAlbums.value = [];
  remoteTotal.value = 0;
  if (isDemoMode || !auth.isAuthenticated) { error.value = '登录与内容服务接通后，这里将显示真实订阅。当前本地收藏不会自动上传。'; return; }
  loading.value = true;
  error.value = '';
  try {
    const response = await albumsService.getSubscribeAlbums({ page: requestPage, limit: pageSize });
    if (!valid()) return;
    const records: unknown = response.data.records;
    if (!Array.isArray(records)) throw new Error('订阅服务暂未返回专辑列表。');
    remoteTotal.value = Number(response.data.total);
    page.value = requestPage;
    const lastPage = Math.max(1, Number(response.data.pages));
    if (requestPage > lastPage) { await loadRemote(lastPage); return; }
    remoteAlbums.value = records.map((item: SubscribeAlbumsInterface) => ({ id: item.albumId, title: item.albumTitle, cover: item.coverUrl, count: item.includeTrackCount, category: '', creator: '', description: '', demo: false }));
  } catch (failure) { if (valid()) error.value = failure instanceof Error ? failure.message : '云端书架暂时无法加载'; }
  finally { if (valid()) loading.value = false; }
}
async function loadPurchases(requestPage: number) {
  const version = ++requestVersion;
  const sessionRevision = auth.sessionRevision;
  const userId = auth.profile?.id;
  const valid = () => version === requestVersion && sessionRevision === auth.sessionRevision && userId === auth.profile?.id;
  purchases.value = []; remoteTotal.value = 0; error.value = '';
  if (isDemoMode || !auth.isAuthenticated) { error.value = '登录后可查看本人真实购买记录。'; return; }
  loading.value = true;
  try {
    const response = await albumsService.getPurchases(requestPage, pageSize);
    if (!valid()) return;
    purchases.value = response.data.records; remoteTotal.value = response.data.total; page.value = requestPage;
  } catch (failure) { if (valid()) error.value = failure instanceof Error ? failure.message : '已购内容读取失败'; }
  finally { if (valid()) loading.value = false; }
}
function changePage(value: number) { if (!isHistory.value && tab.value === 'remote') void loadRemote(value); else if (!isHistory.value && tab.value === 'purchases') void loadPurchases(value); else page.value = value; }
watch([() => route.path, () => route.query.tab], () => {
  requestVersion++; page.value = 1; tab.value = 'local'; loading.value = false; error.value = '';
  if (!isHistory.value && (route.query.tab === 'remote' || route.query.tab === 'purchases')) {
    tab.value = route.query.tab;
    if (tab.value === 'remote') void loadRemote(1);
    else void loadPurchases(1);
  }
}, { immediate: true });
watch(total, value => { const lastPage = Math.max(1, Math.ceil(value / pageSize)); if (page.value > lastPage && (isHistory.value || tab.value === 'local')) page.value = lastPage; });
watch([() => auth.token, () => auth.isAuthenticated, () => auth.sessionRevision, () => auth.profile?.id], () => {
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
  <div class="library-page" :class="`collection-view-${presentation.view.value}`">
  <section class="lib-heading lib-soundscape"><AtmosphereImage :scene="photoSoundscapes[2]" /><div><span class="eyebrow">{{ isHistory ? 'PICK UP WHERE YOU LEFT OFF' : 'YOUR OWN LISTENING ROOM' }}</span><h1>{{ isHistory ? '最近收听' : '我的书架' }}</h1><p>{{ isHistory ? '每一段听过的声音，都有迹可循。' : '把喜欢的声音留下来，随时接着听。' }}</p></div><span class="quiet-tag">{{ isHistory || tab === 'local' ? '当前浏览器 · 本地记录' : tab === 'purchases' ? '当前账号 · 已购权益' : '当前账号 · 云端订阅' }}</span></section>
  <PlaylistLibrary v-if="!isHistory && route.query.tab !== 'purchases'" />
  <RouterLink v-if="!isHistory && route.query.tab === 'purchases'" to="/library" class="text-link">返回我的书架</RouterLink>
  <details class="legacy-library-details" :open="isHistory || ['purchases','remote','local'].includes(String(route.query.tab))"><summary v-if="!isHistory">云端订阅、已购内容与旧浏览器记录管理</summary>
  <CollectionToolbar :view="presentation.view.value" :filter="filter" :sort="sort" :sort-options="sortOptions" :filter-label="localSource ? '筛选本地标题或创作者' : tab === 'purchases' ? '仅筛选当前页已购标题' : '仅筛选当前页订阅标题'" :disabled="loading" :storage-error="presentation.storageError.value" @update:view="presentation.select" @update:filter="filter = $event" @update:sort="sort = $event" />
  <div v-if="localSource" ref="localTools"><LocalLibraryToolbar :history="isHistory" :collection="collection" :collections="fixedCollections" :selecting="selecting" :selected-count="selection.length" :visible-count="visibleChoices.length" :result-count="localResults.length" :page-selected="pageSelected" :confirming="confirmingRemove" :selected-titles="selectedTitles" :storage-error="localStorageError" :relation-error="localRelationError" @collection="chooseCollection" @toggle="selecting ? resetSelection() : selecting = true" @page="selectPage" @clear="selection = []" @confirm="confirmingRemove = true" @cancel="confirmingRemove = false" @remove="removeSelected" @export="exportLocal" @reload="reloadLocalData" /></div>
  <p class="lib-scope-note" role="status">来源：{{ sourceLabel }}。<template v-if="localSource">筛选和排序覆盖当前浏览器的这份本地记录<template v-if="keyword"> · {{ total }} 项匹配</template>。</template><template v-else>仅处理第 {{ page }} 页已载入的 {{ currentPageLoaded }} 项，当前页匹配 {{ currentPageMatches }} 项；不代表全库搜索，分页总数仍为服务端 {{ remoteTotal }} 项。</template></p>
  <p v-if="isHistory" class="lib-scope-note">旧本机历史未按账号归属，不作为当前账号的云端记录；每张专辑仅保留最近一段声音。</p>
  <p v-if="keyword && !total && isHistory" class="soft-note">没有匹配的本地记录，试试其他关键词。</p>
  <template v-if="isHistory">
    <div v-if="visibleHistory.length" class="lib-history-list">
      <LocalSelectionItem v-for="record in visibleHistory" :key="localLibraryKey('history', record)" :selecting="selecting" :selected="selectedKeys.has(localLibraryKey('history', record))" :title="record.chapter.title" @select="selectLocal(localLibraryKey('history', record), $event)"><article class="lib-history-card" :class="{ 'is-current': isCurrentRecord(record) }"><RouterLink class="lib-history-cover" :to="`/album/${record.album.id}`" :aria-label="`查看专辑：${record.album.title}`"><img v-if="hasValidCover(record.album.cover)" :key="record.album.cover" :src="record.album.cover" :alt="record.album.title" width="72" height="72" loading="lazy" decoding="async" @error="markCoverFailed(record.album.cover)" /><AppIcon v-else name="BookOpen" :size="27" /></RouterLink><div class="lib-history-copy"><RouterLink :to="`/album/${record.album.id}`"><h2>{{ record.album.title }}</h2></RouterLink><p>{{ record.chapter.title }}</p><small>上次听到 {{ formatTime(record.position) }} · {{ new Date(record.updatedAt).toLocaleDateString('zh-CN') }}</small><span class="lib-progress" aria-hidden="true"><i :style="{ transform: `scaleX(${progressRatio(record)})` }" /></span></div><button class="lib-resume" :disabled="player.loading || Boolean(record.album.demo && !demoAudioUrl)" :aria-label="`${isCurrentRecord(record) && player.playing ? '暂停' : '继续收听'}：${record.chapter.title}`" @click="resumeRecord(record)"><AppIcon :name="isCurrentRecord(record) && player.playing ? 'Pause' : 'Play'" :size="17" /><span>{{ record.album.demo && !demoAudioUrl ? '无演示音源' : isCurrentRecord(record) && player.playing ? '暂停' : '继续收听' }}</span></button></article></LocalSelectionItem>
    </div>
    <section v-else-if="!keyword && !localStorageError" class="empty-state"><AppIcon name="History" :size="42" /><h2>{{ collection === 'all' ? '你的声音旅程，还没开始' : '此本地集合暂无记录' }}</h2><p>{{ collection === 'all' ? '播放一个章节后，收听进度会自动保存在此浏览器。' : '可切回全部本机历史查看其他记录。' }}</p><RouterLink class="primary-button" to="/">去发现好声音<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  </template>
  <template v-else>
    <nav class="lib-tabs" aria-label="书架来源"><button :aria-pressed="tab === 'local'" @click="chooseTab('local')">本地收藏<span>{{ library.saved.length }}</span></button><button :aria-pressed="tab === 'remote'" @click="chooseTab('remote')">云端订阅</button><button :aria-pressed="tab === 'purchases'" @click="chooseTab('purchases')">我的已购</button></nav>
    <p v-if="error" class="soft-note lib-note" role="status">{{ error }}</p>
    <ContentSkeleton v-if="loading" :variant="presentation.view.value === 'grid' ? 'cards' : 'rows'" label="正在读取云端书架" />
    <section v-else-if="tab === 'purchases'" class="lib-purchases" aria-label="内容购买记录">
      <article v-for="item in visiblePurchases" :key="`${item.itemType}-${item.itemId}-${item.orderNo}`" class="lib-purchase"><span class="lib-purchase-icon"><AppIcon :name="item.itemType === '1001' ? 'Library' : 'AudioLines'" :size="23" /></span><div class="lib-purchase-copy"><strong>{{ item.title }}</strong><p>{{ item.itemType === '1001' ? '整专辑' : '单曲' }} · 已购买 · {{ item.purchasedAt }}</p><small>订单号：{{ item.orderNo }}</small></div><RouterLink v-if="item.available" class="lib-purchase-action" :to="`/album/${item.albumId}`">查看目录<AppIcon name="ArrowUpRight" :size="15" /></RouterLink><span v-else class="quiet-tag">暂不可用</span></article>
      <p v-if="!visiblePurchases.length && !error">{{ keyword ? '当前页无匹配已购内容，可清空筛选或翻页；不代表全部购买记录为空。' : '暂无已到账的内容购买。VIP 套餐请到会员中心查看。' }}</p>
    </section>
    <div v-else-if="visibleAlbums.length" :class="presentation.view.value === 'grid' ? 'browse-grid' : 'lib-album-rows'"><LocalSelectionItem v-for="album in visibleAlbums" :key="localLibraryKey('saved', album)" :selecting="localSource && selecting" :selected="localSource && selectedKeys.has(localLibraryKey('saved', album))" :title="album.title" @select="selectLocal(localLibraryKey('saved', album), $event)"><AlbumCard v-if="presentation.view.value === 'grid'" :album="album" /><CollectionAlbumRow v-else :album="album" :compact="presentation.view.value === 'compact'" :source-label="sourceLabel" /></LocalSelectionItem></div>
    <p v-else-if="keyword && !error" class="soft-note">{{ localSource ? '没有匹配的本地收藏。' : '当前页无匹配订阅，可清空筛选或翻页；不代表云端全部订阅为空。' }}</p>
    <section v-else-if="!error && !(localSource && localStorageError)" class="empty-state"><AppIcon name="Library" :size="42" /><h2>{{ tab === 'local' && collection !== 'all' ? '此本地集合暂无收藏' : '给喜欢的声音，留一个位置' }}</h2><p>{{ tab === 'local' ? collection === 'all' ? '点击专辑卡片的爱心，就能加入本地书架。' : '可切回全部本地收藏查看其他专辑。' : '这里暂时没有订阅专辑。' }}</p><RouterLink class="primary-button" to="/categories">发现下一本好书<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  </template>
  <PaginationControls :page="page" :page-size="pageSize" :total="total" :disabled="loading" :label="isHistory ? '条记录' : tab === 'purchases' ? '项内容' : '张专辑'" @change="changePage" />
  <p class="content-footnote">本地记录仅保存在当前浏览器。清理浏览器数据后不会保留，也不会被当作真实服务端订阅。</p>
  </details>
  </div>
</template>

<style scoped>
.lib-heading.lib-soundscape{position:relative;isolation:isolate;overflow:hidden;min-height:240px;align-items:flex-end;padding:32px;border-radius:var(--radius-panel)}.lib-heading.lib-soundscape>:not(.atmosphere-image){position:relative;z-index:1}.lib-heading.lib-soundscape p{color:#ffffffc4}.lib-heading.lib-soundscape>.quiet-tag{background:#11181b8c;border-color:#ffffff29;color:#fff}@media(max-width:720px){.lib-heading.lib-soundscape{min-height:230px;padding:24px 18px;align-items:flex-start;justify-content:flex-end}}
.lib-scope-note{font-size:11px;color:var(--muted);line-height:1.8;font-variant-numeric:tabular-nums;margin:0}.lib-album-rows{display:grid;gap:10px;min-width:0}
.library-page{display:flex;flex-direction:column;gap:26px;min-width:0}.lib-heading{display:flex;align-items:flex-start;justify-content:space-between;gap:22px}.lib-heading>div{min-width:0}.lib-heading h1{font-size:clamp(28px,3.4vw,42px);font-weight:800;letter-spacing:-.04em;margin:12px 0}.lib-heading p{color:var(--muted);font-size:13px;line-height:1.8}.lib-heading>.quiet-tag{flex-shrink:0;margin-top:6px}
.lib-tabs{display:flex;flex-wrap:wrap;gap:8px;padding-bottom:18px;border-bottom:1px solid var(--border-subtle)}.lib-tabs button{display:flex;align-items:center;gap:8px;min-height:38px;padding:9px 16px;border-radius:var(--radius-pill);color:var(--muted);background:var(--surface-elevated);font-size:12px;transition:background-color var(--motion-hover),color var(--motion-hover)}.lib-tabs button:hover{background:var(--surface-hover);color:var(--text)}.lib-tabs button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}.lib-tabs button span{font-size:10px;font-variant-numeric:tabular-nums}.lib-note{margin:0}
.lib-history-list,.lib-purchases{display:grid;gap:12px;min-width:0}.lib-history-card{display:flex;align-items:center;gap:18px;min-width:0;padding:18px;border-radius:var(--radius-panel);background:var(--surface-elevated);transition:background-color var(--motion-hover)}.lib-history-card:hover{background:var(--surface-hover)}.lib-history-card.is-current .lib-history-copy h2{color:var(--primary)}.lib-history-cover{display:grid;place-items:center;width:72px;aspect-ratio:1;flex-shrink:0;background:var(--surface-hover);color:var(--muted);border-radius:var(--radius-md);overflow:hidden}.lib-history-cover img{width:100%;height:100%;object-fit:cover}.lib-history-copy{flex:1;min-width:0}.lib-history-copy h2{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:15px;font-weight:700}.lib-history-copy>a:hover{text-decoration:underline}.lib-history-copy p{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:12px;color:var(--muted);margin-top:7px}.lib-history-copy small{display:block;font-size:10px;color:var(--subdued);margin-top:8px;font-variant-numeric:tabular-nums;line-height:1.6}.lib-progress{display:block;max-width:420px;height:3px;background:var(--border-default);overflow:hidden;border-radius:var(--radius-pill);margin-top:12px}.lib-progress>i{display:block;width:100%;height:100%;background:var(--primary);transform-origin:left center}.lib-resume{display:inline-flex;justify-content:center;align-items:center;flex-shrink:0;gap:7px;padding:10px 15px;min-height:38px;border:1px solid var(--border-default);border-radius:var(--radius-pill);font-size:12px}.lib-resume:hover:not(:disabled){background:var(--surface-base)}.lib-resume:disabled{opacity:.45;cursor:not-allowed}
.lib-purchase{display:flex;align-items:center;gap:16px;min-width:0;padding:20px;border-radius:var(--radius-panel);background:var(--surface-elevated)}.lib-purchase-icon{width:42px;aspect-ratio:1;display:grid;place-items:center;flex-shrink:0;border-radius:var(--radius-md);background:var(--input-bg);color:var(--primary)}.lib-purchase-copy{min-width:0;flex:1}.lib-purchase-copy strong{display:block;font-size:14px;line-height:1.6;overflow-wrap:anywhere}.lib-purchase-copy p{margin-top:6px;font-size:11px;line-height:1.7;color:var(--muted);overflow-wrap:anywhere}.lib-purchase-copy small{display:block;margin-top:8px;font-size:10px;line-height:1.8;color:var(--subdued);overflow-wrap:anywhere;font-variant-numeric:tabular-nums}.lib-purchase-action{display:inline-flex;align-items:center;gap:6px;flex-shrink:0;color:var(--text);font-size:12px;white-space:nowrap}.lib-purchase-action:hover{color:var(--primary)}.lib-purchases>p{padding:24px;border-radius:var(--radius-panel);background:var(--surface-elevated);font-size:13px;line-height:1.8;color:var(--muted)}.library-page :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:720px){.library-page{gap:22px}.lib-heading{flex-direction:column;gap:4px}.lib-history-card{display:grid;grid-template-columns:54px minmax(0,1fr);gap:12px;padding:16px}.lib-history-cover{width:54px}.lib-history-copy h2{font-size:14px}.lib-resume{grid-column:2;justify-self:start;padding:7px 13px;font-size:11px}.lib-purchase{display:grid;grid-template-columns:36px minmax(0,1fr);gap:12px;padding:16px}.lib-purchase-icon{width:36px}.lib-purchase-action,.lib-purchase>.quiet-tag{grid-column:2;justify-self:start}.lib-tabs{gap:6px}.lib-tabs button{padding:8px 12px;font-size:11px}}
@media(prefers-reduced-motion:reduce){.lib-tabs button,.lib-history-card{transition:none}}
.collection-view-grid .lib-history-list,.collection-view-grid .lib-purchases{grid-template-columns:repeat(auto-fill,minmax(min(100%,220px),1fr));align-items:stretch}.collection-view-grid .lib-history-card,.collection-view-grid .lib-purchase{display:flex;flex-direction:column;align-items:stretch;gap:14px;padding:16px}.collection-view-grid .lib-history-cover{width:100%;max-width:none;aspect-ratio:1}.collection-view-grid .lib-history-copy,.collection-view-grid .lib-purchase-copy{flex:1}.collection-view-grid .lib-resume,.collection-view-grid .lib-purchase-action{align-self:flex-start}.collection-view-grid .lib-purchase-icon{width:64px}.collection-view-grid .lib-purchases>p{grid-column:1/-1}
.collection-view-compact .lib-history-list,.collection-view-compact .lib-purchases{gap:6px}.collection-view-compact .lib-history-card,.collection-view-compact .lib-purchase{padding:10px 12px;gap:12px;border-radius:8px}.collection-view-compact .lib-history-cover{width:40px}.collection-view-compact .lib-purchase-icon{width:32px}.collection-view-compact .lib-history-copy h2,.collection-view-compact .lib-purchase-copy strong{font-size:12px}.collection-view-compact .lib-history-copy p,.collection-view-compact .lib-history-copy small,.collection-view-compact .lib-purchase-copy p,.collection-view-compact .lib-purchase-copy small{margin-top:3px;font-size:10px}.collection-view-compact .lib-progress{margin-top:6px}.collection-view-compact .lib-resume{min-height:32px;padding:6px 10px;font-size:11px}
@media(max-width:720px){.collection-view-compact .lib-history-card{grid-template-columns:40px minmax(0,1fr)}.collection-view-compact .lib-purchase{grid-template-columns:32px minmax(0,1fr)}}
</style>
