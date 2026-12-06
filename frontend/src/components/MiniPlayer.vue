<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useMiniPlayer } from '../composables/useMiniPlayer';
import { usePlayerStore } from '../stores/player';
import { useLibraryStore } from '../stores/library';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';
import PlaybackRemaining from './PlaybackRemaining.vue';
const player = usePlayerStore();
const library = useLibraryStore();
const { open, target, show, close } = useMiniPlayer();
const collapsed = ref(false);
const card = ref<HTMLElement>();
const offset = ref({ x: 0, y: 0 });
const trigger = ref<HTMLButtonElement>();
let focusVersion = 0;
let mounted = true;
let stopDrag: (() => void) | undefined;
function fit() {
  if (!open.value || target.value || !card.value) return;
  const bounds = card.value.getBoundingClientRect();
  offset.value = {
    x: offset.value.x + Math.max(8 - bounds.left, Math.min(0, innerWidth - 8 - bounds.right)),
    y: offset.value.y + Math.max(8 - bounds.top, Math.min(0, innerHeight - 8 - bounds.bottom)),
  };
}
watch([open, target], async ([visible]) => {
  const version = ++focusVersion;
  stopDrag?.();
  await nextTick();
  if (!mounted || version !== focusVersion) return;
  if (visible) { fit(); card.value?.focus({ preventScroll: true }); }
  else if (trigger.value?.isConnected && !trigger.value.disabled) trigger.value.focus({ preventScroll: true });
});
watch(collapsed, async () => { await nextTick(); if (mounted) fit(); });
watch(() => player.chapter, value => { if (!value) close(); });
function drag(event: PointerEvent) {
  if (target.value || !card.value || event.button !== 0 || (event.target as HTMLElement).closest('button')) return;
  event.preventDefault();
  stopDrag?.();
  const rect = card.value!.getBoundingClientRect();
  const startX = event.clientX;
  const startY = event.clientY;
  const initial = { ...offset.value };
  const move = (next: PointerEvent) => {
    offset.value = {
      x: initial.x + Math.max(-rect.left, Math.min(innerWidth - rect.right, next.clientX - startX)),
      y: initial.y + Math.max(-rect.top, Math.min(innerHeight - rect.bottom, next.clientY - startY)),
    };
  };
  const finish = () => { window.removeEventListener('pointermove', move); window.removeEventListener('pointerup', finish); window.removeEventListener('pointercancel', finish); window.removeEventListener('blur', finish); };
  stopDrag = finish;
  window.addEventListener('pointermove', move);
  window.addEventListener('pointerup', stopDrag, { once: true });
  window.addEventListener('pointercancel', stopDrag, { once: true });
  window.addEventListener('blur', finish, { once: true });
}
function resize() { stopDrag?.(); fit(); }
onMounted(() => window.addEventListener('resize', resize));
onBeforeUnmount(() => { mounted = false; focusVersion++; stopDrag?.(); window.removeEventListener('resize', resize); });
</script>

<template>
  <button ref="trigger" class="icon-button" :disabled="!player.chapter" :aria-expanded="open" aria-label="迷你播放器" title="迷你播放器" @click="offset = { x: 0, y: 0 }; collapsed = false; show()"><AppIcon name="Maximize2" :size="18" /></button>
  <Teleport :to="target || 'body'">
    <section v-if="open" ref="card" class="mini-player" :class="{ 'in-page': !target }" :style="target ? undefined : { transform: `translate(${offset.x}px, ${offset.y}px)` }" aria-label="迷你播放器" tabindex="-1" @keydown.esc.stop.prevent="close()">
      <header @pointerdown="drag"><strong>正在收听</strong><button v-if="!target" aria-label="折叠或展开迷你播放器" @click="collapsed = !collapsed">{{ collapsed ? '展开' : '收起' }}</button><button aria-label="关闭迷你播放器" @click="stopDrag?.(); close()">×</button></header>
      <template v-if="!collapsed || target"><div class="mini-identity"><img v-if="player.album?.cover" :src="player.album.cover" alt="" /><div><strong>{{ player.chapter?.title || '尚未选择声音' }}</strong><small>{{ player.album?.title }}</small></div></div>
      <div class="mini-actions"><button :disabled="player.loading || !player.chapter" aria-label="上一曲" @click="player.skip(-1)"><AppIcon name="SkipBack" /></button><button :disabled="player.loading || !player.chapter" :aria-label="player.playing ? '暂停' : '播放'" @click="player.toggle()"><AppIcon :name="player.playing ? 'Pause' : 'Play'" /></button><button :disabled="player.loading || !player.chapter" aria-label="下一曲" @click="player.skip(1)"><AppIcon name="SkipForward" /></button><button :disabled="!player.album" aria-label="切换本地专辑收藏" :aria-pressed="library.saved.some(item => item.id === player.album?.id)" @click="player.album && library.toggleSaved(player.album)"><AppIcon name="Heart" /></button></div>
      <progress :value="player.position" :max="player.duration || 1" aria-label="播放进度" /><small class="mini-time">{{ formatTime(player.position) }} / {{ formatTime(player.duration) }} · <PlaybackRemaining compact /></small></template>
    </section>
  </Teleport>
</template>

<style scoped>
.mini-player.in-page{max-height:calc(100dvh - 32px);overflow-y:auto;overscroll-behavior:contain}
.mini-player:not(.in-page){display:flex;flex-direction:column;height:100dvh;padding:clamp(4px,4vh,14px);border-radius:0}.mini-player:not(.in-page) .mini-identity{flex:1;min-height:0}.mini-player:not(.in-page) .mini-identity img{max-height:100%;flex-shrink:0}.mini-player header>strong{min-width:0;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.mini-actions{flex-shrink:0}@media(max-height:170px){.mini-player:not(.in-page) .mini-identity img,.mini-player:not(.in-page) .mini-time{display:none}.mini-player:not(.in-page) header,.mini-player:not(.in-page) .mini-actions{margin-block:2px}}@media(max-height:110px){.mini-player:not(.in-page) header,.mini-player:not(.in-page) .mini-identity small{display:none}}
.mini-player{box-sizing:border-box;width:100%;padding:14px;background:var(--surface-overlay,#181818);color:var(--text,#fff);border:1px solid var(--line,#383838);border-radius:12px;font-size:12px;overflow:hidden}.in-page{position:fixed;right:16px;bottom:calc(var(--player) + 82px);width:min(340px,calc(100vw - 32px));z-index:240;box-shadow:0 16px 45px #0008}.mini-player header{display:flex;align-items:center;gap:12px;margin-bottom:12px;touch-action:none;cursor:move}.mini-player header strong{flex:1}.mini-player button{min-width:28px;min-height:28px}.mini-player button:disabled{opacity:.4}.mini-player button:focus-visible{outline:2px solid #fff;outline-offset:2px}.mini-identity{display:flex;gap:12px;align-items:center}.mini-identity img{width:46px;height:46px;object-fit:cover;border-radius:5px}.mini-identity>div{min-width:0}.mini-identity strong,.mini-identity small{display:block;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}.mini-identity small{margin-top:6px;color:var(--muted)}.mini-actions{display:flex;justify-content:center;gap:18px;margin:12px 0}.mini-player progress{width:100%;height:3px;accent-color:var(--primary)}.mini-time{display:block;text-align:right;font-variant-numeric:tabular-nums}
</style>
