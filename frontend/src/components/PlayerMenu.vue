<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref } from 'vue';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ label: string; current: number; choices: { value: number; label: string }[]; icon?: string }>();
const emit = defineEmits<{ select: [value: number] }>();
const root = ref<HTMLElement>();
const trigger = ref<HTMLButtonElement>();
const panel = ref<HTMLElement>();
const open = ref(false);

function close(restore = false) {
  open.value = false;
  if (restore) trigger.value?.focus();
}
async function toggle() {
  open.value = !open.value;
  if (!open.value) return;
  await nextTick();
  panel.value?.querySelector<HTMLButtonElement>('[aria-checked="true"]')?.focus();
}
function choose(value: number) { emit('select', value); close(true); }
function outside(event: PointerEvent) {
  if (event.target instanceof Node && !root.value?.contains(event.target)) close();
}
function leave(event: FocusEvent) {
  if (!(event.relatedTarget instanceof Node) || !root.value?.contains(event.relatedTarget)) close();
}
function keyboard(event: KeyboardEvent) {
  if (event.key === 'Escape') { event.preventDefault(); event.stopPropagation(); close(true); return; }
  if (!open.value && event.key === 'ArrowDown') { event.preventDefault(); void toggle(); return; }
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) return;
  event.preventDefault();
  const options = Array.from(panel.value?.querySelectorAll<HTMLButtonElement>('button') || []);
  if (!options.length) return;
  const position = options.indexOf(document.activeElement as HTMLButtonElement);
  const next = event.key === 'Home' ? 0 : event.key === 'End' ? options.length - 1
    : (position + (event.key === 'ArrowDown' ? 1 : -1) + options.length) % options.length;
  options[next]?.focus();
}
onMounted(() => document.addEventListener('pointerdown', outside));
onUnmounted(() => document.removeEventListener('pointerdown', outside));
</script>

<template>
  <div ref="root" class="player-menu" @focusout="leave" @keydown="keyboard">
    <button ref="trigger" class="player-menu-trigger" :class="{ active: open }" :aria-label="label" aria-haspopup="menu" :aria-expanded="open" @click="toggle"><AppIcon v-if="icon" :name="icon" :size="17" /><slot>{{ label }}</slot></button>
    <Transition name="player-popover"><div v-if="open" ref="panel" class="player-menu-panel" role="menu" :aria-label="label"><strong>{{ label }}</strong><button v-for="choice in props.choices" :key="choice.value" role="menuitemradio" :aria-checked="current === choice.value" @click="choose(choice.value)"><span>{{ choice.label }}</span><AppIcon v-if="current === choice.value" name="Check" :size="15" /></button></div></Transition>
  </div>
</template>

<style scoped>
.player-menu{position:relative}.player-menu-trigger{display:flex;align-items:center;gap:6px;padding:8px 6px;font-size:11px;font-weight:650;min-height:36px;color:var(--muted);white-space:nowrap}.player-menu-trigger:hover,.player-menu-trigger.active{color:#fff}.player-menu-panel{position:absolute;right:0;bottom:calc(100% + 18px);width:190px;padding:6px;background:#282828;border-radius:6px;box-shadow:0 10px 40px #0008;z-index:100;text-align:left}.player-menu-panel>strong{display:block;padding:10px 12px;font-size:11px;color:var(--muted);font-weight:500}.player-menu-panel>button{display:flex;align-items:center;justify-content:space-between;width:100%;padding:12px;min-height:42px;border-radius:3px;font-size:12px;color:#fff;text-align:left}.player-menu-panel>button:hover{background:#ffffff15}.player-menu-panel>button[aria-checked=true]{color:var(--primary)}.player-popover-enter-active,.player-popover-leave-active{transition:opacity 150ms,transform 150ms}.player-popover-enter-from,.player-popover-leave-to{opacity:0;transform:translateY(6px)}@media(prefers-reduced-motion:reduce){.player-popover-enter-active,.player-popover-leave-active{transition:none}}
</style>
