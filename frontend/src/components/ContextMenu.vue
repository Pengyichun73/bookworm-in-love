<script lang="ts">
let dismissCurrent: (() => void) | undefined;
</script>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref } from 'vue';
import { useCommandsStore, type CommandInvocation } from '../stores/commands';
import { isComposingKey } from '../utils/keyboard';
import { useOverlay } from '../composables/useOverlay';
interface MenuItem { label?: string; disabled?: boolean; run?: () => void; command?: CommandInvocation }
const props = defineProps<{ items: MenuItem[] }>();
const commands = useCommandsStore();
const menuItems = computed(() => props.items.map(item => {
  const command = item.command ? commands.resolve(item.command) : undefined;
  return { ...item, label: item.label || command?.label || '操作不可用', disabled: item.disabled || (item.command ? !command || command.disabled : !item.run) };
}));
const visible = ref(false);
const menu = ref<HTMLElement>();
const position = ref({ left: 0, top: 0 });
let returnTo: HTMLElement | null = null;
let version = 0;
const overlay = useOverlay({ open: () => visible.value, close: shut, panel: () => menu.value, trigger: () => returnTo, dismissOutside: true });
function shut() {
  version++;
  visible.value = false;
  if (dismissCurrent === dismiss) dismissCurrent = undefined;
  window.removeEventListener('scroll', dismiss, true);
  window.removeEventListener('resize', dismiss);
  window.removeEventListener('blur', dismiss);
}
function close(restore = true) { overlay.close(restore); }
function dismiss() { close(false); }
async function open(event: MouseEvent) {
  event.preventDefault();
  dismissCurrent?.();
  close(false);
  const request = ++version;
  dismissCurrent = dismiss;
  const anchor = event.target instanceof Element ? event.target.closest<HTMLElement>('button, a, [tabindex]') : null;
  returnTo = anchor || (event.currentTarget as HTMLElement).querySelector<HTMLElement>('button, a, [tabindex]');
  const bounds = returnTo?.getBoundingClientRect();
  const left = event.clientX || bounds?.left || 8;
  const top = event.clientY || bounds?.bottom || 8;
  position.value = { left, top };
  visible.value = true;
  await nextTick();
  if (!visible.value || request !== version || !menu.value) return;
  const size = menu.value.getBoundingClientRect();
  position.value = { left: Math.max(8, Math.min(innerWidth - size.width - 8, left)), top: Math.max(8, Math.min(innerHeight - size.height - 8, top)) };
  window.addEventListener('scroll', dismiss, true);
  window.addEventListener('resize', dismiss);
  window.addEventListener('blur', dismiss);
}
function keys(event: KeyboardEvent) {
  if (isComposingKey(event)) { if (event.key === 'Enter') event.preventDefault(); return; }
  if (event.repeat && (event.key === 'Enter' || event.code === 'Space')) { event.preventDefault(); return; }
  if (event.key === 'Tab') { event.preventDefault(); close(); return; }
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) return;
  event.preventDefault();
  event.stopPropagation();
  const buttons = [...menu.value!.querySelectorAll<HTMLButtonElement>('button:not(:disabled)')];
  if (!buttons.length) return;
  const current = buttons.indexOf(document.activeElement as HTMLButtonElement);
  const index = event.key === 'Home' ? 0 : event.key === 'End' ? buttons.length - 1 : (current + (event.key === 'ArrowDown' ? 1 : -1) + buttons.length) % buttons.length;
  buttons[index]?.focus();
}
function activate(item: MenuItem) {
  if (item.disabled) return;
  close();
  if (item.command) void commands.execute(item.command);
  else item.run?.();
}
onBeforeUnmount(() => close(false));
</script>

<template><div class="context-surface" @contextmenu.stop="open"><slot /><slot name="trigger" :open="open" :expanded="visible" /><Teleport to="body"><div v-if="visible" ref="menu" role="menu" aria-label="内容操作" class="content-context-menu" :style="{ ...overlay.style.value, left: `${position.left}px`, top: `${position.top}px` }" @keydown="keys" @focusout="!overlay.contains($event.relatedTarget) && close(false)"><button v-for="(item, index) in menuItems" :key="item.command?.id || item.label || index" type="button" role="menuitem" :disabled="item.disabled" @click="activate(item)">{{ item.label }}</button></div></Teleport></div></template>

<style scoped>
.content-context-menu{max-height:calc(100dvh - 16px);overflow-y:auto;overscroll-behavior:contain}
.content-context-menu{animation:context-menu-arrive 150ms cubic-bezier(.2,.7,.2,1);transform-origin:top right}.content-context-menu button{transition:background-color 140ms ease,color 140ms ease,transform 140ms ease}.content-context-menu button:hover:not(:disabled){transform:translateX(2px)}@keyframes context-menu-arrive{from{opacity:0;transform:translateY(-4px) scale(.98)}to{opacity:1;transform:none}}@media(prefers-reduced-motion:reduce){.content-context-menu{animation:none}.content-context-menu button{transition:none}.content-context-menu button:hover:not(:disabled){transform:none}}
.context-surface{display:contents}.content-context-menu{position:fixed;z-index:400;min-width:180px;max-width:calc(100vw - 16px);padding:5px;background:var(--surface-overlay);border:1px solid var(--line);border-radius:8px;box-shadow:0 12px 35px #0008}.content-context-menu button{display:block;width:100%;padding:12px;text-align:left;font-size:12px;border-radius:4px}.content-context-menu button:hover{background:var(--surface-hover)}.content-context-menu button:focus-visible{outline:2px solid #fff;outline-offset:-2px}.content-context-menu button:disabled{opacity:.4}
</style>
