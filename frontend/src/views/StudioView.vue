<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { albumsService, courseService } from '../api';
import type { CategoryTreeInterface } from '../api/category/interfaces';
import type { TrackInfoInterface } from '../api/albums/interfaces';
import { isDemoMode } from '../config';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import Service from '../utils/request';
import { resolveMediaUrl } from '../utils/media';
import { readLocal, saveLocal } from '../utils/storage';
import PaginationControls from '../components/PaginationControls.vue';

interface Draft { title: string; category: string; intro: string; savedAt?: number }
interface OwnAlbum { id: number; title: string; count: number; payType?: string; priceType?: string; price?: number; tracksForFree?: number }
interface UploadedAudio { mediaFileId: string; mediaUrl: string }

const auth = useAuthStore();
const library = useLibraryStore();
const player = usePlayerStore();
const uploadService = new Service();
const draft = reactive(readLocal<Draft>('bookworm.creator-draft', { title: '', category: '', intro: '' }));
const categories = ref<{ id: number; label: string }[]>([]);
const ownAlbums = ref<OwnAlbum[]>([]);
const coverFile = ref<File | null>(null);
const audioFile = ref<File | null>(null);
const coverUrl = ref('');
const publicAlbum = ref(false);
const publicTrack = ref(true);
const payType = ref('0101');
const priceType = ref('0202');
const price = ref(1);
const tracksForFree = ref(0);
const selectedAlbumId = ref<number | ''>('');
const trackTitle = ref('');
const trackIntro = ref('');
const uploadedAudio = ref<UploadedAudio | null>(null);
const preview = ref<HTMLAudioElement | null>(null);
const previewUrl = ref('');
const savedTrackId = ref<number | null>(null);
const savedTracks = ref<{ id: number; title: string }[]>([]);
const tracksPage = ref(1);
const tracksTotal = ref(0);
const tracksLoading = ref(false);
const tracksPageSize = 20;
let tracksVersion = 0;
const busy = ref('');
const message = ref('');
const error = ref('');
const playing = ref(false);
const canWrite = computed(() => !isDemoMode && auth.isAuthenticated);
const roleLabel = computed(() => auth.profile?.roles?.includes('SUPER_ADMIN') ? '超级管理员' : '普通用户');
const selectedAlbum = computed(() => ownAlbums.value.find(item => item.id === Number(selectedAlbumId.value)));

function selectFile(event: Event, kind: 'cover' | 'audio') {
  const file = (event.target as HTMLInputElement).files?.[0] || null;
  const maximumMb = kind === 'audio' ? 50 : 10;
  if (file && file.size > maximumMb * 1024 * 1024) {
    error.value = `请选择不超过 ${maximumMb} MB 的${kind === 'audio' ? '音频' : '封面'}文件。`;
    (event.target as HTMLInputElement).value = '';
    return;
  }
  error.value = '';
  if (kind === 'cover') { coverFile.value = file; coverUrl.value = ''; }
  else { audioFile.value = file; uploadedAudio.value = null; }
}

function saveDraft() {
  draft.savedAt = Date.now();
  saveLocal('bookworm.creator-draft', draft);
  message.value = '草稿已保存在当前浏览器，尚未创建服务端专辑。';
}

async function loadAlbums() {
  const response = await albumsService.getAllAlbumList();
  ownAlbums.value = response.data.map(item => ({
    id: Number(item.id || item.albumId), title: item.albumTitle, count: item.includeTrackCount || 0,
    payType: item.payType, priceType: item.priceType, price: item.price, tracksForFree: item.tracksForFree,
  }));
  if (!selectedAlbumId.value && ownAlbums.value.length) selectedAlbumId.value = ownAlbums.value[0].id;
}

async function loadTracks(page = 1) {
  const version = ++tracksVersion;
  if (!selectedAlbumId.value || !canWrite.value) { savedTracks.value = []; tracksTotal.value = 0; tracksLoading.value = false; return; }
  const albumId = Number(selectedAlbumId.value);
  tracksLoading.value = true;
  savedTracks.value = [];
  try {
    const response = await albumsService.getTrackList({ page, limit: tracksPageSize, status: '', albumId });
    if (version !== tracksVersion || Number(selectedAlbumId.value) !== albumId) return;
    tracksPage.value = page;
    tracksTotal.value = Number(response.data.total);
    const lastPage = Math.max(1, Number(response.data.pages));
    if (page > lastPage) { await loadTracks(lastPage); return; }
    savedTracks.value = response.data.records.map(track => ({ id: track.trackId, title: track.trackTitle }));
  } catch (failure) { if (version === tracksVersion) error.value = failure instanceof Error ? failure.message : '声音列表加载失败'; }
  finally { if (version === tracksVersion) tracksLoading.value = false; }
}

async function previewTrack(trackId: number) {
  try {
    previewUrl.value = (await albumsService.getPlayback(trackId)).data.mediaUrl;
    savedTrackId.value = trackId;
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '媒体地址读取失败'; }
}

async function initialize() {
  if (!canWrite.value) return;
  try {
    const response = await courseService.getAllCategory();
    const tree = response.data as unknown as CategoryTreeInterface[];
    categories.value = tree.flatMap(first => (first.categoryChild || []).flatMap(second =>
      (second.categoryChild || []).map(third => ({ id: third.categoryId, label: `${first.categoryName} / ${second.categoryName} / ${third.categoryName}` })),
    ));
    await loadAlbums();
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '创作资料加载失败'; }
}

async function createAlbum() {
  if (!canWrite.value || busy.value) return;
  if (!categories.value.some(item => String(item.id) === String(draft.category))) { error.value = '请选择实际内容分类。'; return; }
  if (!coverFile.value && !coverUrl.value) { error.value = '请先选择专辑封面。'; return; }
  busy.value = 'album'; error.value = ''; message.value = '';
  try {
    if (!coverUrl.value && coverFile.value) coverUrl.value = (await uploadService.upload<string>('/api/album/fileUpload', coverFile.value)).data;
    const response = await albumsService.addAlbum({
      albumTitle: draft.title.trim(), category3Id: Number(draft.category), albumIntro: draft.intro.trim(),
      coverUrl: coverUrl.value, isOpen: publicAlbum.value ? '1' : '0', payType: payType.value,
      ...(payType.value === '0101' ? {} : { priceType: priceType.value, price: price.value, discount: -1, vipDiscount: -1, tracksForFree: tracksForFree.value }),
      estimatedTrackCount: 1, albumAttributeValueVoList: [],
    });
    selectedAlbumId.value = Number(response.data);
    message.value = `专辑已创建，编号 ${response.data}。可以继续上传声音。`;
    await loadAlbums();
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '专辑创建失败'; }
  finally { busy.value = ''; }
}

async function uploadTrack() {
  if (!canWrite.value || busy.value) return;
  if (!selectedAlbumId.value || !audioFile.value || !trackTitle.value.trim()) { error.value = '请选择所属专辑、音频文件并填写声音标题。'; return; }
  busy.value = 'track'; error.value = ''; message.value = '';
  try {
    if (!uploadedAudio.value) uploadedAudio.value = (await uploadService.upload<UploadedAudio>('/api/album/trackInfo/uploadTrack', audioFile.value)).data;
    const response = await albumsService.addTrackInfo({
      albumId: Number(selectedAlbumId.value), mediaFileId: uploadedAudio.value.mediaFileId,
      trackTitle: trackTitle.value.trim(), trackIntro: trackIntro.value.trim(), isOpen: publicTrack.value ? '1' : '0',
      coverUrl: coverUrl.value || undefined,
    } as TrackInfoInterface);
    savedTrackId.value = Number(response.data);
    previewUrl.value = (await albumsService.getPlayback(savedTrackId.value)).data.mediaUrl;
    uploadedAudio.value = null;
    message.value = `声音已保存，编号 ${savedTrackId.value}。点击下方播放器试听。`;
    await loadAlbums();
    const currentAlbum = ownAlbums.value.find(item => item.id === Number(selectedAlbumId.value));
    await loadTracks(Math.max(1, Math.ceil((currentAlbum?.count || 1) / tracksPageSize)));
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '声音上传或保存失败'; }
  finally { busy.value = ''; }
}

function onPreviewPlay() {
  playing.value = true;
  if (player.playing) void player.toggle();
}

watch(() => player.playing, active => { if (active) preview.value?.pause(); });
watch(selectedAlbumId, () => { preview.value?.pause(); previewUrl.value = ''; savedTrackId.value = null; tracksPage.value = 1; tracksTotal.value = 0; void loadTracks(); });
watch(() => auth.isAuthenticated, active => {
  if (active) void initialize();
  else { preview.value?.pause(); previewUrl.value = ''; ownAlbums.value = []; selectedAlbumId.value = ''; }
});
onMounted(initialize);
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">EVERY VOICE HAS A STORY</span><h1>创作中心</h1><p>创建专辑、上传声音，再亲耳听一遍。</p></div><span class="quiet-tag">{{ isDemoMode ? '离线展示' : auth.isAuthenticated ? roleLabel : '请先登录' }}</span></section>
  <p v-if="isDemoMode" class="soft-note">当前为离线展示。创建专辑与上传音频请在本地开发环境使用。</p>
  <p v-else-if="!auth.isAuthenticated" class="soft-note">登录后可以管理自己的内容。<RouterLink to="/login?redirect=/studio">前往登录或注册</RouterLink></p>
  <p v-if="error" class="studio-status studio-error" role="alert">{{ error }}</p>
  <p v-if="message" class="studio-status" role="status">{{ message }}</p>
  <div class="studio-grid">
    <div class="studio-steps">
      <form class="editor-panel" @submit.prevent="createAlbum">
        <header><h2>01 · 创建专辑</h2><span>{{ draft.savedAt ? '浏览器草稿已保存' : '从一个想法开始' }}</span></header>
        <label>专辑名称<input v-model="draft.title" required minlength="2" maxlength="100" placeholder="为你的声音专辑起个名字" /></label>
        <label>内容分类<select v-model="draft.category" required :disabled="!canWrite"><option disabled value="">选择实际三级分类</option><option v-for="category in categories" :key="category.id" :value="String(category.id)">{{ category.label }}</option></select></label>
        <label>收听方式<select v-model="payType" :disabled="!canWrite"><option value="0101">免费</option><option value="0102">VIP 免费</option><option value="0103">付费</option></select></label>
        <template v-if="payType !== '0101'"><label>计价方式<select v-model="priceType"><option value="0202">整专辑购买</option><option value="0201">按集购买</option></select></label><label>原价（元）<input v-model.number="price" type="number" min="0.01" max="9999.99" step="0.01" required /></label><label>免费试听集数<input v-model.number="tracksForFree" type="number" min="0" step="1" required /></label></template>
        <label>专辑简介<textarea v-model="draft.intro" required maxlength="2000" rows="3" placeholder="介绍这张专辑的内容与听众" /></label>
        <label>专辑封面<input type="file" accept="image/png,image/jpeg,image/webp,image/gif" :disabled="!canWrite || !!busy" @change="selectFile($event, 'cover')" /></label>
        <img v-if="coverUrl" :src="resolveMediaUrl(coverUrl)" alt="已上传封面" class="studio-cover" />
        <label class="studio-check"><input v-model="publicAlbum" type="checkbox" :disabled="!canWrite || !!busy" />公开专辑，允许其他听众访问</label>
        <div class="editor-actions"><button class="primary-button" type="submit" :disabled="!canWrite || !!busy">{{ busy === 'album' ? '正在创建…' : '创建专辑' }}</button><button class="secondary-button" type="button" @click="saveDraft">保存本地草稿</button></div>
      </form>
      <form class="editor-panel" @submit.prevent="uploadTrack">
        <header><h2>02 · 上传并保存声音</h2><span>音频文件不超过 50 MB</span></header>
        <label>所属专辑<select v-model="selectedAlbumId" required :disabled="!canWrite || !!busy"><option disabled value="">选择本人已有专辑</option><option v-for="album in ownAlbums" :key="album.id" :value="album.id">{{ album.title }}</option></select></label>
        <p v-if="selectedAlbum?.payType" class="soft-note">当前专辑：{{ selectedAlbum.payType === '0101' ? '免费' : selectedAlbum.payType === '0102' ? 'VIP 免费，非会员可购买' : '付费' }}<template v-if="selectedAlbum.payType !== '0101'"> · {{ selectedAlbum.priceType === '0201' ? '按曲购买' : '整专辑购买' }} · 原价 ¥{{ Number(selectedAlbum.price).toFixed(2) }} · 前 {{ selectedAlbum.tracksForFree || 0 }} 曲免费试听</template></p>
        <label>声音标题<input v-model="trackTitle" required maxlength="100" placeholder="为这段声音命名" /></label>
        <label>声音简介<textarea v-model="trackIntro" rows="2" maxlength="2000" placeholder="简要介绍这段声音" /></label>
        <label class="studio-check"><input v-model="publicTrack" type="checkbox" :disabled="!canWrite || !!busy" />公开声音（仍受所属专辑公开状态与收费规则约束）</label>
        <p class="soft-note">单曲价格和 VIP 免费规则继承所属专辑；按集购买仅解锁所购声音，整专辑购买解锁该专辑。当前不支持为同一专辑内各曲单独定价。</p>
        <label>音频文件<input type="file" accept=".mp3,.m4a,.wav,.ogg,.flac,.aac" :disabled="!canWrite || !!busy" @change="selectFile($event, 'audio')" /></label>
        <p v-if="uploadedAudio" class="soft-note">音频已上传，保存失败时可以重试，无需重复上传文件。</p>
        <div class="editor-actions"><button class="primary-button" type="submit" :disabled="!canWrite || !!busy">{{ busy === 'track' ? '正在上传或保存…' : '上传并保存声音' }}</button></div>
      </form>
      <section class="editor-panel"><header><h2>03 · 试听已保存的声音</h2><span>{{ savedTrackId ? `声音编号 ${savedTrackId}` : '选择已保存的声音试听' }}</span></header><button v-for="track in savedTracks" :key="track.id" class="studio-album" type="button" @click="previewTrack(track.id)"><strong>{{ track.title }}</strong><span>点击载入真实音频</span></button><audio v-if="previewUrl" ref="preview" :src="previewUrl" controls preload="metadata" class="studio-audio" @playing="onPreviewPlay" @pause="playing = false" @ended="playing = false" @error="error = '音频暂时无法加载，请检查媒体地址和网络。'"></audio><p v-else class="empty-copy">保存或选择声音后，这里显示真实音频播放器。</p><p v-if="previewUrl" class="soft-note">{{ playing ? '正在播放' : '点击播放器试听。上传成功不代表播放已经验证。' }}</p></section>
    </div>
    <aside class="album-about"><span class="eyebrow">YOUR OWN LIBRARY</span><h2>我的专辑</h2><p v-if="!ownAlbums.length">{{ canWrite ? '还没有专辑，从左侧创建第一张。' : '登录后读取本人真实专辑。' }}</p><button v-for="album in ownAlbums" :key="album.id" class="studio-album" @click="selectedAlbumId = album.id"><strong>{{ album.title }}</strong><span>{{ album.count }} 个声音 · 选择上传</span></button><div class="about-divider"></div><p>普通用户只能管理自己的专辑与声音。超级管理员权限由服务端校验，注册时不能自行申请。</p><p class="soft-note">支持免费、VIP 免费与余额购买；不模拟审核或创作收益。</p></aside>
  </div>
  <PaginationControls v-if="canWrite" :page="tracksPage" :page-size="tracksPageSize" :total="tracksTotal" :disabled="tracksLoading || Boolean(busy)" label="个声音" @change="loadTracks" />
</template>

<style scoped>
.studio-steps{display:grid;gap:24px;min-width:0}.studio-status{padding:14px 18px;border:1px solid var(--line);border-radius:12px;background:var(--surface);margin-bottom:20px;color:var(--text)}.studio-error{border-color:#b65b5b;color:#ffb4b4}.studio-cover{width:96px;height:96px;object-fit:cover;border-radius:10px;margin:8px 0}.editor-panel .studio-check{display:flex;align-items:center;gap:10px}.editor-panel .studio-check input{width:18px;height:18px;accent-color:var(--accent)}.editor-panel input[type=file]{line-height:1.7}.editor-panel input[type=file]::file-selector-button{border:1px solid var(--line);border-radius:8px;background:var(--surface);color:var(--text);padding:8px 12px;margin-right:12px;cursor:pointer}.studio-audio{width:100%;margin-top:16px}.studio-album{width:100%;text-align:left;padding:14px 0;border-bottom:1px solid var(--line);display:grid;gap:6px;background:transparent;color:var(--text)}.studio-album span{font-size:12px;color:var(--muted)}
</style>
