<script setup lang="ts">
import CreatorCertificationBadge from '../components/CreatorCertificationBadge.vue';
import ContentUnavailable from '../components/ContentUnavailable.vue';
import { useSupportPage } from '../composables/usePageSupport';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { usePlayerStore } from '../stores/player';
import { useAlbumPalette } from '../composables/useAlbumPalette';
import { creatorsApi, type PublicCreator, type CreatorTrack } from '../api/creators';
import type { ListeningAlbum } from '../data/catalog';
import { isDemoMode } from '../config';
import { formatTime } from '../utils/storage';
import AlbumCard from '../components/AlbumCard.vue';
import AppIcon from '../components/AppIcon.vue';
import AccessBadge from '../components/AccessBadge.vue';
import PaginationControls from '../components/PaginationControls.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import DetailStickyBar from '../components/DetailStickyBar.vue';
import PlayingIndicator from '../components/PlayingIndicator.vue';
import MediaHeroBackdrop from '../components/MediaHeroBackdrop.vue';
import ReelPreviewButton from '../components/ReelPreviewButton.vue';
import { usePreviewReelStore } from '../stores/previewReel';
const route = useRoute();
const reel = usePreviewReelStore();
function previewTracks() {
  if (!creator.value) return;
  reel.showCollection(`${creator.value.nickname} · 热门声音`, tracks.value.map(track => ({ album: { id: track.albumId, title: track.albumTitle, creator: creator.value!.nickname, creatorId: creator.value!.id, cover: track.coverUrl || creator.value!.avatarUrl || '', description: '', category: '', count: 0, demo: false }, chapter: { id: track.trackId, title: track.trackTitle, duration: track.mediaDuration }, avatar: creator.value!.avatarUrl || '' })));
}
const creator = ref<PublicCreator | null>(null);
useSupportPage(() => creator.value && ({ path: `/creator/${creator.value.id}`, title: creator.value.nickname }));
const tracks = ref<CreatorTrack[]>([]);
const albums = ref<ListeningAlbum[]>([]);
const total = ref(0);
const page = ref(1);
const loading = ref(false);
const albumsLoading = ref(false);
const error = ref('');
const albumsError = ref('');
const tracksError = ref('');
const avatarFailed = ref(false);
const failedCovers = reactive(new Set<string>());
let version = 0;
let albumVersion = 0;
const firstTrack = computed(() => tracks.value[0]);
const player = usePlayerStore();
const primaryAction = ref<HTMLElement>();
const palette = useAlbumPalette(() => creator.value?.id, () => avatarFailed.value ? '' : creator.value?.avatarUrl || '');
const isCurrentTrack = (track: CreatorTrack) => String(player.chapter?.id) === String(track.trackId);
const isFeaturedCurrent = computed(() => Boolean(firstTrack.value && isCurrentTrack(firstTrack.value)));
async function loadAlbums(nextPage: number) {
  if (!creator.value) return;
  const request = ++albumVersion;
  const id = creator.value.id;
  albumsLoading.value = true; albumsError.value = '';
  try {
    const response = await creatorsApi.albums(id, nextPage);
    if (request !== albumVersion || creator.value?.id !== id) return;
    albums.value = response.data.records.map(item => ({ id: item.id, title: item.albumTitle, cover: item.coverUrl, description: item.albumIntro,
      category: '', creator: creator.value!.nickname, creatorId: id, count: item.includeTrackCount, payType: item.payType, priceType: item.priceType, demo: false }));
    total.value = response.data.total; page.value = nextPage;
  } catch (failure) { if (request === albumVersion) albumsError.value = failure instanceof Error ? failure.message : '专辑暂不可用'; }
  finally { if (request === albumVersion) albumsLoading.value = false; }
}
async function load() {
  const request = ++version;
  albumVersion++; creator.value = null; tracks.value = []; albums.value = []; page.value = 1;
  error.value = ''; tracksError.value = ''; avatarFailed.value = false; loading.value = false;
  const id = Number(route.params.id);
  if (isDemoMode) { error.value = '离线展示尚未连接真实创作者资料。'; return; }
  if (!Number.isSafeInteger(id) || id <= 0) { error.value = '创作者编号无效。'; return; }
  loading.value = true;
  try {
    const profile = await creatorsApi.profile(id);
    if (request !== version) return;
    creator.value = profile.data;
    const trackTask = creatorsApi.tracks(id).then(response => { if (request === version) tracks.value = response.data; })
      .catch(failure => { if (request === version) tracksError.value = failure instanceof Error ? failure.message : '热门声音暂不可用'; });
    await Promise.all([trackTask, loadAlbums(1)]);
  } catch (failure) { if (request === version) error.value = failure instanceof Error ? failure.message : '创作者资料暂不可用'; }
  finally { if (request === version) loading.value = false; }
}
watch(() => route.params.id, load, { immediate: true });
onBeforeUnmount(() => { version++; albumVersion++; });
</script>
<template>
  <ContentSkeleton v-if="loading && !creator" variant="track" label="正在读取创作者主页" />
  <ContentUnavailable v-if="error" title="创作者主页暂不可用" :message="error" retryable @retry="load" />
  <template v-if="creator">
    <header class="creator-hero" :style="{ '--creator-accent': palette.accent }"><MediaHeroBackdrop class="creator-backdrop" :url="creator.heroBgUrl" :type="creator.heroBgType" :album-id="creator.id" :cover="avatarFailed ? '' : creator.avatarUrl || ''" /><div class="creator-portrait"><img v-if="creator.avatarUrl && !avatarFailed" :src="creator.avatarUrl" :alt="creator.nickname" width="180" height="180" decoding="async" @error="avatarFailed = true" /><AppIcon v-else name="User" :size="76" /></div><div><span class="eyebrow">PUBLIC CREATOR / 创作者</span><h1>{{ creator.nickname || '未命名创作者' }}</h1><p>{{ Number(creator.playCount).toLocaleString('zh-CN') }} 次累计播放 <span>·</span> {{ creator.albumCount }} 张公开专辑 <span>·</span> {{ creator.trackCount }} 个公开声音</p></div></header>
    <nav class="creator-actions" aria-label="创作者作品操作">
      <CreatorCertificationBadge :user-id="creator.id" />
      <span ref="primaryAction" class="creator-primary-entry"><button v-if="isFeaturedCurrent" class="creator-primary-play" :disabled="player.loading" :aria-label="player.playing ? '暂停当前热门声音' : '继续当前热门声音'" @click="player.toggle"><AppIcon :name="player.playing ? 'Pause' : 'Play'" :size="24" /></button><RouterLink v-else-if="firstTrack" class="creator-primary-play" :to="`/track/${firstTrack.trackId}`" aria-label="打开热门声音详情并选择收听"><AppIcon name="Play" :size="24" /></RouterLink></span>
      <ReelPreviewButton :cover="creator.avatarUrl || ''" :disabled="!tracks.length" @click="previewTracks" />
      <span v-if="!isFeaturedCurrent && firstTrack" class="creator-entry-note">进入声音页选择收听</span>
      <a class="secondary-button" href="#creator-albums">浏览作品</a><RouterLink class="text-link" to="/creators">更多创作者<AppIcon name="ArrowRight" :size="15" /></RouterLink>
    </nav>
    <DetailStickyBar :title="creator.nickname" :accent-color="palette.accent" :target="primaryAction" :playing="isFeaturedCurrent && player.playing" :disabled="!firstTrack || player.loading" :to="!isFeaturedCurrent && firstTrack ? `/track/${firstTrack.trackId}` : undefined" :action-label="!isFeaturedCurrent ? '打开热门声音详情并选择收听' : undefined" @play="player.toggle" />
    <section class="creator-body" aria-labelledby="creator-tracks-title">
      <header class="section-heading"><h2 id="creator-tracks-title">热门声音</h2><span class="tiny-label">累计播放量 · 最多 10 首</span></header>
      <ContentSkeleton v-if="loading" variant="rows" label="正在读取热门声音" /><p v-else-if="tracksError" class="soft-note">{{ tracksError }}</p>
      <div v-else class="creator-tracks">
        <article v-for="(track,index) in tracks" :key="track.trackId" class="creator-track" :class="{ 'is-current': isCurrentTrack(track), 'is-playing': isCurrentTrack(track) && player.playing }">
          <button v-if="isCurrentTrack(track)" class="creator-track-index" :disabled="player.loading" :aria-label="`${player.playing ? '暂停' : '继续收听'}：${track.trackTitle}`" @click="player.toggle"><span class="creator-track-number">{{ index + 1 }}</span><PlayingIndicator v-if="player.playing" /><AppIcon :name="player.playing ? 'Pause' : 'Play'" :size="16" /></button>
          <RouterLink v-else class="creator-track-index" :to="`/track/${track.trackId}`" :aria-label="`查看${track.trackTitle}并选择收听`"><span class="creator-track-number">{{ index + 1 }}</span><AppIcon name="Play" :size="16" /></RouterLink>
          <RouterLink class="creator-track-cover" :to="`/track/${track.trackId}`" :aria-label="`查看声音：${track.trackTitle}`"><img v-if="track.coverUrl && !failedCovers.has(track.coverUrl)" :src="track.coverUrl" alt="" width="40" height="40" loading="lazy" decoding="async" @error="failedCovers.add(track.coverUrl)" /><AppIcon v-else name="AudioLines" :size="21" /></RouterLink>
          <div class="creator-track-copy"><RouterLink class="creator-track-title" :to="`/track/${track.trackId}`">{{ track.trackTitle }}</RouterLink><small><RouterLink :to="`/album/${track.albumId}`">{{ track.albumTitle }}</RouterLink><AccessBadge :pay-type="track.payType" :price-type="track.priceType" /></small></div>
          <span class="creator-track-plays">{{ Number(track.playCount).toLocaleString('zh-CN') }}</span><span class="creator-track-duration">{{ formatTime(track.mediaDuration) }}</span>
        </article>
        <p v-if="!tracks.length" class="empty-copy">暂无公开声音。</p>
      </div>
    </section>
    <section id="creator-albums" class="content-section"><header class="section-heading"><h2>公开专辑</h2><span>{{ albumsLoading ? '…' : total }} 张</span></header><ContentSkeleton v-if="albumsLoading" variant="cards" label="正在读取公开专辑" /><p v-else-if="albumsError" class="soft-note">{{ albumsError }} <button class="text-link" @click="loadAlbums(page)">重试</button></p><div v-else class="browse-grid"><AlbumCard v-for="album in albums" :key="album.id" :album="album" /></div><PaginationControls :page="page" :page-size="12" :total="total" :disabled="albumsLoading" label="张专辑" @change="loadAlbums" /></section>
    <section class="creator-about content-section"><span class="eyebrow">ABOUT</span><h2>关于创作者</h2><p>{{ creator.intro || '创作者尚未填写公开简介。' }}</p><small>主页只展示公开且审核通过的作品。收费标记代表作品规则，收听资格以播放时校验为准。</small></section>
  </template>
</template>
<style scoped>
.creator-hero{display:flex;align-items:flex-end;gap:clamp(20px,3cqi,32px);min-height:clamp(248px,28cqi,276px);padding:clamp(20px,2.4cqi,28px);border-radius:var(--radius-panel);background:linear-gradient(180deg,color-mix(in srgb,var(--creator-accent) 28%,#000),var(--surface-base))}
.creator-hero>div:last-child{min-width:0}.creator-portrait{width:180px;aspect-ratio:1;flex-shrink:0;border-radius:var(--radius-round);overflow:hidden;display:grid;place-items:center;background:var(--surface-elevated);color:var(--muted);box-shadow:var(--shadow-card)}.creator-portrait img{width:100%;height:100%;object-fit:cover}
.creator-hero h1{font-family:inherit;font-size:var(--text-display);font-weight:800;letter-spacing:-.03em;line-height:1.12;margin:16px 0 20px;overflow-wrap:anywhere;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}.creator-hero p{font-size:14px;line-height:1.45;color:var(--muted);font-variant-numeric:tabular-nums}.creator-hero p span{margin:0 8px}
.creator-actions{display:flex;align-items:center;flex-wrap:wrap;gap:16px;padding:24px 0}.creator-actions>.text-link{margin-left:auto}.creator-primary-entry{display:block;min-height:56px}.creator-primary-play{display:grid;place-items:center;width:56px;height:56px;border-radius:50%;background:var(--primary);color:var(--on-primary)}.creator-primary-play:hover:not(:disabled){background:var(--primary-hover);transform:scale(1.04)}.creator-primary-play:active:not(:disabled){background:var(--primary-pressed);transform:scale(.96)}.creator-primary-play:disabled{opacity:.45}.creator-body{min-width:0}.creator-track{display:grid;grid-template-columns:24px 40px minmax(0,1fr) 84px 48px;gap:16px;align-items:center;min-height:56px;padding:8px 16px;border-radius:4px;font-size:14px;transition:background-color var(--dur-fast) var(--ease-spotify)}.creator-track:hover,.creator-track:focus-within{background:var(--surface-row-hover)}.creator-track.is-current{background:var(--surface-row-selected)}.creator-track.is-current .creator-track-title{color:var(--primary)}.creator-track-cover{display:grid;place-items:center;width:40px;height:40px;border-radius:4px;overflow:hidden;background:var(--surface-elevated)}.creator-track img{width:100%;height:100%;object-fit:cover}.creator-track-copy{min-width:0}.creator-track-title{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;color:var(--text);font-size:16px;line-height:1.5;font-weight:500}.creator-track-title:hover,.creator-track-copy small>a:hover{text-decoration:underline}.creator-track-copy small{display:flex;align-items:center;gap:6px;min-width:0;color:var(--muted);margin-top:2px;font-size:12px;line-height:1.4}.creator-track-copy small>a{min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.creator-track-copy :deep(.access-badge){flex-shrink:0;font-size:10px;padding:1px 4px}.creator-track>span{color:var(--muted);font-variant-numeric:tabular-nums}.creator-track-duration{text-align:right;white-space:nowrap}.creator-track-index{display:grid;place-items:center;width:24px;min-height:32px;color:var(--muted);font-variant-numeric:tabular-nums}.creator-track-index>*{grid-area:1/1}.creator-track-index>svg{opacity:0}.creator-track:hover .creator-track-number,.creator-track:focus-within .creator-track-number,.creator-track.is-current .creator-track-number{opacity:0}.creator-track:hover .creator-track-index>svg,.creator-track:focus-within .creator-track-index>svg,.creator-track.is-current:not(.is-playing) .creator-track-index>svg{opacity:1}.creator-track:hover .playing-indicator,.creator-track:focus-within .playing-indicator{opacity:0}
.creator-about{background:var(--surface-elevated);padding:24px;border-radius:var(--radius-panel);align-self:start}.creator-about h2{font-size:24px;letter-spacing:-.02em;margin:16px 0}.creator-about p{white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.7;font-size:16px;max-width:44em;color:var(--muted)}.creator-about small{display:block;color:var(--subdued);line-height:1.8;margin-top:24px}#creator-albums{scroll-margin-top:64px}a:focus-visible,button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}
@media(max-width:950px){.creator-body{grid-template-columns:1fr}.creator-portrait{width:130px}.creator-hero{padding:28px;gap:22px}}@media(max-width:600px){.creator-hero{padding:24px 18px;flex-direction:column;align-items:flex-start;min-height:0}.creator-portrait{width:104px}.creator-hero h1{font-size:36px}.creator-track{grid-template-columns:18px 36px minmax(0,1fr) 38px;gap:8px;padding-inline:2px}.creator-track-cover{width:36px}.creator-track-plays{display:none}.creator-actions{gap:10px}.creator-actions>.text-link{margin-left:0}.creator-body{gap:24px}.creator-body .section-heading{flex-wrap:wrap;gap:10px}}
@media(prefers-reduced-motion:reduce){.creator-track{transition:none}}
@container main-canvas (max-width:620px){.creator-track{grid-template-columns:24px 40px minmax(0,1fr) 48px;gap:12px}.creator-track-plays{display:none}.creator-hero{gap:20px}.creator-about{max-width:100%}}
.creator-entry-note{color:var(--muted);font-size:12px;line-height:1.4}
.creator-backdrop{display:block}.creator-hero{position:relative;isolation:isolate;overflow:hidden}.creator-hero>.creator-portrait,.creator-hero>div:last-child{position:relative;z-index:1}
@media(min-width:721px){.creator-hero{position:relative;isolation:isolate;overflow:hidden;min-height:clamp(236px,28cqi,276px)}.creator-backdrop{display:block}.creator-hero>.creator-portrait,.creator-hero>div:last-child{position:relative;z-index:1}.creator-portrait{width:clamp(148px,16cqi,232px);box-shadow:none}.creator-about p{max-width:44em;font-size:16px;line-height:1.7}.creator-about h2{font-size:24px}.creator-track{padding:0 16px}.creator-track:focus-within{outline:none}.creator-actions{padding:clamp(18px,2cqi,24px) 0}}
@media(min-width:721px){.creator-portrait{width:clamp(132px,18cqi,210px)}.creator-track-index>*{transition:opacity var(--motion-fast) var(--ease-spotify)}}
@media(prefers-reduced-motion:reduce){.creator-track-index>*{transition:none}}
</style>
