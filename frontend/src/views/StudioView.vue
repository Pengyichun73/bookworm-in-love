<script setup lang="ts">
import { coverColor } from '../utils/coverColor';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { onBeforeRouteLeave } from 'vue-router';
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
import { onReconnect } from '../composables/useConnectivity';
import { useTrackUploadQueue, validateAudioFile, type UploadResult } from '../composables/useTrackUploadQueue';
import TrackUploadTasks from '../components/TrackUploadTasks.vue';
import CanvasMediaEditor from '../components/CanvasMediaEditor.vue';
import { inspectTrackUpload } from '../utils/trackUploadInspection';
import AlbumCard from '../components/AlbumCard.vue';
import HeroMediaPicker, { type HeroMedia } from '../components/HeroMediaPicker.vue';
import MediaHeroBackdrop from '../components/MediaHeroBackdrop.vue';
import type { ListeningAlbum } from '../data/catalog';

interface Draft { title: string; category: string; intro: string; savedAt?: number }
interface OwnAlbum { id: number; title: string; count: number; cover: string; payType?: string; priceType?: string; price?: number; tracksForFree?: number }
interface UploadedAudio { mediaFileId: string; mediaUrl: string }
interface PendingAudio { key: string; file: File; title: string }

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
const pendingAudio = ref<PendingAudio[]>([]);
const coverUrl = ref('');
const draftHero = ref<HeroMedia>({ url: null, type: null });
const heroUploading = ref(false);
const existingHero = ref<HeroMedia>({ url: null, type: null });
const existingHeroLoading = ref(false);
const existingHeroUploading = ref(false);
const heroSaveUnconfirmed = ref(false);
let heroVersion = 0;
async function loadAlbumHero() {
  const version = ++heroVersion; const generation = context; const id = Number(selectedAlbumId.value);
  existingHero.value = { url: null, type: null }; heroSaveUnconfirmed.value = false;
  if (!id || !canWrite.value) { existingHeroLoading.value = false; return; }
  existingHeroLoading.value = true;
  try {
    const info = (await albumsService.getAlbumInfo(id)).data;
    if (current(generation) && version === heroVersion) existingHero.value = { url: info.heroBgUrl || null, type: info.heroBgType || null };
  } catch (failure) { if (current(generation) && version === heroVersion) { error.value = failure instanceof Error ? failure.message : '专辑背景读取失败'; heroSaveUnconfirmed.value = true; } }
  finally { if (version === heroVersion) existingHeroLoading.value = false; }
}
async function saveAlbumHero() {
  if (!canWrite.value || !selectedAlbumId.value || busy.value || existingHeroLoading.value || existingHeroUploading.value || heroSaveUnconfirmed.value) return;
  const generation = context; const id = Number(selectedAlbumId.value); const hero = { ...existingHero.value };
  busy.value = 'hero'; error.value = ''; message.value = '';
  let saving = false;
  try {
    const info = (await albumsService.getAlbumInfo(id)).data;
    if (!current(generation) || id !== Number(selectedAlbumId.value)) return;
    saving = true;
    await albumsService.editAlbum({ ...info, id, heroBgUrl: hero.url, heroBgType: hero.type });
    if (current(generation)) message.value = '专辑背景已保存。';
  } catch (failure) { if (current(generation)) { heroSaveUnconfirmed.value = saving; error.value = saving ? '背景保存结果待核对，请重新读取专辑背景后确认，勿直接重复保存。' : failure instanceof Error ? failure.message : '背景保存失败。'; } }
  finally { if (current(generation)) busy.value = ''; }
}
const publicAlbum = ref(false);
const publicTrack = ref(true);
const payType = ref('0101');
const priceType = ref('0202');
const price = ref(1);
const tracksForFree = ref(0);
const selectedAlbumId = ref<number | ''>('');
const trackIntro = ref('');
const preview = ref<HTMLAudioElement | null>(null);
const previewUrl = ref('');
const savedTrackId = ref<number | null>(null);
const savedTracks = ref<{ id: number; title: string }[]>([]);
const tracksPage = ref(1);
const tracksTotal = ref(0);
const tracksLoading = ref(false);
const tracksPageSize = 20;
let tracksVersion = 0;
let pendingSequence = 0;
let refreshTimer: ReturnType<typeof setTimeout> | undefined;
const busy = ref('');
const message = ref('');
const error = ref('');
const playing = ref(false);
const canWrite = computed(() => !isDemoMode && auth.isAuthenticated);
const roleLabel = computed(() => auth.profile?.roles?.includes('SUPER_ADMIN') ? '超级管理员' : '普通用户');
const selectedAlbum = computed(() => ownAlbums.value.find(item => item.id === Number(selectedAlbumId.value)));
const coverPreview = computed(() => localCoverPreview.value || (coverUrl.value ? resolveMediaUrl(coverUrl.value) : ''));
const draftAlbum = computed<ListeningAlbum>(() => ({ id: 'unsaved-studio-draft', title: draft.title.trim() || '你的新专辑', cover: coverPreview.value, creator: auth.profile?.nickname || '当前创作者', category: categories.value.find(item => String(item.id) === draft.category)?.label || '尚未选择分类', description: draft.intro || '填写简介，预览将在这里同步更新。', count: 0, demo: false, payType: payType.value, priceType: priceType.value }));
const payOptions = [{ value: '0101', label: '免费收听', description: '所有听众均可直接播放' }, { value: '0102', label: 'VIP 免费', description: '有效会员免费，非会员可购' }, { value: '0103', label: '付费内容', description: '购买后解锁完整收听' }];
const current = (generation: number) => !disposed && generation === context && canWrite.value;
const uploadQueue = useTrackUploadQueue({
  concurrency: 2,
  maxTasks: 20,
  inspect: (task, signal) => inspectTrackUpload(task, Number(auth.profile?.id), {
    signal, session: { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined },
  }),
  lookup: async (task, signal) => {
    const response = await uploadService.get<UploadResult>({
      url: '/api/album/trackInfo/uploadResult', data: { requestId: task.requestId, mediaFileId: task.mediaFileId }, signal,
    });
    return response.data;
  },
  upload: async (file, signal, requestId) => {
    const response = await uploadService.upload<UploadedAudio>('/api/album/trackInfo/uploadTrack', file, { requestId }, { signal });
    return { mediaFileId: response.data.mediaFileId, mediaUrl: response.data.mediaUrl };
  },
  save: async (task, signal) => {
    const response = await albumsService.addTrackInfo({
      albumId: task.input.albumId,
      mediaFileId: task.mediaFileId,
      trackTitle: task.input.title,
      trackIntro: task.input.intro,
      isOpen: task.input.isOpen,
      coverUrl: task.input.coverUrl,
    } as TrackInfoInterface, signal);
    return Number(response.data);
  },
  onSaved: task => {
    if (disposed) return;
    message.value = `声音“${task.input.title}”已保存，编号 ${task.trackId}。`;
    const generation = context;
    clearTimeout(refreshTimer);
    refreshTimer = setTimeout(() => {
      if (!current(generation)) return;
      void loadAlbums().catch(failure => { if (current(generation)) error.value = failure instanceof Error ? failure.message : '声音已保存，专辑列表刷新失败'; });
      if (Number(selectedAlbumId.value) === task.input.albumId) void loadTracks(1);
    }, 350);
  },
});
onReconnect(async () => {
  const generation = context;
  for (const task of uploadQueue.tasks.value) {
    if (!current(generation) || !canWrite.value || busy.value || uploadQueue.checkingId.value || uploadQueue.activeCount.value) return;
    if (task.status === 'review' && (task.requestId || task.mediaFileId)) await uploadQueue.inspect(task.id);
  }
});

const { tasks: queuedUploads, activeCount: uploadActiveCount, queuedCount: uploadQueuedCount, savedCount: uploadSavedCount, checkingId: uploadCheckingId } = uploadQueue;

function clearCoverPreview() {
  if (localCoverPreview.value) URL.revokeObjectURL(localCoverPreview.value);
  localCoverPreview.value = '';
}

function applyCover(file: File) {
  if (!canWrite.value || busy.value) return false;
  if (!/\.(png|jpe?g|webp|gif)$/i.test(file.name)) { error.value = '请选择 PNG、JPEG、WebP 或 GIF 图片。'; return false; }
  if (!file.size || file.size > 10 * 1024 * 1024) { error.value = '文件不能为空，且不能超过 10 MB。'; return false; }
  error.value = '';
  clearCoverPreview(); coverFile.value = file; coverUrl.value = ''; localCoverPreview.value = URL.createObjectURL(file);
  return true;
}

function addPendingFiles(files: File[]) {
  if (!canWrite.value || busy.value) return;
  const rejected: string[] = [];
  for (const file of files) {
    const reason = validateAudioFile(file);
    if (reason) { rejected.push(`${file.name}：${reason}`); continue; }
    if (pendingAudio.value.length + queuedUploads.value.length >= uploadQueue.maxTasks) {
      rejected.push(`${file.name}：待选文件与任务合计最多 ${uploadQueue.maxTasks} 条。`); continue;
    }
    if (pendingAudio.value.some(item => item.file.name === file.name && item.file.size === file.size && item.file.lastModified === file.lastModified)) {
      rejected.push(`${file.name}：已经在待选文件中。`); continue;
    }
    pendingSequence++;
    pendingAudio.value.push({ key: `pending-${pendingSequence}`, file, title: file.name.replace(/\.[^.]+$/, '').slice(0, 100) });
  }
  error.value = rejected.join('\n');
}

function selectFile(event: Event, kind: 'cover' | 'audio') {
  const input = event.target as HTMLInputElement;
  const files = Array.from(input.files || []);
  input.value = '';
  if (kind === 'audio') addPendingFiles(files);
  else if (files[0]) applyCover(files[0]);
}

function dropFile(event: DragEvent, kind: 'cover' | 'audio') {
  coverDragging.value = false; audioDragging.value = false;
  if (!canWrite.value || busy.value) return;
  const files = event.dataTransfer?.files;
  if (!files?.length) return;
  if (kind === 'audio') addPendingFiles(Array.from(files));
  else if (files.length !== 1) error.value = '封面每次请选择一个文件。';
  else applyCover(files[0]!);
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
    const [response] = await Promise.all([courseService.getAllCategory(), loadAlbums()]);
    if (!current(generation)) return;
    const tree = response.data as unknown as CategoryTreeInterface[];
    categories.value = tree.flatMap(first => (first.categoryChild || []).flatMap(second =>
      (second.categoryChild || []).map(third => ({ id: third.categoryId, label: `${first.categoryName} / ${second.categoryName} / ${third.categoryName}` })),
    ));
  } catch (failure) { if (current(generation)) error.value = failure instanceof Error ? failure.message : '创作资料加载失败'; }
}

async function createAlbum() {
  if (!canWrite.value || busy.value || unconfirmed.value || heroUploading.value) return;
  if (!categories.value.some(item => String(item.id) === String(draft.category))) { error.value = '请选择实际内容分类。'; return; }
  if (!coverFile.value && !coverUrl.value) { error.value = '请先选择专辑封面。'; return; }
  busy.value = 'album'; error.value = ''; message.value = '';
  const generation = context;
  let savedId: number | null = null;
  let saving = false;
  try {
    if (!coverUrl.value && coverFile.value) {
      const color = await coverColor(coverFile.value);
      const uploaded = await uploadService.upload<string>('/api/album/fileUpload', coverFile.value, color ? { paletteColor: color } : {});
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
      heroBgUrl: draftHero.value.url, heroBgType: draftHero.value.type,
    });
    if (!current(generation)) return;
    savedId = Number(response.data);
    saving = false;
    selectedAlbumId.value = savedId;
    activeWorkspace.value = 'tracks';
    Object.assign(draft, { title: '', category: '', intro: '', savedAt: undefined });
    saveLocal('bookworm.creator-draft', draft);
    clearCoverPreview(); coverFile.value = null; coverUrl.value = '';
    draftHero.value = { url: null, type: null };
    message.value = `专辑已创建，编号 ${response.data}。可以继续上传声音。`;
    await loadAlbums();
  } catch (failure) {
    if (!current(generation)) return;
    if (saving) unconfirmed.value = '专辑创建结果未确认';
    error.value = savedId ? `专辑 #${savedId} 已创建，列表刷新失败，请刷新列表。` : failure instanceof Error ? failure.message : '专辑创建失败';
  }
  finally { if (current(generation)) busy.value = ''; }
}

function queueTracks() {
  if (!canWrite.value || busy.value || unconfirmed.value) return;
  if (!selectedAlbum.value || !pendingAudio.value.length) { error.value = '请选择本人专辑及音频文件。'; return; }
  const snapshot = [...pendingAudio.value];
  const result = uploadQueue.enqueue(snapshot.map(item => ({
    file: item.file, albumId: selectedAlbum.value!.id, title: item.title, intro: trackIntro.value.trim(),
    isOpen: publicTrack.value ? '1' : '0', coverUrl: selectedAlbum.value!.cover || undefined,
  })));
  const acceptedFiles = new Set(result.acceptedFiles);
  pendingAudio.value = snapshot.filter(item => !acceptedFiles.has(item.file));
  error.value = result.rejected.map(item => `${item.name}：${item.reason}`).join('\n');
  message.value = result.accepted ? `已加入 ${result.accepted} 条任务。确认任务后点击“开始上传”。` : '';
}

function startUploads() {
  if (canWrite.value && !busy.value) uploadQueue.startAll();
}

function retryUpload(id: string) {
  if (canWrite.value && !busy.value) uploadQueue.retry(id);
}

function inspectUpload(id: string) {
  if (canWrite.value && !busy.value) void uploadQueue.inspect(id);
}

function inspectUploadAlbum(id: number) {
  if (!canWrite.value || busy.value) return;
  activeWorkspace.value = 'tracks';
  if (Number(selectedAlbumId.value) === id) void loadTracks(1);
  else selectedAlbumId.value = id;
}

const hasPendingWork = computed(() => heroUploading.value || existingHeroUploading.value || busy.value === 'hero' || pendingAudio.value.length > 0 || queuedUploads.value.some(task => task.status !== 'saved'));

function beforeUnload(event: BeforeUnloadEvent) {
  if (!hasPendingWork.value) return;
  event.preventDefault();
  event.returnValue = '';
}

onBeforeRouteLeave(() => !hasPendingWork.value || window.confirm('离开将取消本页请求，文件需要重新选择。同一标签页保留可恢复的任务信息，已上传媒资不会删除。仍要离开吗？'));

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
watch(selectedAlbumId, loadAlbumHero);
watch([() => auth.profile?.id, () => auth.token], () => {
  clearTimeout(refreshTimer); uploadQueue.restore(auth.token ? auth.profile?.id : undefined); pendingAudio.value = [];
  context++; albumsVersion++; tracksVersion++; previewVersion++;
  heroVersion++; draftHero.value = { url: null, type: null }; existingHero.value = { url: null, type: null }; existingHeroLoading.value = false; heroSaveUnconfirmed.value = false;
  preview.value?.pause(); playing.value = false; previewUrl.value = ''; savedTrackId.value = null;
  ownAlbums.value = []; selectedAlbumId.value = ''; categories.value = []; savedTracks.value = [];
  albumsLoading.value = false; tracksLoading.value = false; previewLoading.value = false;
  clearCoverPreview(); coverFile.value = null; coverUrl.value = '';
  busy.value = ''; message.value = ''; error.value = ''; unconfirmed.value = ''; trackIntro.value = '';
  void initialize();
}, { immediate: true, flush: 'sync' });
window.addEventListener('beforeunload', beforeUnload);
onBeforeUnmount(() => {
  disposed = true; context++; clearTimeout(refreshTimer); uploadQueue.reset();
  window.removeEventListener('beforeunload', beforeUnload);
  preview.value?.pause(); clearCoverPreview();
});
</script>

<template>
  <div class="studio-shell">
    <header class="studio-hero">
      <div><span class="eyebrow">EVERY VOICE HAS A STORY</span><h1>创作中心</h1><p>整理你的声音，让每一次发布都从容一点。</p></div>
      <div class="studio-hero-actions"><span class="quiet-tag">{{ isDemoMode ? '离线展示' : auth.isAuthenticated ? roleLabel : '请先登录' }}</span><nav class="studio-modes" aria-label="创作工作区"><button type="button" :aria-pressed="activeWorkspace === 'tracks'" :disabled="Boolean(busy)" @click="activeWorkspace = 'tracks'">上传与管理声音</button><button type="button" :aria-pressed="activeWorkspace === 'create'" :disabled="Boolean(busy)" @click="activeWorkspace = 'create'"><AppIcon name="Plus" :size="15" />新建专辑</button></nav></div>
    </header>
    <p class="studio-summary" role="status">{{ albumsLoading ? '专辑读取中' : `${ownAlbums.length} 张已有专辑` }} · {{ activeWorkspace === 'create' ? '构建新专辑工作台' : '上传音频工作台' }} · 本页 {{ uploadSavedCount }} 项已保存任务</p>
    <p v-if="isDemoMode" class="studio-note">当前为离线展示。连接内容服务后可创建专辑、上传音频。</p>
    <p v-else-if="!auth.isAuthenticated" class="studio-note">登录后管理自己的专辑与声音。<RouterLink to="/login?redirect=/studio">前往登录或注册<AppIcon name="ArrowRight" :size="14" /></RouterLink></p>
    <Transition name="studio-banner"><p v-if="error" class="studio-alert studio-error" role="alert"><span>{{ error }}</span><button type="button" aria-label="关闭错误提示" @click="error = ''"><AppIcon name="X" :size="16" /></button></p></Transition>
    <Transition name="studio-banner"><p v-if="message" class="studio-alert studio-success" role="status"><span>{{ message }}</span><button type="button" aria-label="关闭提示" @click="message = ''"><AppIcon name="X" :size="16" /></button></p></Transition>
    <div v-if="unconfirmed" class="studio-note" role="alert"><p>{{ unconfirmed }}。请先刷新并核对列表，确认未保存后再重试，避免重复创建。</p><div class="studio-actions"><button class="secondary-button" type="button" :disabled="albumsLoading || tracksLoading" @click="refreshRecords">刷新列表</button><button class="text-link" type="button" @click="unconfirmed = ''">已核对，允许重试</button></div></div>
    <div class="studio-workspace">
      <div class="studio-main">
        <Transition name="studio-pane" mode="out-in">
          <form v-if="activeWorkspace === 'create'" key="create" class="studio-card studio-create-form" @submit.prevent="createAlbum">
            <header class="studio-card-heading"><div><span class="studio-kicker">YOUR NEXT RELEASE</span><h2>创建新专辑</h2></div><small>{{ draft.savedAt ? '浏览器草稿已保存' : '从一个想法开始' }}</small></header>
            <fieldset class="studio-fields" :disabled="!canWrite || Boolean(busy)">
              <div class="studio-identity">
                <label class="studio-field"><span>专辑封面</span><span class="studio-cover-drop" :class="{ 'is-dragging': coverDragging, 'has-preview': Boolean(coverPreview) }" @dragover.prevent="coverDragging = canWrite && !busy" @dragleave.prevent="coverDragging = false" @drop.prevent="dropFile($event, 'cover')"><input class="studio-file-input" type="file" accept="image/png,image/jpeg,image/webp,image/gif" aria-label="选择专辑封面" @change="selectFile($event, 'cover')" /><img v-if="coverPreview" :src="coverPreview" alt="待上传封面预览" /><span class="studio-cover-caption"><AppIcon name="Upload" :size="24" /><strong>{{ coverPreview ? '更换封面' : '点击或拖拽封面' }}</strong><small>建议 1:1 · 不超过 10 MB</small></span></span></label>
                <div class="studio-identity-fields"><label class="studio-field"><span>专辑名称</span><input v-model="draft.title" class="studio-input" required minlength="2" maxlength="100" placeholder="为你的声音专辑起个名字" /></label><label class="studio-field"><span>内容分类</span><select v-model="draft.category" class="studio-input" required><option disabled value="">选择实际三级分类</option><option v-for="category in categories" :key="category.id" :value="String(category.id)">{{ category.label }}</option></select></label><label class="studio-field"><span>专辑简介</span><textarea v-model="draft.intro" class="studio-input" required maxlength="2000" rows="3" placeholder="介绍这张专辑的内容与听众" /></label></div>
              </div>
              <fieldset class="studio-choice-group"><legend>收听方式</legend><div class="studio-choices"><label v-for="option in payOptions" :key="option.value" class="studio-choice" :class="{ 'is-selected': payType === option.value }"><input v-model="payType" type="radio" name="studio-pay-type" :value="option.value" /><span><strong>{{ option.label }}</strong><small>{{ option.description }}</small></span></label></div></fieldset>
              <div v-if="payType !== '0101'" class="studio-pricing"><fieldset class="studio-choice-group"><legend>计价方式</legend><div class="studio-price-modes"><label :class="{ 'is-selected': priceType === '0202' }"><input v-model="priceType" type="radio" name="studio-price-type" value="0202" /><span>整专辑购买</span></label><label :class="{ 'is-selected': priceType === '0201' }"><input v-model="priceType" type="radio" name="studio-price-type" value="0201" /><span>按集购买</span></label></div></fieldset><label class="studio-field"><span>原价（元）</span><input v-model.number="price" class="studio-input" type="number" min="0.01" max="9999.99" step="0.01" required /></label><label class="studio-field"><span>免费试听集数</span><input v-model.number="tracksForFree" class="studio-input" type="number" min="0" step="1" required /></label></div>
              <label class="studio-switch-row"><span><strong>公开专辑</strong><small>开启后允许其他听众按收听规则访问。</small></span><span class="studio-switch"><input v-model="publicAlbum" type="checkbox" aria-label="公开专辑" /><span aria-hidden="true"></span></span></label>
              <HeroMediaPicker v-model="draftHero" :disabled="!canWrite || Boolean(busy)" :cover="coverPreview" :title="draft.title" @busy="heroUploading = $event" />
              <div class="studio-actions"><button class="primary-button" type="submit" :disabled="Boolean(unconfirmed) || heroUploading">{{ busy === 'album' ? '正在创建…' : '创建专辑' }}</button><button class="secondary-button" type="button" @click="saveDraft">保存本地草稿</button></div>
            </fieldset>
            <aside class="studio-draft-preview"><span class="studio-kicker">实时卡片预览 · 未保存草稿</span><div inert><AlbumCard :album="draftAlbum" priority /></div><div class="studio-hero-preview"><MediaHeroBackdrop :url="draftHero.url" :type="draftHero.type" :cover="coverPreview" /><strong>{{ draft.title || '专辑页背景实时预览' }}</strong></div><p>只展示输入效果，不创建作品、不支持播放或收藏；定价与公开状态仍以保存后的服务端记录为准。背景上传不等于已保存；本地草稿不存背景媒体。</p></aside>
          </form>
          <div v-else key="tracks" class="studio-track-stack">
            <section v-if="selectedAlbum" class="studio-card"><h2>当前专辑背景</h2><HeroMediaPicker v-model="existingHero" :disabled="!canWrite || Boolean(busy) || existingHeroLoading || heroSaveUnconfirmed" :cover="selectedAlbum.cover" :title="selectedAlbum.title" @busy="existingHeroUploading = $event" /><div class="studio-actions"><button type="button" class="secondary-button" :disabled="!canWrite || Boolean(busy) || existingHeroLoading || existingHeroUploading || heroSaveUnconfirmed" @click="saveAlbumHero">保存专辑背景</button><button type="button" class="text-link" :disabled="Boolean(busy) || existingHeroUploading || existingHeroLoading" @click="loadAlbumHero">重新读取并核对</button></div></section>
            <form class="studio-card" @submit.prevent="queueTracks">
              <header class="studio-card-heading"><div><span class="studio-kicker">UPLOAD YOUR SOUND</span><h2>批量上传声音</h2></div><small>最多 {{ uploadQueue.maxTasks }} 条 · 最多 2 并发</small></header>
              <fieldset class="studio-fields" :disabled="!canWrite || Boolean(busy)">
                <label class="studio-field"><span>所属专辑</span><select v-model="selectedAlbumId" class="studio-input" required><option disabled value="">选择本人已有专辑</option><option v-for="album in ownAlbums" :key="album.id" :value="album.id">{{ album.title }}</option></select></label>
                <p v-if="selectedAlbum?.payType" class="studio-rule"><AccessBadge :pay-type="selectedAlbum.payType" :price-type="selectedAlbum.priceType" /><template v-if="selectedAlbum.payType !== '0101'">{{ selectedAlbum.priceType === '0201' ? '按曲购买' : '整专辑购买' }} · 原价 ¥{{ Number(selectedAlbum.price).toFixed(2) }} · 前 {{ selectedAlbum.tracksForFree || 0 }} 曲免费试听</template><template v-else>所有听众均可直接收听。</template></p>
                <label class="studio-audio-drop" :class="{ 'is-dragging': audioDragging, 'has-file': pendingAudio.length > 0 }" @dragover.prevent="audioDragging = canWrite && !busy" @dragleave.prevent="audioDragging = false" @drop.prevent="dropFile($event, 'audio')"><input class="studio-file-input" type="file" multiple accept=".mp3,.m4a,.wav,.ogg,.flac,.aac" aria-label="选择一个或多个音频文件" @change="selectFile($event, 'audio')" /><span class="studio-upload-symbol"><AppIcon :name="pendingAudio.length ? 'AudioLines' : 'Upload'" :size="25" /></span><span class="studio-file-description"><strong>{{ pendingAudio.length ? `已选择 ${pendingAudio.length} 个文件，可继续添加` : '将多个音频拖到这里，或点击选择' }}</strong><small>MP3 / M4A / WAV / OGG / FLAC / AAC · 每个文件不超过 50 MB</small></span><span class="studio-file-action">选择文件</span></label>
                <div v-if="pendingAudio.length" class="studio-pending-files" aria-label="待加入队列的文件"><div v-for="item in pendingAudio" :key="item.key" class="studio-pending-file"><label class="studio-field"><span>{{ item.file.name }} · {{ (item.file.size / 1024 / 1024).toFixed(2) }} MB</span><input v-model="item.title" class="studio-input" required maxlength="100" :aria-label="`${item.file.name} 的声音标题`" /></label><button type="button" class="icon-button" :aria-label="`移除待选文件 ${item.file.name}`" @click="pendingAudio = pendingAudio.filter(entry => entry.key !== item.key)"><AppIcon name="X" :size="16" /></button></div></div>
                <label class="studio-field"><span>本批声音简介</span><textarea v-model="trackIntro" class="studio-input" rows="2" maxlength="2000" placeholder="应用于本次加入队列的所有声音" /></label>
                <label class="studio-switch-row"><span><strong>公开声音</strong><small>仍受所属专辑公开状态与收费规则约束。</small></span><span class="studio-switch"><input v-model="publicTrack" type="checkbox" aria-label="公开声音" /><span aria-hidden="true"></span></span></label>
                <p class="studio-hint">价格和 VIP 免费规则继承所属专辑；按集购买仅解锁所购声音，整专辑购买解锁该专辑。暂不支持同一专辑内各曲独立定价。</p>
                <p class="studio-hint">加入队列会固定本批的所属专辑、封面、标题和公开状态。刷新后本标签页可恢复任务信息，文件需重选。取消不会删除云端媒资。</p>
                <div class="studio-actions"><button class="primary-button" type="submit" :disabled="!selectedAlbumId || !pendingAudio.length || Boolean(unconfirmed)"><AppIcon name="Plus" :size="16" />加入上传队列</button></div>
              </fieldset>
            </form>
            <section class="studio-card studio-track-list" :aria-busy="tracksLoading">
              <header class="studio-card-heading"><div><span class="studio-kicker">LISTEN BEFORE YOU RELEASE</span><h2>已保存的声音</h2></div><button class="text-link" type="button" :disabled="!canWrite || Boolean(busy) || tracksLoading" @click="loadTracks(tracksPage)"><AppIcon name="RotateCw" :size="14" />刷新</button></header>
              <div class="studio-preview"><div><span class="studio-preview-dot" :class="{ 'is-playing': playing }"></span><strong>{{ previewLoading ? '正在读取试听地址…' : savedTrackId ? `声音 #${savedTrackId}` : '选择一条声音试听' }}</strong><small v-if="savedTrackId">{{ playing ? '正在播放' : '已载入，点击播放试听' }}</small></div><audio v-if="previewUrl" ref="preview" :src="previewUrl" controls preload="metadata" @playing="onPreviewPlay" @pause="playing = false" @ended="playing = false" @error="error = '声音已保存，但音频暂时无法加载，请检查媒体地址和网络。'"></audio><p v-else class="studio-hint">从下方列表选择声音，载入实际音频。上传成功不代表已经试听。</p></div>
              <div v-if="tracksLoading" class="studio-skeleton-list" role="status" aria-label="正在加载声音列表"><span v-for="index in 5" :key="index" class="studio-skeleton"></span></div>
              <div v-else-if="savedTracks.length" class="studio-saved-tracks"><button v-for="(track, index) in savedTracks" :key="track.id" type="button" class="studio-track-row" :class="{ 'is-selected': savedTrackId === track.id }" :disabled="Boolean(busy) || previewLoading" :aria-pressed="savedTrackId === track.id" @click="previewTrack(track.id)"><span class="studio-track-number">{{ (tracksPage - 1) * tracksPageSize + index + 1 }}</span><strong>{{ track.title }}</strong><span class="studio-track-action"><AppIcon :name="savedTrackId === track.id && playing ? 'Volume2' : 'Play'" :size="15" />{{ savedTrackId === track.id ? '已载入' : '试听' }}</span></button></div>
              <p v-else class="studio-empty">{{ selectedAlbumId ? '这张专辑还没有已保存的声音。' : '选择一张专辑，开始整理你的声音。' }}</p>
              <PaginationControls v-if="canWrite" :page="tracksPage" :page-size="tracksPageSize" :total="tracksTotal" :disabled="tracksLoading || Boolean(busy)" label="个声音" @change="loadTracks" />
              <CanvasMediaEditor :tracks="savedTracks" :disabled="!canWrite || Boolean(busy) || tracksLoading" />
            </section>
          </div>
        </Transition>
      </div>
      <aside class="studio-library" :aria-busy="albumsLoading"><header class="studio-card-heading"><div><span class="studio-kicker">YOUR OWN LIBRARY</span><h2>我的专辑</h2></div><span class="quiet-tag">{{ ownAlbums.length }}</span></header><div v-if="albumsLoading" class="studio-skeleton-list" role="status" aria-label="正在加载专辑"><span v-for="index in 4" :key="index" class="studio-skeleton"></span></div><div v-else-if="ownAlbums.length" class="studio-library-scroll"><button v-for="album in ownAlbums" :key="album.id" type="button" class="studio-library-item" :class="{ 'is-selected': selectedAlbumId === album.id }" :aria-pressed="selectedAlbumId === album.id" :disabled="Boolean(busy)" @click="selectAlbum(album.id)"><span class="studio-library-cover"><img v-if="album.cover" :src="resolveMediaUrl(album.cover)" alt="" loading="lazy" /><AppIcon v-else name="AudioLines" :size="20" /></span><span class="studio-library-copy"><strong>{{ album.title }}</strong><small>{{ album.count }} 个声音 · {{ selectedAlbumId === album.id ? '当前选中' : '选择上传' }}</small><AccessBadge v-if="album.payType" :pay-type="album.payType" :price-type="album.priceType" /></span></button></div><p v-else class="studio-empty">{{ canWrite ? '还没有专辑，从新建专辑开始。' : '登录后读取本人真实专辑。' }}</p><footer><button class="text-link" type="button" :disabled="!canWrite || albumsLoading || Boolean(busy)" @click="refreshRecords">刷新专辑列表<AppIcon name="RotateCw" :size="14" /></button><p>普通用户管理自己的作品；管理员权限由服务端校验。不展示虚构收益或审核状态。</p></footer></aside>
    </div>
    <p v-if="uploadQueue.journalError.value" role="alert">{{ uploadQueue.journalError.value }}</p>
    <TrackUploadTasks v-if="queuedUploads.length" :tasks="queuedUploads" :active-count="uploadActiveCount" :queued-count="uploadQueuedCount" :saved-count="uploadSavedCount" :checking-id="uploadCheckingId" :disabled="!canWrite || Boolean(busy)" @attach="uploadQueue.attachFile" @start="startUploads" @retry="retryUpload" @cancel="uploadQueue.cancel" @cancel-all="uploadQueue.cancelAll" @remove="uploadQueue.remove" @rename="uploadQueue.renameQueued" @clear="uploadQueue.clearFinished" @inspect="inspectUploadAlbum" @check="inspectUpload" @choose="uploadQueue.chooseTrack" @cancel-check="uploadQueue.cancelInspection" />
  </div>
</template>

<style scoped>
.studio-hero-preview{position:relative;isolation:isolate;overflow:hidden;min-height:140px;border-radius:10px;margin-top:16px;display:flex;align-items:flex-end}.studio-hero-preview>strong{position:relative;z-index:1;padding:18px;font-size:calc(22px * var(--font-scale,1));letter-spacing:var(--heading-tracking);line-height:1.2;overflow-wrap:anywhere}
.studio-shell .studio-input:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.studio-pending-files{display:grid;gap:12px;max-height:420px;overflow-y:auto;overscroll-behavior:contain;padding:4px}.studio-pending-file{display:flex;align-items:center;gap:12px;min-width:0}.studio-pending-file>.studio-field{flex:1}.studio-pending-file .studio-field>span{overflow-wrap:anywhere}.studio-alert>span{white-space:pre-line;overflow-wrap:anywhere}
.studio-shell{--st-surface:var(--surface-elevated);--st-input:var(--input-bg);--st-border:var(--border-default);display:grid;gap:20px;min-width:0}.studio-hero{display:flex;align-items:center;justify-content:space-between;gap:24px;padding:26px 0 14px}.studio-hero h1{font-size:clamp(30px,3.3vw,44px);letter-spacing:-.04em;margin:12px 0}.studio-hero p{font-size:13px;color:var(--muted);line-height:1.8}.studio-hero-actions{display:grid;justify-items:end;gap:16px}.studio-modes{display:flex;gap:4px;padding:4px;background:var(--st-input);border:1px solid var(--st-border);border-radius:999px}.studio-modes button{display:flex;align-items:center;gap:6px;border-radius:999px;font-size:12px;padding:10px 15px;white-space:nowrap;color:var(--muted)}.studio-modes button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}.studio-note,.studio-alert{padding:14px 18px;border-radius:10px;font-size:12px;line-height:1.8;border:1px solid var(--st-border);background:var(--st-surface)}.studio-note a,.studio-shell .text-link{display:inline-flex;align-items:center;gap:6px}.studio-note a{margin-left:12px;color:var(--primary)}.studio-alert{display:flex;align-items:center;justify-content:space-between;gap:16px}.studio-alert button{display:grid;place-items:center;flex-shrink:0}.studio-error{background:var(--error-bg,#3d2024);color:var(--error-text,#ffb4b4)}.studio-success{background:var(--success-bg,#173a24);color:var(--success-text,#b7f7cc)}
.studio-workspace{display:grid;grid-template-columns:minmax(0,1fr) 300px;gap:22px;align-items:start}.studio-main,.studio-track-stack{display:grid;gap:22px;min-width:0}.studio-card,.studio-library{padding:24px;border-radius:14px;background:var(--st-surface);border:1px solid var(--border-subtle)}.studio-card-heading{display:flex;align-items:center;justify-content:space-between;gap:16px;margin-bottom:22px;padding-bottom:18px;border-bottom:1px solid var(--border-subtle)}.studio-kicker{display:block;font-size:9px;letter-spacing:.13em;color:var(--subdued);margin-bottom:8px}.studio-card h2,.studio-library h2{font-size:21px;letter-spacing:-.03em}.studio-card-heading small{font-size:11px;color:var(--muted)}.studio-shell fieldset{padding:0;margin:0;border:0;min-width:0}.studio-fields{display:grid;gap:22px}.studio-field,.studio-identity-fields{display:grid;gap:9px;min-width:0}.studio-field>span:first-child,.studio-choice-group legend{font-size:12px;font-weight:600;color:var(--muted)}.studio-input{width:100%;min-height:44px;padding:11px 13px;border:1px solid var(--st-border);border-radius:8px;background:var(--st-input);color:var(--text);font:inherit;font-size:13px}.studio-input:hover:not(:disabled){border-color:var(--border-strong)}.studio-input:focus{border-color:var(--primary);outline:2px solid var(--accent-soft);outline-offset:2px}.studio-input::placeholder{color:var(--subdued)}textarea.studio-input{resize:vertical;line-height:1.7}.studio-identity{display:grid;grid-template-columns:168px minmax(0,1fr);gap:22px;align-items:start}.studio-identity-fields{gap:16px}.studio-cover-drop{position:relative;display:grid;place-items:center;width:168px;aspect-ratio:1;overflow:hidden;border-radius:12px;border:1px dashed var(--border-strong);background:var(--st-input);cursor:pointer}.studio-cover-drop>img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover}.studio-cover-caption{position:relative;display:grid;justify-items:center;gap:9px;padding:14px;text-align:center;color:var(--muted);font-size:12px}.studio-cover-caption small{font-size:10px}.studio-cover-drop.has-preview .studio-cover-caption{opacity:0;background:#000a;align-content:center;width:100%;height:100%;color:#fff;transition:opacity .15s}.studio-cover-drop.has-preview:hover .studio-cover-caption,.studio-cover-drop.has-preview:focus-within .studio-cover-caption{opacity:1}.studio-file-input,.studio-choice input,.studio-price-modes input{position:absolute;width:1px;height:1px;padding:0;opacity:0;overflow:hidden}.studio-cover-drop:focus-within,.studio-audio-drop:focus-within,.studio-choice:focus-within,.studio-price-modes label:focus-within{outline:2px solid var(--focus-ring);outline-offset:3px}.studio-cover-drop.is-dragging,.studio-audio-drop.is-dragging{border-color:var(--primary);background:var(--accent-soft)}
.studio-choice-group legend{margin-bottom:10px}.studio-choices{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px}.studio-choice{position:relative;padding:14px;border:1px solid var(--st-border);border-radius:9px;background:var(--st-input);cursor:pointer;min-width:0}.studio-choice span{display:grid;gap:7px}.studio-choice strong{font-size:13px}.studio-choice small{font-size:11px;color:var(--muted);line-height:1.6}.studio-choice.is-selected{background:var(--accent-soft);border-color:var(--primary)}.studio-pricing{display:grid;grid-template-columns:1.4fr 1fr 1fr;gap:14px;padding:16px;border-radius:10px;background:var(--st-input)}.studio-price-modes{display:flex;padding:3px;background:var(--st-surface);border:1px solid var(--st-border);border-radius:8px;min-height:44px}.studio-price-modes label{position:relative;flex:1;display:grid;place-items:center;font-size:11px;border-radius:6px;cursor:pointer;color:var(--muted)}.studio-price-modes .is-selected{background:var(--raised);color:var(--text)}.studio-switch-row{display:flex;align-items:center;justify-content:space-between;gap:16px;padding:14px;border-radius:9px;background:var(--st-input);cursor:pointer}.studio-switch-row>span:first-child{display:grid;gap:6px}.studio-switch-row strong{font-size:12px}.studio-switch-row small{font-size:11px;color:var(--muted);line-height:1.6}.studio-switch{position:relative;width:42px;height:24px;flex-shrink:0}.studio-switch input{position:absolute;inset:0;width:100%;height:100%;margin:0;opacity:0;cursor:pointer;z-index:1}.studio-switch>span{display:block;position:absolute;inset:0;border-radius:999px;background:var(--border-strong);transition:background-color var(--motion-hover) var(--ease-standard)}.studio-switch>span:after{content:'';position:absolute;left:2px;top:2px;width:20px;height:20px;border-radius:50%;background:#fff;transition:transform var(--motion-hover) var(--ease-standard)}.studio-switch input:checked+span{background:var(--primary)}.studio-switch input:checked+span:after{transform:translateX(18px)}.studio-switch input:focus-visible+span{outline:2px solid var(--focus-ring);outline-offset:3px}.studio-actions{display:flex;align-items:center;flex-wrap:wrap;gap:12px}.studio-note .studio-actions{margin-top:12px}.studio-shell fieldset:disabled{opacity:.55}.studio-shell input:disabled,.studio-shell button:disabled{cursor:not-allowed}.studio-shell button:disabled{opacity:.5}
.studio-rule{display:flex;align-items:center;flex-wrap:wrap;gap:10px;font-size:11px;color:var(--muted);line-height:1.8}.studio-audio-drop{position:relative;display:flex;align-items:center;gap:14px;padding:20px;border:1px dashed var(--border-strong);border-radius:11px;background:var(--st-input);cursor:pointer;min-width:0}.studio-upload-symbol{display:grid;place-items:center;width:44px;height:44px;border-radius:10px;background:var(--accent-soft);color:var(--primary);flex-shrink:0}.studio-file-description{display:grid;gap:6px;flex:1;min-width:0}.studio-file-description strong{font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.studio-file-description small{font-size:11px;line-height:1.7;color:var(--muted)}.studio-file-action{padding:8px 12px;border-radius:999px;background:var(--raised);font-size:11px;white-space:nowrap}.studio-audio-drop.has-file{border-color:var(--accent-line)}.studio-hint,.studio-empty{font-size:12px;line-height:1.8;color:var(--muted)}.studio-empty{padding:16px 0}.studio-preview{padding:16px;border-radius:10px;background:var(--st-input);margin-bottom:18px}.studio-preview>div{display:flex;align-items:center;gap:8px;margin-bottom:12px}.studio-preview strong{font-size:12px}.studio-preview small{margin-left:auto;font-size:10px;color:var(--muted)}.studio-preview audio{width:100%;height:38px}.studio-preview-dot{width:6px;height:6px;flex-shrink:0;border-radius:50%;background:var(--muted)}.studio-preview-dot.is-playing{background:var(--primary)}.studio-saved-tracks{display:grid;gap:4px}.studio-track-row{display:grid;grid-template-columns:28px minmax(0,1fr) auto;gap:12px;align-items:center;text-align:left;padding:12px 10px;border-radius:8px}.studio-track-row:hover{background:var(--raised)}.studio-track-row.is-selected{background:var(--accent-soft);color:var(--primary)}.studio-track-number{font-size:11px;font-variant-numeric:tabular-nums;color:var(--muted)}.studio-track-row strong{font-size:12px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.studio-track-action{display:inline-flex;align-items:center;gap:5px;font-size:10px;color:var(--muted)}.studio-track-list :deep(.pagination-controls){margin:18px 0 0}
.studio-library{position:sticky;top:90px;max-height:calc(100dvh - var(--player, 88px) - 110px);display:flex;flex-direction:column;min-height:0}.studio-library .studio-card-heading{flex-shrink:0}.studio-library-scroll{overflow-y:auto;min-height:0;overscroll-behavior:contain;display:grid;gap:6px;padding-right:3px}.studio-library-item{display:flex;align-items:center;gap:12px;width:100%;padding:12px 8px;text-align:left;border:1px solid transparent;border-radius:9px;min-width:0}.studio-library-item:hover{background:var(--raised)}.studio-library-item.is-selected{background:var(--accent-soft);border-color:var(--accent-line)}.studio-library-cover{width:44px;height:44px;flex-shrink:0;border-radius:6px;display:grid;place-items:center;overflow:hidden;background:var(--raised);color:var(--muted)}.studio-library-cover img{width:100%;height:100%;object-fit:cover}.studio-library-copy{display:grid;gap:6px;min-width:0}.studio-library-copy strong{font-size:12px;line-height:1.5;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;overflow-wrap:anywhere}.studio-library-copy small{font-size:10px;color:var(--muted)}.studio-library-copy :deep(.access-badge){font-size:9px}.studio-library footer{margin-top:20px;padding-top:16px;border-top:1px solid var(--border-subtle);flex-shrink:0}.studio-library footer p{font-size:10px;line-height:1.8;color:var(--subdued);margin-top:12px}.studio-library footer button{font-size:11px;color:var(--muted)}.studio-skeleton-list{display:grid;gap:10px}.studio-skeleton{position:relative;display:block;height:46px;border-radius:8px;background:var(--st-input);overflow:hidden}.studio-skeleton:after{content:'';position:absolute;inset:0;background:linear-gradient(90deg,transparent,rgba(255,255,255,.06),transparent);transform:translate3d(-100%,0,0);animation:studio-shimmer 1.4s var(--ease-standard) infinite}.studio-pane-enter-active,.studio-pane-leave-active{transition:opacity var(--motion-hover) var(--ease-standard),transform var(--motion-hover) var(--ease-standard)}.studio-pane-enter-from{opacity:0;transform:translate3d(0,6px,0)}.studio-pane-leave-to{opacity:0;transform:translate3d(0,-4px,0)}.studio-banner-enter-active,.studio-banner-leave-active{transition:opacity var(--motion-hover) var(--ease-standard)}.studio-banner-enter-from,.studio-banner-leave-to{opacity:0}@keyframes studio-shimmer{to{transform:translate3d(100%,0,0)}}
@media(max-width:1100px){.studio-workspace{grid-template-columns:minmax(0,1fr) 260px}.studio-card,.studio-library{padding:20px}.studio-pricing{grid-template-columns:1fr 1fr}.studio-pricing>.studio-choice-group{grid-column:1/-1}.studio-identity{grid-template-columns:140px minmax(0,1fr);gap:18px}.studio-cover-drop{width:140px}}@media(max-width:960px){.studio-workspace{grid-template-columns:1fr}.studio-library{position:static;max-height:none}.studio-library-scroll{max-height:340px}.studio-hero{align-items:flex-start;flex-direction:column}.studio-hero-actions{width:100%;justify-items:start}.studio-identity{grid-template-columns:168px minmax(0,1fr)}.studio-cover-drop{width:168px}}@media(max-width:600px){.studio-card,.studio-library{padding:18px 16px}.studio-hero{padding-top:12px}.studio-modes{width:100%}.studio-modes button{justify-content:center;flex:1;padding:10px}.studio-identity,.studio-choices{grid-template-columns:1fr}.studio-cover-drop{width:156px}.studio-audio-drop{padding:16px;flex-wrap:wrap}.studio-file-action{margin-left:58px}.studio-card-heading{gap:8px}.studio-card-heading small{font-size:10px}.studio-preview small{display:none}.studio-track-action{font-size:0}.studio-input{font-size:16px}.studio-pricing{padding:12px;gap:12px}}@media(prefers-reduced-motion:reduce){.studio-shell *{animation:none;transition:none;scroll-behavior:auto}}
.studio-summary{color:var(--muted);font-size:12px;font-variant-numeric:tabular-nums;margin:0 0 20px}.studio-draft-preview{margin-top:24px;padding:18px;border:1px solid var(--border-subtle);border-radius:8px;background:var(--surface-base);align-self:start;min-width:0}.studio-draft-preview>p{font-size:12px;color:var(--muted);line-height:var(--body-leading,1.65);margin-top:14px}.studio-draft-preview :deep(.art-save),.studio-draft-preview :deep(.cover-play){display:none}.studio-audio-drop.is-dragging{border-color:var(--primary);background:var(--accent-soft);transform:scale(1.01)}.studio-audio-drop{transition:transform var(--dur-fast),background-color var(--dur-fast),border-color var(--dur-fast)}@container main-canvas (min-width:760px){.studio-workspace:has(.studio-create-form){grid-template-columns:minmax(0,1fr)}.studio-create-form{display:grid;grid-template-columns:minmax(0,1fr) minmax(180px,240px);gap:24px}.studio-create-form>.studio-card-heading{grid-column:1/-1;margin-bottom:0}.studio-draft-preview{margin-top:0;position:sticky;top:16px}}@media(min-width:721px){.studio-kicker,.studio-library-copy small,.studio-library footer p,.studio-card-heading small,.studio-field>span,.studio-choice small{font-size:12px}}@media(prefers-reduced-motion:reduce){.studio-audio-drop.is-dragging{transform:none}}
</style>
