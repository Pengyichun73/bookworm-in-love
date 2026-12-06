<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import { usePlayerStore } from '../stores/player';
import AppIcon from './AppIcon.vue';
import { useOverlay } from '../composables/useOverlay';
const player = usePlayerStore();
const root = ref<HTMLDetailsElement>();
const trigger = ref<HTMLElement>();
const input = ref<HTMLInputElement>();
const panel = ref<HTMLElement>();
const offsetX = ref(0);
const below = ref(false);
const panelHeight = ref(320);
const customMinutes = ref('');
const error = ref('');
const opened = ref(false);
const overlay = useOverlay({ open: () => opened.value, close: () => { if (root.value) root.value.open = false; opened.value = false; }, panel: () => panel.value, extraRoots: () => [root.value], trigger: () => trigger.value, initialFocus: () => root.value?.querySelector<HTMLButtonElement>('button[aria-pressed="true"]'), dismissOutside: true });
function close(restore = false) {
  overlay.close(restore);
}
function choose(value: number) { player.setTimer(value); error.value = ''; close(true); }
function chooseChapter() { player.setChapterEndTimer(); error.value = ''; close(true); }
function applyCustom() {
  const value = Number(customMinutes.value);
  if (!customMinutes.value.trim() || !Number.isInteger(value) || value < 1 || value > 180) {
    error.value = '请输入 1～180 的整数分钟。';
    input.value?.focus();
    return;
  }
  choose(value);
}
function leave(event: FocusEvent) { if (!overlay.contains(event.relatedTarget)) close(); }
async function toggled() {
  opened.value = Boolean(root.value?.open);
  if (!root.value?.open) return;
  error.value = '';
  offsetX.value = 0;
  const triggerBounds = trigger.value?.getBoundingClientRect();
  if (triggerBounds) {
    const aboveSpace = Math.max(0, triggerBounds.top - 24);
    const belowSpace = Math.max(0, innerHeight - triggerBounds.bottom - 24);
    below.value = belowSpace > aboveSpace;
    panelHeight.value = Math.max(0, below.value ? belowSpace : aboveSpace);
  }
  await nextTick();
  if (!root.value?.open) return;
  const bounds = panel.value?.getBoundingClientRect();
  if (bounds) offsetX.value = Math.max(8 - bounds.left, Math.min(0, innerWidth - 8 - bounds.right));
  if (overlay.top.value) root.value.querySelector<HTMLButtonElement>('button[aria-pressed="true"]')?.focus({ preventScroll: true });
}
function resize() { close(); }
onMounted(() => { window.addEventListener('resize', resize); });
onBeforeUnmount(() => { window.removeEventListener('resize', resize); });
</script>

<template>
  <details ref="root" class="sleep-control" @toggle="toggled" @focusout="leave">
    <summary ref="trigger" aria-label="睡眠暂停设置"><AppIcon name="Clock" :size="17" />{{ player.timerAtChapterEnd ? '本章结束' : player.timerMinutes ? `${player.timerMinutes}分` : '定时' }}</summary>
    <section ref="panel" class="sleep-control-panel" aria-label="睡眠暂停选项" :style="{ ...overlay.style.value, top: below ? 'calc(100% + 8px)' : 'auto', bottom: below ? 'auto' : 'calc(100% + 8px)', maxHeight: `${panelHeight}px`, transform: `translateX(${offsetX}px)` }">
      <strong>睡眠暂停</strong>
      <div class="sleep-presets" role="group" aria-label="预设分钟"><button v-for="value in [0, 15, 30, 60]" :key="value" :aria-pressed="!player.timerAtChapterEnd && player.timerMinutes === value" @click="choose(value)">{{ value ? `${value}分钟` : '关闭' }}</button></div>
      <button class="sleep-chapter" :aria-pressed="player.timerAtChapterEnd" :disabled="!player.chapter || player.loading" @click="chooseChapter">本章结束暂停</button>
      <form novalidate @submit.prevent="applyCustom"><label>自定义分钟<input ref="input" v-model="customMinutes" type="number" min="1" max="180" step="1" inputmode="numeric" :aria-invalid="Boolean(error)" placeholder="1～180" /></label><button type="submit">应用</button></form>
      <p v-if="error" role="alert">{{ error }}</p><small>两种模式互斥；切换声音会取消原章节结束暂停。分钟定时按实际时间计时，不受倍速影响。</small>
    </section>
  </details>
</template>

<style scoped>
.sleep-control{position:relative;font-size:11px}.sleep-control summary{display:flex;align-items:center;gap:6px;list-style:none;cursor:pointer;min-height:36px;padding:8px 6px;white-space:nowrap;color:var(--muted)}.sleep-control summary::-webkit-details-marker{display:none}.sleep-control[open] summary{color:var(--text)}.sleep-control-panel{position:absolute;bottom:calc(100% + 16px);right:0;z-index:100;width:min(280px,calc(100vw - 32px));max-height:calc(100dvh - 160px);overflow-y:auto;padding:16px;border-radius:8px;border:1px solid var(--line);background:var(--surface-overlay);box-shadow:var(--shadow-overlay);text-align:left;color:var(--text)}.sleep-presets{display:flex;flex-wrap:wrap;gap:7px;margin-top:14px}.sleep-control button{padding:8px 10px;border-radius:16px;background:var(--surface-elevated);font-size:11px}.sleep-control button[aria-pressed=true]{background:var(--selected-bg);color:var(--selected-text)}.sleep-control button:disabled{opacity:.4;cursor:not-allowed}.sleep-chapter{margin-top:12px}.sleep-control form{display:flex;align-items:flex-end;gap:10px;margin-top:14px}.sleep-control label{display:grid;gap:7px;min-width:0;flex:1}.sleep-control input{width:100%;padding:9px;border:1px solid var(--line);border-radius:5px;background:var(--input-bg);color:var(--text);font-variant-numeric:tabular-nums}.sleep-control small{display:block;color:var(--muted);font-size:10px;line-height:1.7;margin-top:12px}.sleep-control p{font-size:11px;margin-top:10px}.sleep-control :is(summary,button,input):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}@media(max-width:720px){.sleep-control-panel{top:calc(100% + 8px);bottom:auto;right:0;max-height:calc(100dvh - 280px)}}
</style>
