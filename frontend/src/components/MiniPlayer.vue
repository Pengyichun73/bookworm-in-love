<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { useMiniPlayer } from '../composables/useMiniPlayer';
import { usePlayerStore } from '../stores/player';
import { usePlaylistsStore } from '../stores/playlists';
import { usePictureInPictureStore } from '../stores/pictureInPicture';
import { useImageReveal } from '../composables/useImageReveal';
import { formatTime } from '../utils/storage';
import { playbackSpeeds } from '../utils/playback';
import AppIcon from './AppIcon.vue';
import PlayerSlider from './PlayerSlider.vue';

const player = usePlayerStore();
const playlists = usePlaylistsStore();
const preference = usePictureInPictureStore();
const router = useRouter();
const { open, target, show, close, returnToTab, error, supported } = useMiniPlayer(() => preference.autoEnter && player.playing && Boolean(player.chapter));
const settings = ref(false);
const offer = ref(false);
const card = ref<HTMLElement>();
const trigger = ref<HTMLButtonElement>();
const settingsTrigger = ref<HTMLButtonElement>();
const settingsPanel = ref<HTMLElement>();
const preview = ref<number | null>(null);
const offset = ref({ x: 0, y: 0 });
const identity = computed(() => `${player.album?.id ?? ''}:${player.chapter?.id ?? ''}`);
const title = computed(() => player.chapter?.title.split(' — ')[0] || '尚未选择声音');
const artist = computed(() => player.chapter?.title.includes(' — ') ? player.chapter.title.split(' — ').slice(1).join(' — ') : player.album?.creator || '');
const saved = computed(() => Boolean(player.album && playlists.contains(player.album, player.chapter)));
const position = computed(() => preview.value ?? player.position);
const { image, ready, failed, reveal, fail } = useImageReveal(() => player.album?.cover);
let mounted = true;
let focusVersion = 0;
let stopDrag: (() => void) | undefined;
let previousVolume = player.volume || .7;
let autoRegistered = false;
const autoAction = 'enterpictureinpicture' as MediaSessionAction;

function openPlayer() {
  offer.value = false;
  preference.offerDismissed = true;
  offset.value = { x: 0, y: 0 };
  void show();
}
function acceptOffer() { preference.autoEnter = true; dismissOffer(); }
function saveCurrent() { returnToTab(); playlists.choose(player.album, player.chapter); }
function dismissOffer() { offer.value = false; preference.offerDismissed = true; }
function mute() {
  if (player.volume) { previousVolume = player.volume; player.setVolume(0); }
  else player.setVolume(previousVolume);
}
function visitTrack() {
  const chapter = player.chapter;
  const path = chapter && !player.album?.demo ? `/track/${chapter.id}` : player.album ? `/album/${player.album.id}` : '/';
  returnToTab();
  void router.push(path);
}
async function closeSettings() { settings.value = false; await nextTick(); settingsTrigger.value?.focus(); }
function keyboard(event: KeyboardEvent) {
  const element = event.target as HTMLElement;
  if (event.key === 'Escape') {
    event.preventDefault(); event.stopPropagation();
    if (settings.value) void closeSettings(); else close();
    return;
  }
  if (event.isComposing || event.ctrlKey || event.metaKey || event.altKey || element.closest('input,select,textarea,button,a,[contenteditable=true]')) return;
  if (event.key === ' ') { event.preventDefault(); event.stopPropagation(); if (!player.loading) void player.toggle(); }
  else if (event.key === 'ArrowLeft') { event.preventDefault(); event.stopPropagation(); player.seekBy(-1); }
  else if (event.key === 'ArrowRight') { event.preventDefault(); event.stopPropagation(); player.seekBy(1); }
}
function fit() {
  if (!open.value || target.value || !card.value) return;
  const bounds = card.value.getBoundingClientRect();
  offset.value = {
    x: offset.value.x + Math.max(8 - bounds.left, Math.min(0, innerWidth - 8 - bounds.right)),
    y: offset.value.y + Math.max(8 - bounds.top, Math.min(0, innerHeight - 8 - bounds.bottom)),
  };
}
function drag(event: PointerEvent) {
  if (target.value || !card.value || event.button !== 0 || (event.target as HTMLElement).closest('button')) return;
  event.preventDefault(); stopDrag?.();
  const bounds = card.value.getBoundingClientRect();
  const initial = { ...offset.value };
  const move = (next: PointerEvent) => {
    offset.value = {
      x: initial.x + Math.max(-bounds.left, Math.min(innerWidth - bounds.right, next.clientX - event.clientX)),
      y: initial.y + Math.max(-bounds.top, Math.min(innerHeight - bounds.bottom, next.clientY - event.clientY)),
    };
  };
  const finish = () => {
    window.removeEventListener('pointermove', move); window.removeEventListener('pointerup', finish);
    window.removeEventListener('pointercancel', finish); window.removeEventListener('blur', finish);
  };
  stopDrag = finish;
  window.addEventListener('pointermove', move); window.addEventListener('pointerup', finish, { once: true });
  window.addEventListener('pointercancel', finish, { once: true }); window.addEventListener('blur', finish, { once: true });
}
function resize() { stopDrag?.(); fit(); }
function syncAutoHandler() {
  if (!supported || !navigator.mediaSession) return;
  if (!preference.autoEnter || !player.playing) {
    if (autoRegistered) { try { navigator.mediaSession.setActionHandler(autoAction, null); } catch { } autoRegistered = false; }
    return;
  }
  try {
    navigator.mediaSession.setActionHandler(autoAction, () => {
      if (mounted && document.hidden && preference.autoEnter && player.playing && player.chapter && !open.value) void show(true);
    });
    autoRegistered = true;
    preference.autoHandlerAvailable = true;
  } catch { preference.autoHandlerAvailable = false; }
}
watch([() => preference.autoEnter, () => player.playing], syncAutoHandler, { immediate: true, flush: 'sync' });
watch(() => player.playing, playing => {
  if (playing && supported && !preference.offerDismissed && !preference.autoEnter && !open.value) offer.value = true;
}, { immediate: true });
watch(() => player.chapter, chapter => { if (!chapter) { offer.value = false; close(); } });
watch(identity, () => { preview.value = null; });
watch([open, target], async ([visible]) => {
  const version = ++focusVersion;
  stopDrag?.(); settings.value = false;
  if (visible) offer.value = false;
  await nextTick();
  if (!mounted || version !== focusVersion) return;
  if (visible) { fit(); if (!document.hidden) card.value?.focus({ preventScroll: true }); }
  else if (!document.hidden) trigger.value?.focus({ preventScroll: true });
});
watch(() => preference.artwork, async () => { await nextTick(); if (mounted) fit(); });
watch(settings, async visible => { if (visible) { await nextTick(); settingsPanel.value?.focus({ preventScroll: true }); } });
onMounted(() => window.addEventListener('resize', resize));
onBeforeUnmount(() => {
  mounted = false; focusVersion++; stopDrag?.(); window.removeEventListener('resize', resize);
  if (autoRegistered) { try { navigator.mediaSession.setActionHandler(autoAction, null); } catch { } }
});
</script>

<template>
  <button ref="trigger" class="icon-button pip-trigger" :class="{ active: open }" :disabled="!player.chapter" :aria-expanded="open" :aria-label="supported ? '打开桌面画中画' : '打开页内迷你播放器'" :title="supported ? '桌面画中画 · 悬浮于其他应用' : '页内迷你播放器 · 当前浏览器不支持桌面画中画'" @click="openPlayer"><AppIcon name="Maximize2" :size="18" /></button>
  <Teleport to="body">
    <Transition name="pip-offer">
      <aside v-if="offer" class="pip-invitation" aria-labelledby="pip-invitation-title">
        <button class="pip-dismiss" aria-label="暂不启用画中画" @click="dismissOffer"><AppIcon name="X" :size="16" /></button>
        <span class="pip-invitation-icon"><AppIcon name="Maximize2" :size="22" /></span>
        <span class="pip-kicker">KEEP THE MUSIC CLOSE</span><h2 id="pip-invitation-title">把正在听的，留在桌面。</h2>
        <p>播放时离开当前标签页，才自动显示小窗；回到这里，小窗自动收起，声音继续播放。</p>
        <div class="pip-invitation-actions"><button class="pip-invitation-primary" @click="acceptOffer">启用离开页面时自动画中画<AppIcon name="ArrowUpRight" :size="16" /></button><button @click="openPlayer">仅本次手动打开</button></div>
        <small>浏览器可能另行询问自动进入权限，可随时在设置中关闭。</small>
      </aside>
    </Transition>
    <Transition name="pip-offer">
      <aside v-if="error" class="pip-invitation pip-failure" aria-labelledby="pip-failure-title">
        <button class="pip-dismiss" aria-label="关闭画中画错误提示" @click="error = ''"><AppIcon name="X" :size="16" /></button>
        <span class="pip-invitation-icon"><AppIcon name="CircleAlert" :size="22" /></span>
        <h2 id="pip-failure-title">小窗未能打开，音乐仍在。</h2><p role="status">{{ error }}</p>
        <div class="pip-invitation-actions"><button class="pip-invitation-primary" @click="openPlayer">手动重试<AppIcon name="ArrowUpRight" :size="16" /></button><button @click="error = ''">继续在原页面收听</button></div>
        <small>请检查地址栏中的网站权限。网站不会代替你授予权限。</small>
      </aside>
    </Transition>
  </Teleport>
  <Teleport :to="target || 'body'">
    <section v-if="open" ref="card" class="desktop-player" :class="{ 'in-page': !target, compact: !preference.artwork, 'is-playing': player.playing }" :style="target ? undefined : { transform: `translate3d(${offset.x}px, ${offset.y}px, 0)` }" tabindex="-1" aria-label="恋上听书迷你播放器" @keydown="keyboard">
      <header class="pip-topbar" @pointerdown="drag">
        <span class="pip-brand"><AppIcon name="Headphones" :size="14" />恋上听书<span class="pip-mode">{{ target ? '画中画' : '页内' }}</span></span>
        <div><button ref="settingsTrigger" :class="{ selected: settings }" aria-label="画中画设置" :aria-expanded="settings" aria-controls="pip-settings-panel" title="画中画设置" @click="settings = !settings"><AppIcon name="Settings" :size="16" /></button><button aria-label="返回原标签页" title="返回标签页" @click="returnToTab"><AppIcon name="ArrowUpRight" :size="17" /></button><button aria-label="关闭小窗，继续播放" title="关闭小窗，继续播放" @click="close"><AppIcon name="X" :size="17" /></button></div>
      </header>
      <div class="pip-content" :inert="settings">
      <div class="pip-stage">
      <div class="pip-artwork" aria-hidden="true">
        <Transition name="pip-art"><img v-if="player.album?.cover && !failed" :key="player.album.cover" ref="image" :src="player.album.cover" alt="" :class="{ revealed: ready }" @load="reveal" @error="fail" /></Transition>
        <div v-if="!player.album?.cover || failed" class="pip-artwork-empty"><i /><span><AppIcon name="Headphones" :size="28" /></span></div>
      </div>
      <div class="pip-artwork-shade" aria-hidden="true" />
      <div class="pip-controls">
      <div class="pip-transport"><button :aria-label="player.volume ? '静音' : '恢复音量'" :title="player.volume ? '静音' : '恢复音量'" @click="mute"><AppIcon :name="player.volume ? 'Volume2' : 'VolumeX'" :size="18" /></button><button :disabled="player.loading || player.queuePageLoading || !player.chapter" aria-label="上一首" title="上一首" @click="player.skip(-1)"><AppIcon name="SkipBack" :size="21" /></button><button class="pip-play" :disabled="player.loading || !player.chapter" :aria-label="player.playing ? '暂停' : '播放'" @click="player.toggle"><AppIcon :name="player.loading ? 'LoaderCircle' : player.playing ? 'Pause' : 'Play'" :size="25" /></button><button :disabled="player.loading || player.queuePageLoading || !player.chapter" aria-label="下一首" title="下一首" @click="player.skip(1)"><AppIcon name="SkipForward" :size="21" /></button><button class="pip-speed" :title="`当前 ${player.speed} 倍速，点击切换`" :aria-label="`当前 ${player.speed} 倍速，切换倍速`" @click="player.cycleSpeed">{{ player.speed }}<small>×</small></button></div>
      <div class="pip-progress"><div class="pip-time"><time>{{ formatTime(position) }}</time><span v-if="!target">页内播放器 · 不会悬浮在其他应用上</span><time>{{ formatTime(player.duration) }}</time></div><PlayerSlider label="画中画播放进度" :value="player.position" :max="player.duration" :disabled="!player.duration || player.loading" :reset-key="identity" :format-value="formatTime" :read-live-value="player.readPosition" :live="player.playing" @preview="preview = $event" @commit="player.seek" /></div>
      </div>
      </div>
      <div class="pip-identity"><div><button class="pip-title" :title="title" @click="visitTrack">{{ title }}</button><p :title="artist || player.album?.title">{{ artist || player.album?.title }}</p></div><button class="pip-save" :class="{ saved }" :disabled="!player.album" :aria-label="saved ? '返回页面管理当前声音的歌单' : '返回页面选择歌单收藏当前声音'" :title="saved ? '已收藏 · 返回页面管理歌单' : '收藏当前声音到歌单'" @click="saveCurrent"><AppIcon :name="saved ? 'Check' : 'Plus'" :size="19" /></button></div>
      </div>
      <Transition name="pip-settings"><section v-if="settings" id="pip-settings-panel" ref="settingsPanel" tabindex="-1" class="pip-settings" aria-label="画中画设置" @keydown.esc.stop.prevent="closeSettings">
        <header><div><span class="pip-kicker">YOUR LISTENING SPACE</span><h2>小窗，按你的习惯。</h2></div><button aria-label="关闭画中画设置" @click="closeSettings"><AppIcon name="X" :size="18" /></button></header>
        <label class="pip-setting"><span><strong>自动进入画中画</strong><small>{{ supported ? '仅播放中离开标签页时开启，返回自动关闭；需浏览器允许' : '此浏览器不支持独立画中画' }}</small></span><input v-model="preference.autoEnter" type="checkbox" :disabled="!supported" @change="preference.offerDismissed = true" /></label>
        <label class="pip-setting"><span><strong>展示封面</strong><small>关闭后保留紧凑的播放控制</small></span><input v-model="preference.artwork" type="checkbox" /></label>
        <div class="pip-setting pip-speed-setting"><span><strong>播放速度</strong><small>与主播放器同步</small></span><div class="pip-speed-choices" role="group" aria-label="画中画播放速度"><button v-for="speed in playbackSpeeds" :key="speed" :aria-pressed="player.speed === speed" :aria-label="`${speed} 倍速`" @click="player.setSpeed(speed)">{{ speed }}×</button></div></div>
        <label class="pip-setting pip-volume"><span><strong>音量</strong><small>{{ Math.round(player.volume * 100) }}%</small></span><input type="range" min="0" max="1" step="0.01" :value="player.volume" aria-label="画中画音量" @input="player.setVolume(Number(($event.target as HTMLInputElement).value))" /></label>
        <p v-if="preference.autoEnter && preference.autoHandlerAvailable === false" class="pip-feedback" role="status">浏览器尚不支持自动进入，请使用画中画按钮手动开启。</p><p v-if="preference.storageError" class="pip-feedback" role="status">{{ preference.storageError }}</p>
        <footer><AppIcon name="ShieldCheck" :size="14" />收藏与小窗偏好仅保存在此浏览器。关闭小窗不会暂停音乐，关闭原标签页则会结束小窗。</footer>
      </section></Transition>
    </section>
  </Teleport>
</template>

<style scoped>
.pip-content{display:flex;flex-direction:column;flex:1;min-height:0}
.pip-stage{position:relative;isolation:isolate;flex:1;min-height:146px;margin:0 10px;overflow:hidden;border-radius:var(--radius-md);background:var(--surface-elevated);box-shadow:var(--surface-inset)}
.pip-controls{position:absolute;inset:auto 14px 12px;z-index:2;display:flex;flex-direction:column;gap:10px}
.desktop-player{--pip-bg:var(--surface-base);--pip-text:var(--text-primary);--pip-muted:var(--text-secondary);--pip-line:var(--border-default);box-sizing:border-box;position:relative;isolation:isolate;width:100%;height:100dvh;display:flex;flex-direction:column;overflow:hidden;background:var(--pip-bg);color:var(--pip-text);font-family:var(--font-sans);font-size:12px;outline:none;color-scheme:dark}
.desktop-player.in-page{position:fixed;right:20px;bottom:calc(var(--player) + 24px);width:min(352px,calc(100vw - 32px));height:min(496px,calc(100dvh - var(--player) - 60px));border:1px solid var(--pip-line);border-radius:16px;z-index:240;box-shadow:0 20px 64px #0009}
.desktop-player button{display:inline-flex;align-items:center;justify-content:center;min-width:30px;min-height:30px;border:0;padding:0;border-radius:8px;background:transparent;color:inherit;cursor:pointer;flex-shrink:0;transition:transform var(--motion-press) var(--ease-press),background-color var(--motion-hover) var(--ease-standard),color var(--motion-hover) var(--ease-standard)}.desktop-player button:hover{background:rgba(255,255,255,.08)}.desktop-player button:active:not(:disabled){transform:scale(.95)}.desktop-player button:disabled{opacity:.35;cursor:not-allowed}.desktop-player :is(button,input,select):focus-visible{outline:2px solid var(--pip-text);outline-offset:3px}
.pip-topbar{height:42px;min-height:42px;display:flex;align-items:center;justify-content:space-between;padding:0 10px 0 14px;gap:8px}.in-page .pip-topbar{cursor:move;touch-action:none}.pip-brand{display:flex;align-items:center;gap:7px;font-size:10px;letter-spacing:.015em;white-space:nowrap;color:var(--pip-muted)}.pip-brand>svg{color:var(--pip-text)}.pip-mode{color:rgba(255,255,255,.34);font-size:9px;margin-left:3px}.pip-topbar>div{display:flex;gap:2px;color:var(--pip-muted)}.pip-topbar button.selected{color:var(--pip-text);background:rgba(255,255,255,.1)}
.pip-artwork{position:absolute;inset:0;overflow:hidden}.pip-artwork>img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity var(--motion-panel) var(--ease-standard)}.pip-artwork>img.revealed{opacity:1}.pip-artwork-shade{position:absolute;inset:0;z-index:1;background:linear-gradient(180deg,transparent 38%,rgba(12,13,15,.65) 72%,rgba(12,13,15,.97));pointer-events:none}.pip-artwork-empty{position:absolute;inset:0;display:grid;place-items:center;padding-bottom:56px;overflow:hidden;background:linear-gradient(135deg,var(--surface-hover),var(--surface-base));color:rgba(255,255,255,.4)}.pip-artwork-empty:before,.pip-artwork-empty:after,.pip-artwork-empty>i{content:'';position:absolute;border:1px solid var(--accent-line);background:var(--accent-soft);opacity:.45;border-radius:16px;pointer-events:none}.pip-artwork-empty:before{width:192px;height:192px;right:-40px;top:-48px;transform:rotate(12deg)}.pip-artwork-empty:after{width:160px;height:160px;left:-40px;top:48px;border-color:var(--border-subtle);background:var(--surface-hover);transform:rotate(-6deg)}.pip-artwork-empty>i{width:112px;height:112px;right:24px;bottom:80px;transform:rotate(3deg)}.pip-artwork-empty>span{z-index:1;width:64px;height:64px;display:grid;place-items:center;border:1px solid var(--border-subtle);border-radius:50%;background:rgba(255,255,255,.025)}
.pip-identity{display:flex;align-items:center;gap:12px;padding:16px 18px;min-height:114px;flex-shrink:0}.pip-identity>div{min-width:0;flex:1}.desktop-player .pip-title{display:block;width:100%;min-height:0;min-width:0;overflow:hidden;white-space:nowrap;text-overflow:ellipsis;text-align:left;font-size:18px;font-weight:750;letter-spacing:-.03em;line-height:1.4;border-radius:2px}.desktop-player .pip-title:hover{background:none;text-decoration:underline;text-underline-offset:3px}.pip-identity p{color:var(--pip-muted);font-size:12px;line-height:1.6;margin:4px 0 0;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.desktop-player .pip-save{width:36px;height:36px;border-radius:50%;border:1px solid rgba(255,255,255,.25);background:var(--surface-elevated);color:var(--pip-muted)}.desktop-player .pip-save.saved{background:var(--accent-soft);border-color:var(--accent-line);color:var(--primary)}
.pip-transport{display:flex;align-items:center;justify-content:space-between;gap:8px;flex-shrink:0}.pip-transport>button{width:36px;height:36px;color:rgba(255,255,255,.85)}.pip-transport>button:hover{color:#fff}.desktop-player .pip-play{height:44px;width:44px;min-width:44px;border-radius:50%;background:var(--text-primary);color:var(--text-inverse);box-shadow:0 4px 16px #0004}.desktop-player .pip-play:hover{background:#fff;color:var(--text-inverse);transform:scale(1.04)}.desktop-player .pip-play:active:not(:disabled){transform:scale(.95)}.desktop-player .pip-speed{min-width:42px;height:28px;font-size:12px;font-weight:600;font-variant-numeric:tabular-nums;border:1px solid rgba(255,255,255,.2);background:rgba(255,255,255,.1);border-radius:var(--radius-pill)}.pip-speed small{font-size:10px;font-weight:500;margin-left:1px}
.pip-progress{display:flex;flex-direction:column;flex-shrink:0}.pip-time{display:flex;justify-content:space-between;gap:8px;order:2;color:rgba(255,255,255,.64);font-size:10px;font-variant-numeric:tabular-nums}.pip-time>span{font-size:8px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.pip-progress :deep(.player-slider){--slider-color:rgba(255,255,255,.88)}.pip-progress :deep(.slider-rail){background:rgba(255,255,255,.2)}.pip-progress :deep(.player-slider:hover),.pip-progress :deep(.player-slider.is-interacting){--slider-color:var(--primary)}
.desktop-player.compact .pip-artwork,.desktop-player.compact .pip-artwork-shade{display:none}.desktop-player.compact .pip-stage{order:2;flex:0 0 auto;min-height:0;margin-bottom:12px;overflow:visible;background:none;box-shadow:none}.desktop-player.compact .pip-controls{position:relative;inset:auto;padding:0 8px}.desktop-player.compact .pip-identity{order:1;flex:1;min-height:64px}.compact .pip-title{font-size:clamp(18px,5vw,26px)}
.pip-settings{position:absolute;inset:42px 8px 8px;z-index:3;overflow-y:auto;overscroll-behavior:contain;background:#22242a;border:1px solid var(--pip-line);border-radius:10px;box-shadow:0 8px 32px #0007;padding:18px 16px;scrollbar-width:thin}.pip-settings header{display:flex;align-items:flex-start;justify-content:space-between;gap:6px;padding-bottom:15px}.pip-kicker{font-size:8px;letter-spacing:.15em;color:var(--pip-muted)}.pip-settings h2{font-size:18px;letter-spacing:-.025em;font-weight:650;line-height:1.5;margin:6px 0 0}.pip-setting{display:flex;align-items:center;justify-content:space-between;gap:14px;padding:15px 0;border-top:1px solid var(--pip-line)}.pip-setting>span{min-width:0}.pip-setting strong{display:block;font-size:12px;font-weight:600}.pip-setting small{display:block;font-size:10px;line-height:1.7;color:var(--pip-muted);margin-top:4px}.pip-setting input[type=checkbox]{appearance:none;width:34px;height:20px;border-radius:20px;background:#555861;cursor:pointer;flex-shrink:0;position:relative;margin:0}.pip-setting input[type=checkbox]:before{content:'';position:absolute;left:3px;top:3px;width:14px;height:14px;border-radius:50%;background:#eee;transition:transform var(--motion-hover) var(--ease-standard)}.pip-setting input[type=checkbox]:checked{background:var(--primary)}.pip-setting input[type=checkbox]:checked:before{transform:translate3d(14px,0,0);background:var(--on-primary)}.pip-setting input:disabled{opacity:.35;cursor:not-allowed}.pip-setting select{border:1px solid var(--pip-line);background:var(--pip-bg);padding:6px;border-radius:6px;color:var(--pip-text);max-width:85px;font-size:12px}.pip-volume input{width:45%;accent-color:var(--primary)}.pip-settings footer{display:flex;align-items:flex-start;gap:7px;font-size:10px;line-height:1.8;color:var(--pip-muted);border-top:1px solid var(--pip-line);padding-top:14px}.pip-settings footer svg{flex-shrink:0;margin-top:3px}.pip-feedback{font-size:10px;line-height:1.7;color:var(--warning);margin:12px 0}
.pip-settings-enter-active,.pip-settings-leave-active{transition:opacity var(--motion-hover) var(--ease-standard),transform var(--motion-panel) var(--ease-out-expo)}.pip-settings-enter-from,.pip-settings-leave-to{opacity:0;transform:translate3d(0,-8px,0)}.pip-art-enter-active{transition:opacity var(--motion-panel) var(--ease-standard)}.pip-art-enter-from,.pip-art-leave-to{opacity:0}.pip-art-leave-active{transition:opacity var(--motion-hover) var(--ease-standard)}
.pip-speed-setting{display:block}.pip-speed-choices{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:7px;margin-top:14px}.desktop-player .pip-speed-choices button{min-width:0;min-height:30px;border:1px solid var(--pip-line);border-radius:var(--radius-pill);font-size:10px;font-variant-numeric:tabular-nums}.desktop-player .pip-speed-choices button[aria-pressed=true]{background:var(--primary);border-color:var(--primary);color:var(--on-primary)}
.pip-invitation{box-sizing:border-box;position:fixed;right:24px;bottom:calc(var(--player) + 24px);z-index:230;width:min(364px,calc(100vw - 32px));padding:24px;border:1px solid var(--border-default);border-radius:16px;background:var(--surface-overlay);color:var(--text);box-shadow:var(--shadow-overlay)}.pip-invitation button{cursor:pointer;color:inherit}.pip-dismiss{position:absolute;right:12px;top:12px;display:grid;place-items:center;width:28px;height:28px;border-radius:50%;background:transparent}.pip-dismiss:hover{background:var(--surface-hover)}.pip-invitation-icon{display:grid;place-items:center;width:42px;height:42px;border:1px solid var(--border-default);border-radius:12px;margin-bottom:18px;color:var(--text-secondary)}.pip-invitation .pip-kicker{color:var(--subdued);font-size:9px}.pip-invitation h2{font-size:21px;font-weight:650;letter-spacing:-.035em;line-height:1.5;margin:6px 0 10px}.pip-invitation p{color:var(--muted);font-size:12px;line-height:1.8;max-width:280px;margin:0}.pip-invitation-actions{display:flex;flex-direction:column;gap:6px;margin-top:20px}.pip-invitation-actions>button{display:flex;justify-content:center;align-items:center;gap:10px;min-height:40px;padding:8px 12px;border:0;border-radius:8px;font-size:11px;background:transparent}.pip-invitation-actions>.pip-invitation-primary{background:var(--primary);color:var(--on-primary);font-weight:650}.pip-invitation-actions>.pip-invitation-primary:hover{background:var(--primary-hover)}.pip-invitation-actions>button:active{transform:scale(.98)}.pip-invitation>small{display:block;font-size:9px;line-height:1.8;color:var(--subdued);margin-top:12px}.pip-offer-enter-active,.pip-offer-leave-active{transition:opacity var(--motion-hover) var(--ease-standard),transform var(--motion-panel) var(--ease-out-expo)}.pip-offer-enter-from,.pip-offer-leave-to{opacity:0;transform:translate3d(0,10px,0)}
@media(max-height:340px){.desktop-player:not(.in-page) .pip-artwork,.desktop-player:not(.in-page) .pip-artwork-shade{display:none}.desktop-player:not(.in-page) .pip-stage{order:2;flex:0 0 auto;min-height:0;margin-bottom:10px;overflow:visible;background:none;box-shadow:none}.desktop-player:not(.in-page) .pip-controls{position:relative;inset:auto;padding:0 8px}.desktop-player:not(.in-page) .pip-identity{order:1;flex:1;min-height:48px;padding-block:8px}.desktop-player:not(.in-page) .pip-settings{inset:38px 6px 6px}.desktop-player:not(.in-page) .pip-topbar{height:36px;min-height:36px}}
@media(max-height:220px){.desktop-player:not(.in-page) .pip-identity p{display:none}.desktop-player:not(.in-page) .pip-identity{min-height:32px;padding-block:0}.desktop-player:not(.in-page) .pip-title{font-size:14px}.desktop-player:not(.in-page) .pip-play{width:38px;height:38px;min-width:38px}.desktop-player:not(.in-page) .pip-progress{padding-bottom:3px}}
@media(max-width:720px){.desktop-player.in-page{right:16px;bottom:calc(var(--player) + 88px);height:min(450px,calc(100dvh - var(--player) - 120px))}.pip-invitation{right:16px;bottom:calc(var(--player) + 88px)}}
@media(prefers-reduced-motion:reduce){.desktop-player *,.pip-invitation,.pip-invitation *{transition:none}.desktop-player button:active:not(:disabled),.desktop-player .pip-play:hover,.pip-invitation-actions>button:active{transform:none}}
</style>
