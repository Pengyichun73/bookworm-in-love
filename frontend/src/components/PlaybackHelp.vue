<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { useCommandsStore, type CommandId } from '../stores/commands';
import { isComposingKey, isPlaybackShortcutTarget } from '../utils/keyboard';
import { seekBackwardSeconds, seekForwardSeconds } from '../utils/playback';
import { hasActiveOverlay, useOverlay } from '../composables/useOverlay';
const commands = useCommandsStore();
const root = ref<HTMLDetailsElement>();
const panel = ref<HTMLElement>();
const trigger = ref<HTMLElement>();
const opened = ref(false);
const overlay = useOverlay({ open: () => opened.value, close: () => { if (root.value) root.value.open = false; opened.value = false; }, panel: () => panel.value, extraRoots: () => [root.value], trigger: () => trigger.value, autoFocus: false, dismissOutside: true });
function toggled() { opened.value = Boolean(root.value?.open); }
function leave(event: FocusEvent) { if (!overlay.contains(event.relatedTarget)) overlay.close(false); }
function handleKey(event: KeyboardEvent) {
  if (event.defaultPrevented || isComposingKey(event) || event.ctrlKey || event.metaKey) return;
  if (!(event.target instanceof HTMLElement) || isPlaybackShortcutTarget(event.target)) return;
  const inImmersive = Boolean(event.target.closest('.imm-overlay')) && !document.getElementById('study-focus-panel');
  if (!inImmersive && (hasActiveOverlay() || document.querySelector('[role="dialog"]'))) return;
  if (event.altKey && !event.shiftKey && event.key.toLowerCase() === 'n') {
    const id: CommandId = 'focus.quickNote';
    if (commands.resolve({ id })?.disabled) return;
    event.preventDefault();
    if (!event.repeat) void commands.execute({ id });
    return;
  }
  if (event.altKey || event.shiftKey) return;
  const id: CommandId | undefined = event.code === 'Space' ? 'player.toggle'
    : event.key === 'ArrowLeft' ? 'player.backward'
    : event.key === 'ArrowRight' ? 'player.forward'
    : event.key === '[' ? 'focus.abA'
    : event.key === ']' ? 'focus.abB'
    : event.key === '\\' ? 'focus.abClear'
    : undefined;
  if (!id || commands.resolve({ id })?.disabled) return;
  event.preventDefault();
  if (!event.repeat) void commands.execute({ id });
}
onMounted(() => document.addEventListener('keydown', handleKey));
onBeforeUnmount(() => document.removeEventListener('keydown', handleKey));
</script>

<template><details ref="root" class="playback-help" @toggle="toggled" @focusout="leave"><summary ref="trigger" aria-label="播放快捷键帮助">快捷键</summary><div ref="panel" :style="overlay.style.value"><strong>播放与精听快捷键</strong><p><kbd>Space</kbd> 播放 / 暂停</p><p><kbd>←</kbd> 后退{{ seekBackwardSeconds }}秒</p><p><kbd>→</kbd> 前进{{ seekForwardSeconds }}秒</p><p><kbd>[</kbd> / <kbd>]</kbd> 设 AB 复读点</p><p><kbd>\</kbd> 清除 AB 复读</p><p><kbd>Alt+N</kbd> 快速时间戳笔记</p><p><kbd>Ctrl / ⌘ K</kbd> 命令与搜索</p><button type="button" @click="commands.openPalette()">打开命令面板</button><small>输入、中文组词、操作按钮或对话框内不触发播放快捷键；填写表单时不抢占 Ctrl / ⌘ K。</small></div></details></template>

<style scoped>
.playback-help{position:relative;font-size:11px}.playback-help summary{cursor:pointer;padding:8px;white-space:nowrap}.playback-help summary:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}.playback-help>div{position:absolute;bottom:calc(100% + 12px);right:0;min-width:230px;padding:18px;background:var(--surface-overlay);border:1px solid var(--line);border-radius:12px;z-index:10;box-shadow:var(--shadow-overlay)}.playback-help p{margin:12px 0}.playback-help kbd{display:inline-block;min-width:45px;color:var(--primary)}.playback-help small{color:var(--muted)}
.playback-help button{padding:8px 0;color:var(--primary);display:block}.playback-help button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
