<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { creatorsApi, type PublicCreator, type CreatorTrack } from '../api/creators';
import type { ListeningAlbum } from '../data/catalog';
import { isDemoMode } from '../config';
import { formatTime } from '../utils/storage';
import AlbumCard from '../components/AlbumCard.vue';
import AppIcon from '../components/AppIcon.vue';
import AccessBadge from '../components/AccessBadge.vue';
import PaginationControls from '../components/PaginationControls.vue';
const route = useRoute();
const creator = ref<PublicCreator | null>(null);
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
let version = 0;
let albumVersion = 0;
const firstTrack = computed(() => tracks.value[0]);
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
</script>
<template>
  <p v-if="loading" class="loading-panel" role="status">正在读取创作者主页…</p>
  <section v-if="error" class="empty-state"><AppIcon name="User" :size="40" /><h1>创作者主页暂不可用</h1><p>{{ error }}</p><button class="secondary-button" @click="load">重新加载</button><RouterLink class="text-link" to="/creators">发现创作者</RouterLink></section>
  <template v-if="creator">
    <header class="creator-hero"><div class="creator-portrait"><img v-if="creator.avatarUrl && !avatarFailed" :src="creator.avatarUrl" :alt="creator.nickname" @error="avatarFailed = true" /><AppIcon v-else name="User" :size="76" /></div><div><span class="eyebrow">PUBLIC CREATOR / 创作者</span><h1>{{ creator.nickname || '未命名创作者' }}</h1><p>{{ Number(creator.playCount).toLocaleString('zh-CN') }} 次累计播放 <span>·</span> {{ creator.albumCount }} 张公开专辑 <span>·</span> {{ creator.trackCount }} 个公开声音</p></div></header>
    <nav class="creator-actions"><RouterLink v-if="firstTrack" class="primary-button" :to="`/track/${firstTrack.trackId}`"><AppIcon name="Play" :size="20" />查看热门声音</RouterLink><a class="secondary-button" href="#creator-albums">浏览作品</a><RouterLink class="text-link" to="/creators">更多创作者<AppIcon name="ArrowRight" :size="15" /></RouterLink></nav>
    <div class="creator-body"><section><header class="section-heading"><h2>热门声音</h2><span class="tiny-label">累计播放量 · 最多 10 首</span></header><p v-if="tracksError" class="soft-note">{{ tracksError }}</p><div v-else class="creator-tracks"><RouterLink v-for="(track,index) in tracks" :key="track.trackId" :to="`/track/${track.trackId}`" class="creator-track"><span class="creator-track-number">{{ index + 1 }}</span><img v-if="track.coverUrl" :src="track.coverUrl" alt="" loading="lazy" /><AppIcon v-else name="AudioLines" /><div><strong>{{ track.trackTitle }}</strong><small>{{ track.albumTitle }}</small><AccessBadge :pay-type="track.payType" :price-type="track.priceType" /></div><span class="creator-track-plays">{{ Number(track.playCount).toLocaleString('zh-CN') }}</span><span>{{ formatTime(track.mediaDuration) }}</span></RouterLink><p v-if="!tracks.length" class="empty-copy">暂无公开声音。</p></div></section><aside class="creator-about"><span class="eyebrow">ABOUT</span><h2>关于创作者</h2><p>{{ creator.intro || '创作者尚未填写公开简介。' }}</p><small>主页只展示公开且审核通过的作品。收费标记代表作品规则，收听资格以播放时校验为准。</small></aside></div>
    <section id="creator-albums" class="content-section"><header class="section-heading"><h2>公开专辑</h2><span>{{ total }} 张</span></header><p v-if="albumsLoading" class="empty-copy">正在读取作品…</p><p v-else-if="albumsError" class="soft-note">{{ albumsError }} <button class="text-link" @click="loadAlbums(page)">重试</button></p><div v-else class="browse-grid"><AlbumCard v-for="album in albums" :key="album.id" :album="album" /></div><PaginationControls :page="page" :page-size="12" :total="total" :disabled="albumsLoading" label="张专辑" @change="loadAlbums" /></section>
  </template>
</template>
<style scoped>
.creator-hero{display:flex;align-items:flex-end;gap:30px;min-height:300px;margin:-10px -16px 0;padding:48px 32px 32px;background:linear-gradient(135deg,#35433c,#252c29 55%,var(--bg));border-radius:12px 12px 0 0}.creator-portrait{width:180px;height:180px;flex-shrink:0;border-radius:50%;overflow:hidden;display:grid;place-items:center;background:var(--surface);color:var(--muted);box-shadow:0 10px 36px #0003}.creator-portrait img{width:100%;height:100%;object-fit:cover}.creator-hero h1{font-family:inherit;font-size:clamp(36px,5.5vw,86px);letter-spacing:-.055em;line-height:1.08;margin:18px 0 22px;overflow-wrap:anywhere}.creator-hero p{font-size:13px;line-height:1.9;color:var(--muted)}.creator-hero p span{margin:0 8px}.creator-actions{display:flex;align-items:center;flex-wrap:wrap;gap:16px;padding:26px 0 34px}.creator-actions>.text-link{margin-left:auto}.creator-body{display:grid;grid-template-columns:minmax(0,1fr) 280px;gap:32px}.creator-track{display:grid;grid-template-columns:20px 44px minmax(0,1fr) 80px 44px;gap:14px;align-items:center;padding:12px 10px;border-radius:7px;font-size:12px}.creator-track:hover{background:var(--surface)}.creator-track img{width:44px;height:44px;border-radius:5px;object-fit:cover}.creator-track strong,.creator-track small{display:block}.creator-track strong{color:var(--text);font-size:13px;line-height:1.6}.creator-track small{color:var(--muted);margin:3px 0 6px}.creator-track>span{color:var(--muted)}.creator-about{background:var(--surface);padding:24px;border-radius:10px;align-self:start}.creator-about h2{font-size:21px;margin:16px 0}.creator-about p{white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.9;font-size:13px}.creator-about small{display:block;color:var(--muted);line-height:1.8;margin-top:24px}#creator-albums{scroll-margin-top:90px}@media(max-width:950px){.creator-body{grid-template-columns:1fr}.creator-hero{gap:22px}.creator-portrait{width:130px;height:130px}}@media(max-width:600px){.creator-hero{margin:0;padding:32px 18px;display:block;min-height:0}.creator-portrait{width:104px;height:104px}.creator-hero h1{font-size:38px}.creator-track{grid-template-columns:18px 36px minmax(0,1fr) 40px;gap:9px}.creator-track img{width:36px;height:36px}.creator-track-plays{display:none}.creator-actions{gap:10px}.creator-actions>.text-link{margin-left:0}.creator-body{gap:24px}}
</style>
