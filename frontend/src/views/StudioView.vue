<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { albumsService, courseService } from '../api';
import type { CategoryTreeInterface } from '../api/category/interfaces';
import type { TrackInfoInterface } from '../api/albums/interfaces';
import { isDemoMode } from '../config';
import { useAuthStore } from '../stores/auth';
import { usePlayerStore } from '../stores/player';
import Service from '../utils/request';
import { resolveMediaUrl } from '../utils/media';
import { readLocal, saveLocal } from '../utils/storage';
import PaginationControls from '../components/PaginationControls.vue';
import AppIcon from '../components/AppIcon.vue';
import AccessBadge from '../components/AccessBadge.vue';

interface Draft { title: string; category: string; intro: string; savedAt?: number }
interface OwnAlbum { id: number; title: string; count: number; cover: string; payType?: string; priceType?: string; price?: number; tracksForFree?: number }
interface UploadedAudio { mediaFileId: string; mediaUrl: string }

const auth = useAuthStore();
const player = usePlayerStore();
const uploadService = new Service();
const activeWorkspace = ref<'tracks' | 'create'>('tracks');
const albumsLoading = ref(false);
const coverDragging = ref(false);
const audioDragging = ref(false);
const localCoverPreview = ref('');
const previewLoading = ref(false);
const unconfirmed = ref('');
let context = 0;
let albumsVersion = 0;
let previewVersion = 0;
let disposed = false;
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
const coverPreview = computed(() => localCoverPreview.value || (coverUrl.value ? resolveMediaUrl(coverUrl.value) : ''));
const payOptions = [{ value: '0101', label: '免费收听', description: '所有听众均可直接播放' }, { value: '0102', label: 'VIP 免费', description: '有效会员免费，非会员可购' }, { value: '0103', label: '付费内容', description: '购买后解锁完整收听' }];
const current = (generation: number) => !disposed && generation === context && canWrite.value;

function clearCoverPreview() {
  if (localCoverPreview.value) URL.revokeObjectURL(localCoverPreview.value);
  localCoverPreview.value = '';
}

function applyFile(file: File, kind: 'cover' | 'audio') {
  if (!canWrite.value || busy.value) return false;
  const valid = kind === 'cover' ? /\.(png|jpe?g|webp|gif)$/i : /\.(mp3|m4a|wav|ogg|flac|aac)$/i;
  if (!valid.test(file.name)) { error.value = kind === 'cover' ? '请选择 PNG、JPEG、WebP 或 GIF 图片。' : '请选择 MP3、M4A、WAV、OGG、FLAC 或 AAC 音频。'; return false; }
  const maximumMb = kind === 'audio' ? 50 : 10;
  if (!file.size || file.size > maximumMb * 1024 * 1024) { error.value = `文件不能为空，且不能超过 ${maximumMb} MB。`; return false; }
  error.value = '';
  if (kind === 'cover') { clearCoverPreview(); coverFile.value = file; coverUrl.value = ''; localCoverPreview.value = URL.createObjectURL(file); }
  else { audioFile.value = file; uploadedAudio.value = null; if (!trackTitle.value.trim()) trackTitle.value = file.name.replace(/\.[^.]+$/, '').slice(0, 100); }
  return true;
}

function selectFile(event: Event, kind: 'cover' | 'audio') {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (file) applyFile(file, kind);
}

function dropFile(event: DragEvent, kind: 'cover' | 'audio') {
  coverDragging.value = false; audioDragging.value = false;
  if (!canWrite.value || busy.value) return;
  const files = event.dataTransfer?.files;
  if (!files?.length) return;
  if (files.length !== 1) { error.value = '每次请选择一个文件。'; return; }
  applyFile(files[0]!, kind);
}

function selectAlbum(id: number) {
  if (busy.value) return;
  selectedAlbumId.value = id;
  activeWorkspace.value = 'tracks';
}

function saveDraft() {
  draft.savedAt = Date.now();
  saveLocal('bookworm.creator-draft', draft);
  message.value = '草稿已保存在当前浏览器，尚未创建服务端专辑。';
}

async function loadAlbums() {
  if (!canWrite.value) return;
  const generation = context;
  const version = ++albumsVersion;
  albumsLoading.value = true;
  try {
    const response = await albumsService.getAllAlbumList();
    if (!current(generation) || version !== albumsVersion) return;
    ownAlbums.value = response.data.map(item => ({
      id: Number(item.id || item.albumId), title: item.albumTitle, count: item.includeTrackCount || 0, cover: item.coverUrl,
      payType: item.payType, priceType: item.priceType, price: item.price, tracksForFree: item.tracksForFree,
    }));
    if (!ownAlbums.value.some(album => album.id === selectedAlbumId.value)) selectedAlbumId.value = ownAlbums.value[0]?.id || '';
    if (!ownAlbums.value.length) activeWorkspace.value = 'create';
  } finally { if (current(generation) && version === albumsVersion) albumsLoading.value = false; }
}

async function loadTracks(page = 1) {
  const generation = context;
  const version = ++tracksVersion;
  if (!selectedAlbumId.value || !canWrite.value) { savedTracks.value = []; tracksTotal.value = 0; tracksLoading.value = false; return; }
  const albumId = Number(selectedAlbumId.value);
  tracksLoading.value = true;
  savedTracks.value = [];
  try {
    const response = await albumsService.getTrackList({ page, limit: tracksPageSize, status: '', albumId });
    if (!current(generation) || version !== tracksVersion || Number(selectedAlbumId.value) !== albumId) return;
    tracksPage.value = page;
    tracksTotal.value = Number(response.data.total);
    const lastPage = Math.max(1, Number(response.data.pages));
    if (page > lastPage) { await loadTracks(lastPage); return; }
    savedTracks.value = response.data.records.map(track => ({ id: track.trackId, title: track.trackTitle }));
  } catch (failure) { if (current(generation) && version === tracksVersion) error.value = failure instanceof Error ? failure.message : '声音列表加载失败'; }
  finally { if (current(generation) && version === tracksVersion) tracksLoading.value = false; }
}

async function previewTrack(trackId: number) {
  const generation = context;
  const version = ++previewVersion;
  const albumId = selectedAlbumId.value;
  previewLoading.value = true;
  error.value = '';
  try {
    const response = await albumsService.getPlayback(trackId);
    if (!current(generation) || version !== previewVersion || albumId !== selectedAlbumId.value) return;
    preview.value?.pause(); playing.value = false;
    previewUrl.value = response.data.mediaUrl;
    savedTrackId.value = trackId;
  } catch (failure) { if (current(generation) && version === previewVersion) error.value = failure instanceof Error ? failure.message : '试听地址读取失败，已保存的声音不会重复提交。'; }
  finally { if (current(generation) && version === previewVersion) previewLoading.value = false; }
}

async function initialize() {
  if (!canWrite.value) return;
  const generation = context;
  try {
    const response = await courseService.getAllCategory();
    if (!current(generation)) return;
    const tree = response.data as unknown as CategoryTreeInterface[];
    categories.value = tree.flatMap(first => (first.categoryChild || []).flatMap(second =>
      (second.categoryChild || []).map(third => ({ id: third.categoryId, label: `${first.categoryName} / ${second.categoryName} / ${third.categoryName}` })),
    ));
    await loadAlbums();
  } catch (failure) { if (current(generation)) error.value = failure instanceof Error ? failure.message : '创作资料加载失败'; }
}

async function createAlbum() {
  if (!canWrite.value || busy.value || unconfirmed.value) return;
  if (!categories.value.some(item => String(item.id) === String(draft.category))) { error.value = '请选择实际内容分类。'; return; }
  if (!coverFile.value && !coverUrl.value) { error.value = '请先选择专辑封面。'; return; }
  busy.value = 'album'; error.value = ''; message.value = '';
  const generation = context;
  let savedId: number | null = null;
  let saving = false;
  try {
    if (!coverUrl.value && coverFile.value) {
      const uploaded = await uploadService.upload<string>('/api/album/fileUpload', coverFile.value);
      if (!current(generation)) return;
      coverUrl.value = uploaded.data;
    }
    if (!current(generation)) return;
    saving = true;
    const response = await albumsService.addAlbum({
      albumTitle: draft.title.trim(), category3Id: Number(draft.category), albumIntro: draft.intro.trim(),
      coverUrl: coverUrl.value, isOpen: publicAlbum.value ? '1' : '0', payType: payType.value,
      ...(payType.value === '0101' ? {} : { priceType: priceType.value, price: price.value, discount: -1, vipDiscount: -1, tracksForFree: tracksForFree.value }),
      estimatedTrackCount: 1, albumAttributeValueVoList: [],
    });
    if (!current(generation)) return;
    savedId = Number(response.data);
    saving = false;
    selectedAlbumId.value = savedId;
    activeWorkspace.value = 'tracks';
    Object.assign(draft, { title: '', category: '', intro: '', savedAt: undefined });
    saveLocal('bookworm.creator-draft', draft);
    clearCoverPreview(); coverFile.value = null; coverUrl.value = '';
    message.value = `专辑已创建，编号 ${response.data}。可以继续上传声音。`;
    await loadAlbums();
  } catch (failure) {
    if (!current(generation)) return;
    if (saving) unconfirmed.value = '专辑创建结果未确认';
    error.value = savedId ? `专辑 #${savedId} 已创建，列表刷新失败，请刷新列表。` : failure instanceof Error ? failure.message : '专辑创建失败';
  }
  finally { if (current(generation)) busy.value = ''; }
}

async function uploadTrack() {
  if (!canWrite.value || busy.value || unconfirmed.value) return;
  if (!selectedAlbumId.value || !audioFile.value || !trackTitle.value.trim()) { error.value = '请选择所属专辑、音频文件并填写声音标题。'; return; }
  busy.value = 'track'; error.value = ''; message.value = '';
  const generation = context;
  const albumId = Number(selectedAlbumId.value);
  let savedId: number | null = null;
  let saving = false;
  try {
    if (!uploadedAudio.value) {
      const uploaded = await uploadService.upload<UploadedAudio>('/api/album/trackInfo/uploadTrack', audioFile.value);
      if (!current(generation)) return;
      uploadedAudio.value = uploaded.data;
    }
    if (!current(generation)) return;
    saving = true;
    const response = await albumsService.addTrackInfo({
      albumId, mediaFileId: uploadedAudio.value.mediaFileId,
      trackTitle: trackTitle.value.trim(), trackIntro: trackIntro.value.trim(), isOpen: publicTrack.value ? '1' : '0',
      coverUrl: selectedAlbum.value?.cover || undefined,
    } as TrackInfoInterface);
    if (!current(generation)) return;
    savedId = Number(response.data);
    saving = false;
    uploadedAudio.value = null;
    audioFile.value = null; trackTitle.value = ''; trackIntro.value = '';
    message.value = `声音已保存，编号 ${savedId}。可在下方载入试听。`;
    await loadAlbums();
    if (!current(generation)) return;
    const currentAlbum = ownAlbums.value.find(item => item.id === Number(selectedAlbumId.value));
    await loadTracks(Math.max(1, Math.ceil((currentAlbum?.count || 1) / tracksPageSize)));
    if (current(generation) && selectedAlbumId.value === albumId) await previewTrack(savedId);
  } catch (failure) {
    if (!current(generation)) return;
    if (saving) unconfirmed.value = '声音保存结果未确认';
    error.value = savedId ? `声音 #${savedId} 已保存，列表刷新失败，请刷新后试听。` : failure instanceof Error ? failure.message : '声音上传或保存失败';
  }
  finally { if (current(generation)) busy.value = ''; }
}

async function refreshRecords() {
  const generation = context;
  try { await loadAlbums(); if (current(generation)) await loadTracks(); }
  catch (failure) { if (current(generation)) error.value = failure instanceof Error ? failure.message : '列表刷新失败'; }
}

function onPreviewPlay() {
  playing.value = true;
  if (player.playing) void player.toggle();
}

watch(() => player.playing, active => { if (active) preview.value?.pause(); });
watch(activeWorkspace, mode => { if (mode === 'create') { preview.value?.pause(); playing.value = false; } });
watch(selectedAlbumId, () => { previewVersion++; preview.value?.pause(); playing.value = false; previewLoading.value = false; previewUrl.value = ''; savedTrackId.value = null; tracksPage.value = 1; tracksTotal.value = 0; void loadTracks(); });
watch([() => auth.profile?.id, () => auth.token], () => {
  context++; albumsVersion++; tracksVersion++; previewVersion++;
  preview.value?.pause(); playing.value = false; previewUrl.value = ''; savedTrackId.value = null;
  ownAlbums.value = []; selectedAlbumId.value = ''; categories.value = []; savedTracks.value = [];
  albumsLoading.value = false; tracksLoading.value = false; previewLoading.value = false;
  clearCoverPreview(); coverFile.value = null; audioFile.value = null; coverUrl.value = ''; uploadedAudio.value = null;
  busy.value = ''; message.value = ''; error.value = ''; unconfirmed.value = ''; trackTitle.value = ''; trackIntro.value = '';
  void initialize();
}, { immediate: true });
onBeforeUnmount(() => { disposed = true; context++; preview.value?.pause(); clearCoverPreview(); });
</script>

<template>
  <div class="studio-shell">
    <header class="studio-hero">
      <div><span class="eyebrow">EVERY VOICE HAS A STORY</span><h1>创作中心</h1><p>整理你的声音，让每一次发布都从容一点。</p></div>
      <div class="studio-hero-actions"><span class="quiet-tag">{{ isDemoMode ? '离线展示' : auth.isAuthenticated ? roleLabel : '请先登录' }}</span><nav class="studio-modes" aria-label="创作工作区"><button type="button" :aria-pressed="activeWorkspace === 'tracks'" :disabled="Boolean(busy)" @click="activeWorkspace = 'tracks'">上传与管理声音</button><button type="button" :aria-pressed="activeWorkspace === 'create'" :disabled="Boolean(busy)" @click="activeWorkspace = 'create'"><AppIcon name="Plus" :size="15" />新建专辑</button></nav></div>
    </header>
    <p v-if="isDemoMode" class="studio-note">当前为离线展示。连接内容服务后可创建专辑、上传音频。</p>
    <p v-else-if="!auth.isAuthenticated" class="studio-note">登录后管理自己的专辑与声音。<RouterLink to="/login?redirect=/studio">前往登录或注册<AppIcon name="ArrowRight" :size="14" /></RouterLink></p>
    <Transition name="studio-banner"><p v-if="error" class="studio-alert studio-error" role="alert"><span>{{ error }}</span><button type="button" aria-label="关闭错误提示" @click="error = ''"><AppIcon name="X" :size="16" /></button></p></Transition>
    <Transition name="studio-banner"><p v-if="message" class="studio-alert studio-success" role="status"><span>{{ message }}</span><button type="button" aria-label="关闭提示" @click="message = ''"><AppIcon name="X" :size="16" /></button></p></Transition>
    <div v-if="unconfirmed" class="studio-note" role="alert"><p>{{ unconfirmed }}。请先刷新并核对列表，确认未保存后再重试，避免重复创建。</p><div class="studio-actions"><button class="secondary-button" type="button" :disabled="albumsLoading || tracksLoading" @click="refreshRecords">刷新列表</button><button class="text-link" type="button" @click="unconfirmed = ''">已核对，允许重试</button></div></div>
    <div class="studio-workspace">
      <div class="studio-main">
        <Transition name="studio-pane" mode="out-in">
          <form v-if="activeWorkspace === 'create'" key="create" class="studio-card" @submit.prevent="createAlbum">
            <header class="studio-card-heading"><div><span class="studio-kicker">YOUR NEXT RELEASE</span><h2>创建新专辑</h2></div><small>{{ draft.savedAt ? '浏览器草稿已保存' : '从一个想法开始' }}</small></header>
            <fieldset class="studio-fields" :disabled="!canWrite || Boolean(busy)">
              <div class="studio-identity">
                <label class="studio-field"><span>专辑封面</span><span class="studio-cover-drop" :class="{ 'is-dragging': coverDragging, 'has-preview': Boolean(coverPreview) }" @dragover.prevent="coverDragging = canWrite && !busy" @dragleave.prevent="coverDragging = false" @drop.prevent="dropFile($event, 'cover')"><input class="studio-file-input" type="file" accept="image/png,image/jpeg,image/webp,image/gif" aria-label="选择专辑封面" @change="selectFile($event, 'cover')" /><img v-if="coverPreview" :src="coverPreview" alt="待上传封面预览" /><span class="studio-cover-caption"><AppIcon name="Upload" :size="24" /><strong>{{ coverPreview ? '更换封面' : '点击或拖拽封面' }}</strong><small>建议 1:1 · 不超过 10 MB</small></span></span></label>
                <div class="studio-identity-fields"><label class="studio-field"><span>专辑名称</span><input v-model="draft.title" class="studio-input" required minlength="2" maxlength="100" placeholder="为你的声音专辑起个名字" /></label><label class="studio-field"><span>内容分类</span><select v-model="draft.category" class="studio-input" required><option disabled value="">选择实际三级分类</option><option v-for="category in categories" :key="category.id" :value="String(category.id)">{{ category.label }}</option></select></label><label class="studio-field"><span>专辑简介</span><textarea v-model="draft.intro" class="studio-input" required maxlength="2000" rows="3" placeholder="介绍这张专辑的内容与听众" /></label></div>
              </div>
              <fieldset class="studio-choice-group"><legend>收听方式</legend><div class="studio-choices"><label v-for="option in payOptions" :key="option.value" class="studio-choice" :class="{ 'is-selected': payType === option.value }"><input v-model="payType" type="radio" name="studio-pay-type" :value="option.value" /><span><strong>{{ option.label }}</strong><small>{{ option.description }}</small></span></label></div></fieldset>
              <div v-if="payType !== '0101'" class="studio-pricing"><fieldset class="studio-choice-group"><legend>计价方式</legend><div class="studio-price-modes"><label :class="{ 'is-selected': priceType === '0202' }"><input v-model="priceType" type="radio" name="studio-price-type" value="0202" /><span>整专辑购买</span></label><label :class="{ 'is-selected': priceType === '0201' }"><input v-model="priceType" type="radio" name="studio-price-type" value="0201" /><span>按集购买</span></label></div></fieldset><label class="studio-field"><span>原价（元）</span><input v-model.number="price" class="studio-input" type="number" min="0.01" max="9999.99" step="0.01" required /></label><label class="studio-field"><span>免费试听集数</span><input v-model.number="tracksForFree" class="studio-input" type="number" min="0" step="1" required /></label></div>
              <label class="studio-switch-row"><span><strong>公开专辑</strong><small>开启后允许其他听众按收听规则访问。</small></span><span class="studio-switch"><input v-model="publicAlbum" type="checkbox" aria-label="公开专辑" /><span aria-hidden="true"></span></span></label>
              <div class="studio-actions"><button class="primary-button" type="submit" :disabled="Boolean(unconfirmed)">{{ busy === 'album' ? '正在创建…' : '创建专辑' }}</button><button class="secondary-button" type="button" @click="saveDraft">保存本地草稿</button></div>
            </fieldset>
          </form>
          <div v-else key="tracks" class="studio-track-stack">
            <form class="studio-card" @submit.prevent="uploadTrack">
              <header class="studio-card-heading"><div><span class="studio-kicker">UPLOAD YOUR SOUND</span><h2>上传并保存声音</h2></div><small>每次上传一条声音</small></header>
              <fieldset class="studio-fields" :disabled="!canWrite || Boolean(busy)">
                <label class="studio-field"><span>所属专辑</span><select v-model="selectedAlbumId" class="studio-input" required><option disabled value="">选择本人已有专辑</option><option v-for="album in ownAlbums" :key="album.id" :value="album.id">{{ album.title }}</option></select></label>
                <p v-if="selectedAlbum?.payType" class="studio-rule"><AccessBadge :pay-type="selectedAlbum.payType" :price-type="selectedAlbum.priceType" /><template v-if="selectedAlbum.payType !== '0101'">{{ selectedAlbum.priceType === '0201' ? '按曲购买' : '整专辑购买' }} · 原价 ¥{{ Number(selectedAlbum.price).toFixed(2) }} · 前 {{ selectedAlbum.tracksForFree || 0 }} 曲免费试听</template><template v-else>所有听众均可直接收听。</template></p>
                <label class="studio-audio-drop" :class="{ 'is-dragging': audioDragging, 'has-file': Boolean(audioFile) }" @dragover.prevent="audioDragging = canWrite && !busy" @dragleave.prevent="audioDragging = false" @drop.prevent="dropFile($event, 'audio')"><input class="studio-file-input" type="file" accept=".mp3,.m4a,.wav,.ogg,.flac,.aac" aria-label="选择音频文件" @change="selectFile($event, 'audio')" /><span class="studio-upload-symbol"><AppIcon :name="audioFile ? 'AudioLines' : 'Upload'" :size="25" /></span><span class="studio-file-description"><strong>{{ audioFile?.name || '将音频拖到这里，或点击选择' }}</strong><small>{{ audioFile ? `${(audioFile.size / 1024 / 1024).toFixed(2)} MB · 可重新选择文件` : 'MP3 / M4A / WAV / OGG / FLAC / AAC · 不超过 50 MB' }}</small></span><span class="studio-file-action">选择文件</span></label>
                <label class="studio-field"><span>声音标题</span><input v-model="trackTitle" class="studio-input" required maxlength="100" placeholder="为这段声音命名" /></label><label class="studio-field"><span>声音简介</span><textarea v-model="trackIntro" class="studio-input" rows="2" maxlength="2000" placeholder="简要介绍这段声音" /></label>
                <label class="studio-switch-row"><span><strong>公开声音</strong><small>仍受所属专辑公开状态与收费规则约束。</small></span><span class="studio-switch"><input v-model="publicTrack" type="checkbox" aria-label="公开声音" /><span aria-hidden="true"></span></span></label>
                <p class="studio-hint">价格和 VIP 免费规则继承所属专辑；按集购买仅解锁所购声音，整专辑购买解锁该专辑。暂不支持同一专辑内各曲独立定价。</p>
                <p v-if="uploadedAudio" class="studio-note">音频已上传。确认声音尚未保存后，可以复用该文件重试保存。</p>
                <div class="studio-actions"><button class="primary-button" type="submit" :disabled="!selectedAlbumId || !audioFile || Boolean(unconfirmed)"><AppIcon name="Upload" :size="16" />{{ busy === 'track' ? '正在上传或保存…' : '上传并保存声音' }}</button></div>
              </fieldset>
            </form>
            <section class="studio-card studio-track-list" :aria-busy="tracksLoading">
              <header class="studio-card-heading"><div><span class="studio-kicker">LISTEN BEFORE YOU RELEASE</span><h2>已保存的声音</h2></div><button class="text-link" type="button" :disabled="!canWrite || Boolean(busy) || tracksLoading" @click="loadTracks(tracksPage)"><AppIcon name="RotateCw" :size="14" />刷新</button></header>
              <div class="studio-preview"><div><span class="studio-preview-dot" :class="{ 'is-playing': playing }"></span><strong>{{ previewLoading ? '正在读取试听地址…' : savedTrackId ? `声音 #${savedTrackId}` : '选择一条声音试听' }}</strong><small v-if="savedTrackId">{{ playing ? '正在播放' : '已载入，点击播放试听' }}</small></div><audio v-if="previewUrl" ref="preview" :src="previewUrl" controls preload="metadata" @playing="onPreviewPlay" @pause="playing = false" @ended="playing = false" @error="error = '声音已保存，但音频暂时无法加载，请检查媒体地址和网络。'"></audio><p v-else class="studio-hint">从下方列表选择声音，载入实际音频。上传成功不代表已经试听。</p></div>
              <div v-if="tracksLoading" class="studio-skeleton-list" role="status" aria-label="正在加载声音列表"><span v-for="index in 5" :key="index" class="studio-skeleton"></span></div>
              <div v-else-if="savedTracks.length" class="studio-saved-tracks"><button v-for="(track, index) in savedTracks" :key="track.id" type="button" class="studio-track-row" :class="{ 'is-selected': savedTrackId === track.id }" :disabled="Boolean(busy) || previewLoading" :aria-pressed="savedTrackId === track.id" @click="previewTrack(track.id)"><span class="studio-track-number">{{ (tracksPage - 1) * tracksPageSize + index + 1 }}</span><strong>{{ track.title }}</strong><span class="studio-track-action"><AppIcon :name="savedTrackId === track.id && playing ? 'Volume2' : 'Play'" :size="15" />{{ savedTrackId === track.id ? '已载入' : '试听' }}</span></button></div>
              <p v-else class="studio-empty">{{ selectedAlbumId ? '这张专辑还没有已保存的声音。' : '选择一张专辑，开始整理你的声音。' }}</p>
              <PaginationControls v-if="canWrite" :page="tracksPage" :page-size="tracksPageSize" :total="tracksTotal" :disabled="tracksLoading || Boolean(busy)" label="个声音" @change="loadTracks" />
            </section>
          </div>
        </Transition>
      </div>
      <aside class="studio-library" :aria-busy="albumsLoading"><header class="studio-card-heading"><div><span class="studio-kicker">YOUR OWN LIBRARY</span><h2>我的专辑</h2></div><span class="quiet-tag">{{ ownAlbums.length }}</span></header><div v-if="albumsLoading" class="studio-skeleton-list" role="status" aria-label="正在加载专辑"><span v-for="index in 4" :key="index" class="studio-skeleton"></span></div><div v-else-if="ownAlbums.length" class="studio-library-scroll"><button v-for="album in ownAlbums" :key="album.id" type="button" class="studio-library-item" :class="{ 'is-selected': selectedAlbumId === album.id }" :aria-pressed="selectedAlbumId === album.id" :disabled="Boolean(busy)" @click="selectAlbum(album.id)"><span class="studio-library-cover"><img v-if="album.cover" :src="resolveMediaUrl(album.cover)" alt="" loading="lazy" /><AppIcon v-else name="AudioLines" :size="20" /></span><span class="studio-library-copy"><strong>{{ album.title }}</strong><small>{{ album.count }} 个声音 · {{ selectedAlbumId === album.id ? '当前选中' : '选择上传' }}</small><AccessBadge v-if="album.payType" :pay-type="album.payType" :price-type="album.priceType" /></span></button></div><p v-else class="studio-empty">{{ canWrite ? '还没有专辑，从新建专辑开始。' : '登录后读取本人真实专辑。' }}</p><footer><button class="text-link" type="button" :disabled="!canWrite || albumsLoading || Boolean(busy)" @click="refreshRecords">刷新专辑列表<AppIcon name="RotateCw" :size="14" /></button><p>普通用户管理自己的作品；管理员权限由服务端校验。不展示虚构收益或审核状态。</p></footer></aside>
    </div>
  </div>
</template>

<style scoped>
.studio-shell .studio-input:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.studio-shell{--st-surface:var(--surface-elevated);--st-input:var(--input-bg);--st-border:var(--border-default);display:grid;gap:20px;min-width:0}.studio-hero{display:flex;align-items:center;justify-content:space-between;gap:24px;padding:26px 0 14px}.studio-hero h1{font-size:clamp(30px,3.3vw,44px);letter-spacing:-.04em;margin:12px 0}.studio-hero p{font-size:13px;color:var(--muted);line-height:1.8}.studio-hero-actions{display:grid;justify-items:end;gap:16px}.studio-modes{display:flex;gap:4px;padding:4px;background:var(--st-input);border:1px solid var(--st-border);border-radius:999px}.studio-modes button{display:flex;align-items:center;gap:6px;border-radius:999px;font-size:12px;padding:10px 15px;white-space:nowrap;color:var(--muted)}.studio-modes button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}.studio-note,.studio-alert{padding:14px 18px;border-radius:10px;font-size:12px;line-height:1.8;border:1px solid var(--st-border);background:var(--st-surface)}.studio-note a,.studio-shell .text-link{display:inline-flex;align-items:center;gap:6px}.studio-note a{margin-left:12px;color:var(--primary)}.studio-alert{display:flex;align-items:center;justify-content:space-between;gap:16px}.studio-alert button{display:grid;place-items:center;flex-shrink:0}.studio-error{background:var(--error-bg,#3d2024);color:var(--error-text,#ffb4b4)}.studio-success{background:var(--success-bg,#173a24);color:var(--success-text,#b7f7cc)}
.studio-workspace{display:grid;grid-template-columns:minmax(0,1fr) 300px;gap:22px;align-items:start}.studio-main,.studio-track-stack{display:grid;gap:22px;min-width:0}.studio-card,.studio-library{padding:24px;border-radius:14px;background:var(--st-surface);border:1px solid var(--border-subtle)}.studio-card-heading{display:flex;align-items:center;justify-content:space-between;gap:16px;margin-bottom:22px;padding-bottom:18px;border-bottom:1px solid var(--border-subtle)}.studio-kicker{display:block;font-size:9px;letter-spacing:.13em;color:var(--subdued);margin-bottom:8px}.studio-card h2,.studio-library h2{font-size:21px;letter-spacing:-.03em}.studio-card-heading small{font-size:11px;color:var(--muted)}.studio-shell fieldset{padding:0;margin:0;border:0;min-width:0}.studio-fields{display:grid;gap:22px}.studio-field,.studio-identity-fields{display:grid;gap:9px;min-width:0}.studio-field>span:first-child,.studio-choice-group legend{font-size:12px;font-weight:600;color:var(--muted)}.studio-input{width:100%;min-height:44px;padding:11px 13px;border:1px solid var(--st-border);border-radius:8px;background:var(--st-input);color:var(--text);font:inherit;font-size:13px}.studio-input:hover:not(:disabled){border-color:var(--border-strong)}.studio-input:focus{border-color:var(--primary);outline:2px solid var(--accent-soft);outline-offset:2px}.studio-input::placeholder{color:var(--subdued)}textarea.studio-input{resize:vertical;line-height:1.7}.studio-identity{display:grid;grid-template-columns:168px minmax(0,1fr);gap:22px;align-items:start}.studio-identity-fields{gap:16px}.studio-cover-drop{position:relative;display:grid;place-items:center;width:168px;aspect-ratio:1;overflow:hidden;border-radius:12px;border:1px dashed var(--border-strong);background:var(--st-input);cursor:pointer}.studio-cover-drop>img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover}.studio-cover-caption{position:relative;display:grid;justify-items:center;gap:9px;padding:14px;text-align:center;color:var(--muted);font-size:12px}.studio-cover-caption small{font-size:10px}.studio-cover-drop.has-preview .studio-cover-caption{opacity:0;background:#000a;align-content:center;width:100%;height:100%;color:#fff;transition:opacity .15s}.studio-cover-drop.has-preview:hover .studio-cover-caption,.studio-cover-drop.has-preview:focus-within .studio-cover-caption{opacity:1}.studio-file-input,.studio-choice input,.studio-price-modes input{position:absolute;width:1px;height:1px;padding:0;opacity:0;overflow:hidden}.studio-cover-drop:focus-within,.studio-audio-drop:focus-within,.studio-choice:focus-within,.studio-price-modes label:focus-within{outline:2px solid var(--focus-ring);outline-offset:3px}.studio-cover-drop.is-dragging,.studio-audio-drop.is-dragging{border-color:var(--primary);background:var(--accent-soft)}
.studio-choice-group legend{margin-bottom:10px}.studio-choices{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px}.studio-choice{position:relative;padding:14px;border:1px solid var(--st-border);border-radius:9px;background:var(--st-input);cursor:pointer;min-width:0}.studio-choice span{display:grid;gap:7px}.studio-choice strong{font-size:13px}.studio-choice small{font-size:11px;color:var(--muted);line-height:1.6}.studio-choice.is-selected{background:var(--accent-soft);border-color:var(--primary)}.studio-pricing{display:grid;grid-template-columns:1.4fr 1fr 1fr;gap:14px;padding:16px;border-radius:10px;background:var(--st-input)}.studio-price-modes{display:flex;padding:3px;background:var(--st-surface);border:1px solid var(--st-border);border-radius:8px;min-height:44px}.studio-price-modes label{position:relative;flex:1;display:grid;place-items:center;font-size:11px;border-radius:6px;cursor:pointer;color:var(--muted)}.studio-price-modes .is-selected{background:var(--raised);color:var(--text)}.studio-switch-row{display:flex;align-items:center;justify-content:space-between;gap:16px;padding:14px;border-radius:9px;background:var(--st-input);cursor:pointer}.studio-switch-row>span:first-child{display:grid;gap:6px}.studio-switch-row strong{font-size:12px}.studio-switch-row small{font-size:11px;color:var(--muted);line-height:1.6}.studio-switch{position:relative;width:42px;height:24px;flex-shrink:0}.studio-switch input{position:absolute;inset:0;width:100%;height:100%;margin:0;opacity:0;cursor:pointer;z-index:1}.studio-switch>span{display:block;position:absolute;inset:0;border-radius:999px;background:var(--border-strong);transition:background-color var(--motion-hover) var(--ease-standard)}.studio-switch>span:after{content:'';position:absolute;left:2px;top:2px;width:20px;height:20px;border-radius:50%;background:#fff;transition:transform var(--motion-hover) var(--ease-standard)}.studio-switch input:checked+span{background:var(--primary)}.studio-switch input:checked+span:after{transform:translateX(18px)}.studio-switch input:focus-visible+span{outline:2px solid var(--focus-ring);outline-offset:3px}.studio-actions{display:flex;align-items:center;flex-wrap:wrap;gap:12px}.studio-note .studio-actions{margin-top:12px}.studio-shell fieldset:disabled{opacity:.55}.studio-shell input:disabled,.studio-shell button:disabled{cursor:not-allowed}.studio-shell button:disabled{opacity:.5}
.studio-rule{display:flex;align-items:center;flex-wrap:wrap;gap:10px;font-size:11px;color:var(--muted);line-height:1.8}.studio-audio-drop{position:relative;display:flex;align-items:center;gap:14px;padding:20px;border:1px dashed var(--border-strong);border-radius:11px;background:var(--st-input);cursor:pointer;min-width:0}.studio-upload-symbol{display:grid;place-items:center;width:44px;height:44px;border-radius:10px;background:var(--accent-soft);color:var(--primary);flex-shrink:0}.studio-file-description{display:grid;gap:6px;flex:1;min-width:0}.studio-file-description strong{font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.studio-file-description small{font-size:11px;line-height:1.7;color:var(--muted)}.studio-file-action{padding:8px 12px;border-radius:999px;background:var(--raised);font-size:11px;white-space:nowrap}.studio-audio-drop.has-file{border-color:var(--accent-line)}.studio-hint,.studio-empty{font-size:12px;line-height:1.8;color:var(--muted)}.studio-empty{padding:16px 0}.studio-preview{padding:16px;border-radius:10px;background:var(--st-input);margin-bottom:18px}.studio-preview>div{display:flex;align-items:center;gap:8px;margin-bottom:12px}.studio-preview strong{font-size:12px}.studio-preview small{margin-left:auto;font-size:10px;color:var(--muted)}.studio-preview audio{width:100%;height:38px}.studio-preview-dot{width:6px;height:6px;flex-shrink:0;border-radius:50%;background:var(--muted)}.studio-preview-dot.is-playing{background:var(--primary)}.studio-saved-tracks{display:grid;gap:4px}.studio-track-row{display:grid;grid-template-columns:28px minmax(0,1fr) auto;gap:12px;align-items:center;text-align:left;padding:12px 10px;border-radius:8px}.studio-track-row:hover{background:var(--raised)}.studio-track-row.is-selected{background:var(--accent-soft);color:var(--primary)}.studio-track-number{font-size:11px;font-variant-numeric:tabular-nums;color:var(--muted)}.studio-track-row strong{font-size:12px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.studio-track-action{display:inline-flex;align-items:center;gap:5px;font-size:10px;color:var(--muted)}.studio-track-list :deep(.pagination-controls){margin:18px 0 0}
.studio-library{position:sticky;top:90px;max-height:calc(100dvh - var(--player, 88px) - 110px);display:flex;flex-direction:column;min-height:0}.studio-library .studio-card-heading{flex-shrink:0}.studio-library-scroll{overflow-y:auto;min-height:0;overscroll-behavior:contain;display:grid;gap:6px;padding-right:3px}.studio-library-item{display:flex;align-items:center;gap:12px;width:100%;padding:12px 8px;text-align:left;border:1px solid transparent;border-radius:9px;min-width:0}.studio-library-item:hover{background:var(--raised)}.studio-library-item.is-selected{background:var(--accent-soft);border-color:var(--accent-line)}.studio-library-cover{width:44px;height:44px;flex-shrink:0;border-radius:6px;display:grid;place-items:center;overflow:hidden;background:var(--raised);color:var(--muted)}.studio-library-cover img{width:100%;height:100%;object-fit:cover}.studio-library-copy{display:grid;gap:6px;min-width:0}.studio-library-copy strong{font-size:12px;line-height:1.5;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;overflow-wrap:anywhere}.studio-library-copy small{font-size:10px;color:var(--muted)}.studio-library-copy :deep(.access-badge){font-size:9px}.studio-library footer{margin-top:20px;padding-top:16px;border-top:1px solid var(--border-subtle);flex-shrink:0}.studio-library footer p{font-size:10px;line-height:1.8;color:var(--subdued);margin-top:12px}.studio-library footer button{font-size:11px;color:var(--muted)}.studio-skeleton-list{display:grid;gap:10px}.studio-skeleton{position:relative;display:block;height:46px;border-radius:8px;background:var(--st-input);overflow:hidden}.studio-skeleton:after{content:'';position:absolute;inset:0;background:linear-gradient(90deg,transparent,rgba(255,255,255,.06),transparent);transform:translate3d(-100%,0,0);animation:studio-shimmer 1.4s var(--ease-standard) infinite}.studio-pane-enter-active,.studio-pane-leave-active{transition:opacity var(--motion-hover) var(--ease-standard),transform var(--motion-hover) var(--ease-standard)}.studio-pane-enter-from{opacity:0;transform:translate3d(0,6px,0)}.studio-pane-leave-to{opacity:0;transform:translate3d(0,-4px,0)}.studio-banner-enter-active,.studio-banner-leave-active{transition:opacity var(--motion-hover) var(--ease-standard)}.studio-banner-enter-from,.studio-banner-leave-to{opacity:0}@keyframes studio-shimmer{to{transform:translate3d(100%,0,0)}}
@media(max-width:1100px){.studio-workspace{grid-template-columns:minmax(0,1fr) 260px}.studio-card,.studio-library{padding:20px}.studio-pricing{grid-template-columns:1fr 1fr}.studio-pricing>.studio-choice-group{grid-column:1/-1}.studio-identity{grid-template-columns:140px minmax(0,1fr);gap:18px}.studio-cover-drop{width:140px}}@media(max-width:960px){.studio-workspace{grid-template-columns:1fr}.studio-library{position:static;max-height:none}.studio-library-scroll{max-height:340px}.studio-hero{align-items:flex-start;flex-direction:column}.studio-hero-actions{width:100%;justify-items:start}.studio-identity{grid-template-columns:168px minmax(0,1fr)}.studio-cover-drop{width:168px}}@media(max-width:600px){.studio-card,.studio-library{padding:18px 16px}.studio-hero{padding-top:12px}.studio-modes{width:100%}.studio-modes button{justify-content:center;flex:1;padding:10px}.studio-identity,.studio-choices{grid-template-columns:1fr}.studio-cover-drop{width:156px}.studio-audio-drop{padding:16px;flex-wrap:wrap}.studio-file-action{margin-left:58px}.studio-card-heading{gap:8px}.studio-card-heading small{font-size:10px}.studio-preview small{display:none}.studio-track-action{font-size:0}.studio-input{font-size:16px}.studio-pricing{padding:12px;gap:12px}}@media(prefers-reduced-motion:reduce){.studio-shell *{animation:none;transition:none;scroll-behavior:auto}}
</style>
