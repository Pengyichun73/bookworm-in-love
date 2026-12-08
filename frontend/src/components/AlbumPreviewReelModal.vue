<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { albumsService } from '../api';
import { transcriptsService } from '../api/transcripts';
import type { TranscriptCue } from '../api/transcripts';
import { usePreviewReelStore, type PreviewEntry } from '../stores/previewReel';
import { usePlayerStore } from '../stores/player';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { usePlaylistsStore } from '../stores/playlists';
import { useAlbumPalette } from '../composables/useAlbumPalette';
import { useOverlay } from '../composables/useOverlay';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';
import SearchSuggestionArtwork from './SearchSuggestionArtwork.vue';
import PlayingIndicator from './PlayingIndicator.vue';

const reel = usePreviewReelStore();
const player = usePlayerStore();
const auth = useAuthStore();
const library = useLibraryStore();
const shelves = usePlaylistsStore();
const route = useRoute(); const router = useRouter();
const panel = ref<HTMLElement>(); const viewport = ref<HTMLElement>();
const items = ref<PreviewEntry[]>([]); const index = ref(0);
const loading = ref(false); const playing = ref(false); const muted = ref(false);
const error = ref(''); const locked = ref(false); const position = ref(0); const duration = ref(0);
const start = ref(0); const end = ref(30); const verified = ref(false); const caption = ref('');
const cues = ref<TranscriptCue[]>([]);
const failedCovers = ref(new Set<string>());
const page = ref(0); const pages = ref(0); const total = ref(0); const loadingMore = ref(false);
const offset = ref(0); const dragging = ref(false); const stride = ref(296);
const current = computed(() => items.value[index.value]);
const palette = useAlbumPalette(() => current.value?.album.id, () => current.value?.album.cover);
const near = computed(() => items.value.map((entry, order) => ({ entry, order })).filter(item => Math.abs(item.order - index.value) <= 2));
const progress = computed(() => end.value > start.value ? Math.max(0, Math.min(1, (position.value - start.value) / (end.value - start.value))) : 0);
const overlay = useOverlay({ open: () => reel.open, close: reel.close, panel: () => panel.value, modal: true, dismissOutside: true });
let audio: HTMLAudioElement | undefined;
let controller: AbortController | undefined;
let sourceVersion = 0;
let stopDrag: (() => void) | undefined;
let observer: ResizeObserver | undefined;
let wheelAt = 0;
let loaded = false;
let initializing = false;
let autoPlay = true;
function disposeAudio() { if (audio) { audio.pause(); audio.removeAttribute('src'); audio.load(); audio = undefined; } playing.value = false; loaded = false; }
function clean() { sourceVersion++; controller?.abort(); controller = undefined; disposeAudio(); stopDrag?.(); observer?.disconnect(); offset.value = 0; }
async function loadPage() {
  if (!reel.album || loadingMore.value || page.value && page.value >= pages.value) return;
  const generation = reel.version; const album = reel.album;
  loadingMore.value = true;
  try {
    const response = await albumsService.getAlbumTrackList({ albumId: Number(album.id), page: page.value + 1, limit: 20 });
    if (!reel.open || generation !== reel.version) return;
    const data = response.data;
    const known = new Set(items.value.map(item => String(item.chapter.id)));
    items.value.push(...data.records.filter(item => !known.has(String(item.trackId))).map(item => ({ album, chapter: { id: item.trackId, title: item.trackTitle, duration: item.mediaDuration, locked: item.playable === undefined ? item.isShowPaidMark : !item.playable, accessLabel: item.accessLabel, previewStartSec: item.previewStartSec, previewEndSec: item.previewEndSec, previewSource: item.previewSource } })));
    page.value = data.current; pages.value = data.pages; total.value = data.total;
  } catch (failure) { if (generation === reel.version) error.value = failure instanceof Error ? failure.message : '目录暂时无法读取。'; }
  finally { if (generation === reel.version) loadingMore.value = false; }
}
async function play() {
  if (!audio || !loaded || locked.value || !reel.open) return;
  if (player.playing) await player.toggle();
  error.value = '';
  try { await audio.play(); }
  catch { error.value = '预览尚未播放，请点击播放；也可到声音详情核对播放资格。'; }
}
function toggle() { if (playing.value) audio?.pause(); else void play(); }
function setMuted() { muted.value = !muted.value; if (audio) audio.muted = muted.value; }
async function selectSource() {
  const generation = ++sourceVersion; controller?.abort(); disposeAudio();
  error.value = ''; locked.value = false; caption.value = ''; cues.value = []; position.value = 0; duration.value = 0; start.value = 0; end.value = 30; loading.value = false; verified.value = false; autoPlay = true;
  const entry = current.value;
  if (!reel.open || !entry) return;
  if (entry.album.demo) { error.value = '界面示例未提供可预览的真实音频。'; return; }
  const request = new AbortController(); controller = request; loading.value = true;
  const session = { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined };
  try {
    const detail = (await albumsService.getTrackDetail(Number(entry.chapter.id), { signal: request.signal, session })).data;
    if (generation !== sourceVersion || !reel.open) return;
    entry.chapter = { ...entry.chapter, title: detail.trackTitle, duration: detail.mediaDuration || entry.chapter.duration, locked: !detail.playable, accessLabel: detail.accessLabel };
    entry.intro = detail.trackIntro || detail.albumIntro || '';
    if (!detail.playable) { locked.value = true; error.value = detail.accessLabel || '此声音尚未解锁，预览不会绕过播放权限。'; return; }
    const playback = (await albumsService.getPlayback(Number(entry.chapter.id), request.signal, session)).data;
    if (generation !== sourceVersion || !reel.open) return;
    duration.value = Number(playback.mediaDuration || detail.mediaDuration || entry.chapter.duration);
    if (!Number.isFinite(duration.value) || duration.value <= 0) throw new Error('音频时长尚未确认，暂不启动预览。');
    const marker = detail.previewStartSec ?? entry.chapter.previewStartSec;
    const markerEnd = detail.previewEndSec ?? entry.chapter.previewEndSec;
    const source = detail.previewSource ?? entry.chapter.previewSource;
    verified.value = typeof marker === 'number' && Number.isFinite(marker) && marker >= 0 && marker < duration.value && Boolean(source?.trim()) && (markerEnd == null || Number.isFinite(markerEnd) && markerEnd > marker);
    start.value = verified.value ? marker! : 0;
    end.value = verified.value && typeof markerEnd === 'number' ? Math.min(markerEnd, duration.value, start.value + 30) : Math.min(duration.value, start.value + 30);
    const media = new Audio(); audio = media; media.preload = 'metadata'; media.volume = player.volume; media.muted = muted.value;
    media.addEventListener('loadedmetadata', () => { if (generation !== sourceVersion) return; if (Number.isFinite(media.duration) && media.duration > 0) end.value = Math.min(end.value, media.duration); if (end.value <= start.value) { error.value = '标记超出实际时长，请在声音详情核对。'; loading.value = false; return; } media.currentTime = start.value; loaded = true; position.value = start.value; loading.value = false; if (autoPlay && !document.hidden) void play(); });
    media.addEventListener('play', () => { if (generation === sourceVersion) playing.value = true; });
    media.addEventListener('pause', () => { if (generation === sourceVersion) playing.value = false; });
    media.addEventListener('timeupdate', () => { if (generation !== sourceVersion) return; position.value = media.currentTime; caption.value = cues.value.find(cue => cue.startMs <= media.currentTime * 1000 && cue.endMs > media.currentTime * 1000)?.text || ''; if (loaded && media.currentTime >= end.value) media.currentTime = start.value; });
    media.addEventListener('ended', () => { if (generation === sourceVersion && loaded && reel.open) { media.currentTime = start.value; void play(); } });
    media.addEventListener('error', () => { if (generation === sourceVersion) { error.value = '预览音频暂时无法加载，未替换为其他声音。'; loading.value = false; playing.value = false; } });
    media.src = playback.mediaUrl;
    void transcriptsService.published(Number(entry.chapter.id), request.signal).then(response => {
      if (generation !== sourceVersion || response.data.available === false) return;
      cues.value = response.data.cues || [];
    }).catch(() => {});
  } catch (failure) { if (generation === sourceVersion && !request.signal.aborted) error.value = failure instanceof Error ? failure.message : '预览暂时无法读取。'; }
  finally { if (generation === sourceVersion && !audio) loading.value = false; }
}
async function step(direction: number) {
  stopDrag?.(); offset.value = 0;
  if (direction > 0 && index.value === items.value.length - 1 && page.value < pages.value) await loadPage();
  index.value = Math.max(0, Math.min(items.value.length - 1, index.value + direction));
}
function wheel(event: WheelEvent) { if (Math.abs(event.deltaY) < 8 || performance.now() - wheelAt < 300) return; wheelAt = performance.now(); void step(event.deltaY > 0 ? 1 : -1); }
function drag(event: PointerEvent) {
  if (event.button !== 0 || !viewport.value || (event.target as HTMLElement).closest('button,a')) return;
  event.preventDefault(); stopDrag?.();
  const handle = event.currentTarget as HTMLElement; handle.setPointerCapture(event.pointerId); dragging.value = true;
  const initialY = event.clientY; let lastY = initialY; let lastTime = performance.now(); let velocity = 0; let frame = 0; let pending = 0;
  const paint = () => { frame = 0; const edge = index.value === 0 && pending > 0 || index.value === items.value.length - 1 && page.value >= pages.value && pending < 0; offset.value = edge ? pending * .28 : pending; };
  const move = (next: PointerEvent) => { if (next.pointerId !== event.pointerId) return; const now = performance.now(); velocity = (next.clientY - lastY) / Math.max(1, now - lastTime); lastY = next.clientY; lastTime = now; pending = Math.max(-stride.value, Math.min(stride.value, next.clientY - initialY)); if (!frame) frame = requestAnimationFrame(paint); };
  const finish = (next?: PointerEvent) => {
    if (next && next.pointerId !== event.pointerId) return;
    cancelAnimationFrame(frame); paint(); dragging.value = false; stopDrag = undefined;
    handle.removeEventListener('pointermove', move); handle.removeEventListener('pointerup', finish); handle.removeEventListener('pointercancel', cancel); handle.removeEventListener('lostpointercapture', cancel); window.removeEventListener('blur', cancel);
    if (handle.hasPointerCapture(event.pointerId)) handle.releasePointerCapture(event.pointerId);
    const change = next?.type === 'pointerup' && (Math.abs(offset.value) > stride.value * .2 || performance.now() - lastTime < 100 && Math.abs(velocity) > .45);
    const direction = (Math.abs(offset.value) > stride.value * .2 ? offset.value : velocity) < 0 ? 1 : -1;
    offset.value = 0; if (change) void step(direction);
  };
  const cancel = () => finish(); stopDrag = cancel;
  handle.addEventListener('pointermove', move); handle.addEventListener('pointerup', finish); handle.addEventListener('pointercancel', cancel); handle.addEventListener('lostpointercapture', cancel); window.addEventListener('blur', cancel);
}
function cardStyle(order: number) {
  const distance = Math.min(1, Math.abs((order - index.value) * stride.value + offset.value) / stride.value);
  return { transform: `translate3d(0,${(order - index.value) * stride.value + offset.value}px,0) scale(${1 - distance * .1})`, opacity: 1 - distance * .62 };
}
function details() { if (current.value) { const id = current.value.chapter.id; reel.close(); void router.push(`/track/${encodeURIComponent(String(id))}`); } }
async function share() { if (!current.value) return; try { await navigator.clipboard.writeText(new URL(`/track/${encodeURIComponent(String(current.value.chapter.id))}`, location.origin).href); library.notify('声音链接已复制'); } catch { library.notify('未能复制链接，请从声音详情复制。'); } }
function collect() { if (current.value) { audio?.pause(); shelves.choose(current.value.album, current.value.chapter); } }
watch(() => reel.version, async () => {
  const revision = reel.version;
  clean(); if (!reel.open) return;
  initializing = true;
  items.value = reel.entries.slice(); index.value = 0; page.value = 0; pages.value = 0; total.value = items.value.length; error.value = ''; loadingMore.value = false;
  if (player.playing) void player.toggle();
  if (reel.album) await loadPage();
  if (!reel.open || revision !== reel.version) return;
  await nextTick();
  if (viewport.value) { observer = new ResizeObserver(() => { stride.value = Math.min(336, Math.max(220, (viewport.value?.clientHeight || 440) * .68)); }); observer.observe(viewport.value); }
  initializing = false; void selectSource();
}, { flush: 'post' });
watch(index, () => { if (reel.open && !initializing) void selectSource(); });
watch(() => player.playing, value => { if (value && reel.open) { autoPlay = false; audio?.pause(); } });
watch(() => route.fullPath, reel.close);
watch([() => auth.sessionRevision, () => auth.profile?.id], reel.close);
function visibility() { if (document.hidden) { autoPlay = false; audio?.pause(); } }
document.addEventListener('visibilitychange', visibility);
onBeforeUnmount(() => { clean(); document.removeEventListener('visibilitychange', visibility); });
</script>
<template><Teleport to="body"><Transition name="reel-modal"><div v-if="reel.open" class="reel-backdrop" :style="overlay.style.value" @click.self="overlay.close()"><section ref="panel" class="album-preview-reel" :style="{ '--reel-accent': palette.accent }" role="dialog" aria-modal="true" aria-labelledby="reel-title" tabindex="-1" @keydown.up.prevent="step(-1)" @keydown.down.prevent="step(1)">
  <header><div><span class="eyebrow">SCROLL TO DISCOVER</span><strong id="reel-title">{{ reel.title }}</strong></div><button class="icon-button" :aria-label="muted ? '恢复预览声音' : '静音预览'" @click="setMuted"><AppIcon :name="muted ? 'VolumeX' : 'Volume2'" /></button><PlayingIndicator v-if="playing" /><button class="icon-button" aria-label="关闭曲目预览" @click="overlay.close()"><AppIcon name="X" /></button></header>
  <div class="reel-layout"><section class="reel-copy"><span class="reel-preview-badge">{{ verified ? '副歌预览（已核对）' : '片头预览（默认起点兜底）' }}</span><h2>{{ current?.chapter.title || (loadingMore ? '正在读取曲目…' : '暂无可预览曲目') }}</h2><p>{{ current?.album.creator }}</p><div class="reel-mini"><SearchSuggestionArtwork :cover="current?.album.cover" /><div><time>{{ formatTime(start) }} – {{ formatTime(end) }}</time><span class="reel-progress"><i :style="{ transform: `scaleX(${progress})` }"></i></span></div></div><p class="reel-note">独立片段循环，不记录为主播放器收听进度；手动切换下一曲。</p><div class="reel-tags"><span v-if="current?.album.category">{{ current.album.category }}</span><span>{{ locked ? '需先解锁' : loading ? '资格核对中' : '以服务端播放资格为准' }}</span></div><p v-if="error" class="reel-error" role="status">{{ error }}</p><button v-if="locked" class="secondary-button" @click="details">查看声音与解锁方式</button><button v-else class="reel-play" :disabled="loading || !current || Boolean(error && !loaded)" @click="toggle"><AppIcon :name="loading ? 'LoaderCircle' : playing ? 'Pause' : 'Play'" :size="22" />{{ playing ? '暂停预览' : '播放片段' }}</button></section>
  <div ref="viewport" class="reel-waterfall" :class="{ dragging }" role="region" aria-label="上下拖动、滚轮或方向键切换曲目" tabindex="0" @pointerdown="drag" @wheel.prevent="wheel"><div class="reel-waterfall-track"><article v-for="item in near" :key="`${item.entry.album.id}-${item.entry.chapter.id}`" class="reel-card" :class="{ current: item.order === index }" :style="cardStyle(item.order)"><button v-if="item.order !== index" class="reel-card-select" :aria-label="`预览${item.entry.chapter.title}`" @click="index = item.order"></button><img v-if="item.entry.album.cover && !failedCovers.has(item.entry.album.cover)" :src="item.entry.album.cover" alt="" draggable="false" decoding="async" @error="failedCovers.add(item.entry.album.cover)" /><AppIcon v-else name="AudioLines" :size="64" /><div><strong>{{ item.entry.chapter.title }}</strong><p>{{ item.order === index ? caption || item.entry.intro || '未取得可用字幕，按真实曲目资料展示。' : item.entry.album.creator }}</p></div></article></div></div>
  <aside class="reel-actions"><div><button class="icon-button" aria-label="查看声音详情" title="查看详情" :disabled="!current" @click="details"><AppIcon name="MoreHorizontal" /></button><button class="icon-button" aria-label="复制声音链接" title="复制分享" :disabled="!current" @click="share"><AppIcon name="ArrowUpRight" /></button><button class="icon-button" aria-label="加入当前播放队列" title="沿用当前队列规则添加" :disabled="!current || locked || loading" @click="current && player.enqueue(current.album, current.chapter)"><AppIcon name="ListMusic" /></button><button class="icon-button" aria-label="收录到书架" title="收录到书架" :disabled="!current" @click="collect"><AppIcon name="Plus" /></button></div><nav aria-label="手动切换预览"><button class="icon-button" aria-label="上一曲预览" :disabled="index <= 0" @click="step(-1)"><AppIcon name="ChevronDown" class="reel-up" /></button><small>{{ items.length ? index + 1 : 0 }} / {{ total || items.length }}</small><button class="icon-button" aria-label="下一曲预览" :disabled="loadingMore || index >= items.length - 1 && page >= pages" @click="step(1)"><AppIcon name="ChevronDown" /></button></nav></aside></div>
  <footer><span>{{ items.length }} 项已加载<template v-if="pages > page"> · 切至末尾可继续读取</template></span><span>无真实时间标记不宣称“副歌” · 不绕过付费校验</span></footer>
</section></div></Transition></Teleport></template>
<style scoped>
.reel-backdrop{position:fixed;inset:0;background:var(--scrim);display:grid;place-items:center;padding:18px}.album-preview-reel{width:min(1040px,calc(100vw - 32px));height:min(650px,calc(100dvh - 36px));display:flex;flex-direction:column;overflow:hidden;isolation:isolate;border-radius:16px;background:radial-gradient(ellipse at 45% 30%,color-mix(in srgb,var(--reel-accent) 45%,#121212),#121212 72%);color:var(--text);outline:none}.album-preview-reel>header{display:flex;align-items:center;gap:14px;padding:20px 24px;flex-shrink:0}.album-preview-reel>header>div{flex:1;min-width:0}.album-preview-reel>header strong{display:block;margin-top:7px;font-size:14px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.album-preview-reel .eyebrow{font-size:12px}.reel-layout{display:grid;grid-template-columns:minmax(200px,1fr) minmax(220px,1.1fr) 60px;gap:24px;flex:1;min-height:0;padding:0 24px}.reel-copy{align-self:center;min-width:0;max-height:100%;overflow:auto;padding-block:12px}.reel-copy h2{font-size:calc(clamp(26px,3vw,44px) * var(--font-scale,1));line-height:1.2;letter-spacing:var(--heading-tracking,-.03em);overflow-wrap:anywhere;margin:18px 0 14px}.reel-copy>p{font-size:14px;line-height:var(--body-leading,1.65);color:var(--muted)}.reel-preview-badge,.reel-tags span{font-size:12px;padding:6px 10px;border-radius:999px;background:#ffffff0c;display:inline-block}.reel-mini{display:flex;align-items:center;gap:12px;margin:28px 0 14px}.reel-mini>div{flex:1;min-width:0}.reel-mini time{font-size:12px;font-variant-numeric:tabular-nums}.reel-progress{display:block;height:3px;overflow:hidden;background:#ffffff20;border-radius:3px;margin-top:12px}.reel-progress i{display:block;height:100%;background:var(--primary);transform-origin:left}.reel-copy .reel-note{font-size:12px}.reel-tags{display:flex;gap:6px;flex-wrap:wrap;margin:20px 0}.reel-copy .reel-error{color:var(--warning);font-size:12px;margin-block:12px}.reel-play{display:inline-flex;align-items:center;gap:8px;background:var(--selected-bg);color:var(--selected-text);padding:12px 18px;border-radius:999px;font-weight:700}.reel-waterfall{position:relative;min-height:0;overflow:hidden;touch-action:none;cursor:grab;mask-image:linear-gradient(transparent,#000 10%,#000 90%,transparent);user-select:none}.reel-waterfall.dragging{cursor:grabbing}.reel-waterfall-track{position:absolute;top:50%;left:0;right:0;height:0}.reel-card{position:absolute;left:4px;right:4px;top:-140px;height:280px;border-radius:12px;overflow:hidden;background:var(--surface-elevated);transform-origin:center;transition:transform 360ms cubic-bezier(.22,1,.36,1),opacity 360ms cubic-bezier(.22,1,.36,1);will-change:transform;display:grid;place-items:center}.dragging .reel-card{transition:none}.reel-card>img{width:100%;height:100%;object-fit:cover;pointer-events:none}.reel-card>div{position:absolute;inset:auto 0 0;padding:40px 20px 20px;background:linear-gradient(transparent,#000d);pointer-events:none}.reel-card strong{font-size:16px;display:block}.reel-card p{font-size:13px;line-height:1.7;margin-top:8px;display:-webkit-box;-webkit-line-clamp:3;-webkit-box-orient:vertical;overflow:hidden;white-space:pre-line}.reel-card-select{position:absolute;inset:0;z-index:2}.reel-actions{display:flex;flex-direction:column;justify-content:space-between;padding:36px 0 10px}.reel-actions>div,.reel-actions nav{display:flex;flex-direction:column;align-items:center;gap:12px}.reel-actions button{width:42px;height:42px;background:#ffffff09;border:1px solid #ffffff12;border-radius:50%;color:var(--text)}.reel-actions small{font-size:12px;font-variant-numeric:tabular-nums;color:var(--muted)}.reel-up{transform:rotate(180deg)}.album-preview-reel footer{display:flex;justify-content:space-between;gap:12px;padding:16px 24px;font-size:12px;color:var(--muted);flex-shrink:0}.album-preview-reel button:disabled{opacity:.35;cursor:not-allowed}.album-preview-reel :is(button,a,[tabindex]):focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}.reel-modal-enter-active,.reel-modal-leave-active{transition:opacity var(--dur-base)}.reel-modal-enter-active .album-preview-reel,.reel-modal-leave-active .album-preview-reel{transition:transform var(--dur-base) var(--ease-spotify)}.reel-modal-enter-from,.reel-modal-leave-to{opacity:0}.reel-modal-enter-from .album-preview-reel,.reel-modal-leave-to .album-preview-reel{transform:translateY(12px)}@media(max-width:720px){.album-preview-reel{width:100%;height:calc(100dvh - 28px)}.reel-layout{grid-template-columns:minmax(0,1fr) 46px;gap:12px;padding:0 16px;overflow:auto}.reel-copy{grid-column:1/-1;max-height:200px}.reel-waterfall{height:340px;min-height:340px}.reel-actions{height:340px}.reel-copy h2{font-size:26px}.reel-mini{margin:14px 0}.reel-tags{margin:10px 0}.album-preview-reel footer{flex-wrap:wrap;font-size:12px}.reel-card{height:250px;top:-125px}}@media(prefers-reduced-motion:reduce){.reel-card,.reel-modal-enter-active,.reel-modal-leave-active,.reel-modal-enter-active .album-preview-reel,.reel-modal-leave-active .album-preview-reel{transition:none}}
</style>
