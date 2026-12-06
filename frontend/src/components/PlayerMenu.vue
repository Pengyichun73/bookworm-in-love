<script setup lang="ts">
import { nextTick, ref } from 'vue';
import AppIcon from './AppIcon.vue';
import { useOverlay } from '../composables/useOverlay';
import { isComposingKey } from '../utils/keyboard';

const props = defineProps<{ label: string; current: number; choices: { value: number; label: string }[]; icon?: string }>();
const emit = defineEmits<{ select: [value: number] }>();
const root = ref<HTMLElement>();
const trigger = ref<HTMLButtonElement>();
const panel = ref<HTMLElement>();
const open = ref(false);
const overlay = useOverlay({ open: () => open.value, close: () => { open.value = false; }, panel: () => panel.value, trigger: () => trigger.value, extraRoots: () => [root.value], initialFocus: () => panel.value?.querySelector<HTMLButtonElement>('[aria-checked="true"]'), dismissOutside: true });

function close(restore = false) {
  overlay.close(restore);
}
async function toggle() {
  open.value = !open.value;
  if (!open.value) return;
  await nextTick();
  if (open.value && overlay.top.value) panel.value?.querySelector<HTMLButtonElement>('[aria-checked="true"]')?.focus({ preventScroll: true });
}
function choose(value: number) { emit('select', value); close(true); }
function leave(event: FocusEvent) {
  if (!overlay.contains(event.relatedTarget)) close();
}
function keyboard(event: KeyboardEvent) {
  if (isComposingKey(event)) return;
  if (!open.value && event.key === 'ArrowDown') { event.preventDefault(); void toggle(); return; }
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) return;
  event.preventDefault();
  const options = Array.from(panel.value?.querySelectorAll<HTMLButtonElement>('button:not(:disabled)') || []);
  if (!options.length) return;
  const position = options.indexOf(document.activeElement as HTMLButtonElement);
  const next = event.key === 'Home' ? 0 : event.key === 'End' ? options.length - 1
    : (position + (event.key === 'ArrowDown' ? 1 : -1) + options.length) % options.length;
  options[next]?.focus();
}
</script>

<template>
  <div ref="root" class="player-menu" @focusout="leave" @keydown="keyboard">
    <button ref="trigger" class="player-menu-trigger" :class="{ active: open }" :aria-label="label" aria-haspopup="menu" :aria-expanded="open" @click="toggle"><AppIcon v-if="icon" :name="icon" :size="17" /><slot>{{ label }}</slot></button>
    <Transition name="player-popover"><div v-if="open" ref="panel" class="player-menu-panel" :style="overlay.style.value" role="menu" :aria-label="label"><strong>{{ label }}</strong><button v-for="choice in props.choices" :key="choice.value" role="menuitemradio" :aria-checked="current === choice.value" @click="choose(choice.value)"><span>{{ choice.label }}</span><AppIcon v-if="current === choice.value" name="Check" :size="15" /></button><slot name="footer" /></div></Transition>
  </div>
</template>

<style scoped>
.player-menu{position:relative}.player-menu-trigger{display:flex;align-items:center;gap:6px;padding:8px 6px;font-size:11px;font-weight:650;min-height:36px;color:var(--muted);white-space:nowrap}.player-menu-trigger:hover,.player-menu-trigger.active{color:#fff}.player-menu-panel{position:absolute;right:0;bottom:calc(100% + 18px);width:190px;padding:6px;background:#282828;border-radius:6px;box-shadow:0 10px 40px #0008;z-index:100;text-align:left}.player-menu-panel>strong{display:block;padding:10px 12px;font-size:11px;color:var(--muted);font-weight:500}.player-menu-panel>button{display:flex;align-items:center;justify-content:space-between;width:100%;padding:12px;min-height:42px;border-radius:3px;font-size:12px;color:#fff;text-align:left}.player-menu-panel>button:hover{background:#ffffff15}.player-menu-panel>button[aria-checked=true]{color:var(--primary)}.player-popover-enter-active,.player-popover-leave-active{transition:opacity 150ms,transform 150ms}.player-popover-enter-from,.player-popover-leave-to{opacity:0;transform:translateY(6px)}@media(prefers-reduced-motion:reduce){.player-popover-enter-active,.player-popover-leave-active{transition:none}}
</style>
