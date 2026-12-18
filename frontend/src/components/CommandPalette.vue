<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, useId, watch } from 'vue';
import { useRouter } from 'vue-router';
import { useCommandsStore, type CommandInvocation } from '../stores/commands';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { getContentSuggestions, type ContentSuggestion } from '../utils/contentSuggestions';
import { isComposingKey } from '../utils/keyboard';
import { isDemoMode } from '../config';
import AppIcon from './AppIcon.vue';
import { useOverlay } from '../composables/useOverlay';

interface PaletteEntry { key: string; label: string; description: string; icon: string; shortcut?: string; disabled?: boolean; command?: CommandInvocation; path?: string }
const commands = useCommandsStore();
const auth = useAuthStore();
const library = useLibraryStore();
const router = useRouter();
const id = useId();
const input = ref<HTMLInputElement>();
const panel = ref<HTMLElement>();
const query = ref('');
const composing = ref(false);
const selectedKey = ref('');
const suggestions = ref<ContentSuggestion[]>([]);
const loading = ref(false);
const error = ref('');
let timer: ReturnType<typeof setTimeout> | undefined;
let controller: AbortController | undefined;
let generation = 0;
const overlay = useOverlay({ open: () => commands.open, close: commands.closePalette, panel: () => panel.value, initialFocus: () => input.value, modal: true, dismissOutside: true });
const entries = computed<PaletteEntry[]>(() => {
  const keyword = query.value.trim().toLocaleLowerCase();
  const actions = commands.paletteCommands.filter(command => !keyword || `${command.label} ${command.description} ${command.shortcut || ''}`.toLocaleLowerCase().includes(keyword))
    .map(command => ({ ...command, key: `command-${command.id}`, command: { id: command.id } }));
  return [
    ...(!keyword || '管理 mcp api 密钥 外部 ai 接入'.includes(keyword) ? [{ key: 'mcp-keys', label: '管理 MCP API 密钥', description: '管理外部 AI 工具的密钥与权限', icon: 'Key', path: '/mcp/connections' }] : []),
    ...(keyword ? [{ key: 'content-search', label: `搜索内容：${query.value.trim()}`, description: '查看完整专辑与创作者搜索结果', icon: 'Search', path: `/search?q=${encodeURIComponent(query.value.trim())}` }] : []),
    ...actions,
    ...suggestions.value.map(item => ({ key: `suggestion-${item.key}`, label: item.title, description: item.creator ? '创作者 · 打开主页' : '专辑标题 · 查看搜索结果', icon: item.creator ? 'User' : 'BookOpen', path: item.path })),
  ];
});
const selectedIndex = computed(() => entries.value.findIndex(item => item.key === selectedKey.value && !item.disabled));

watch(entries, rows => {
  if (!rows.some(item => item.key === selectedKey.value && !item.disabled)) selectedKey.value = rows.find(item => !item.disabled)?.key || '';
}, { immediate: true });

function stopSuggestions() {
  generation++;
  clearTimeout(timer);
  controller?.abort();
  controller = undefined;
  suggestions.value = [];
  loading.value = false;
  error.value = '';
}
function scheduleSuggestions() {
  stopSuggestions();
  if (!commands.open || composing.value || isDemoMode || !query.value.trim()) return;
  const request = generation;
  const keyword = query.value.trim();
  loading.value = true;
  timer = setTimeout(async () => {
    const operation = new AbortController();
    controller = operation;
    try {
      const result = await getContentSuggestions(keyword, operation.signal);
      if (request === generation && commands.open) suggestions.value = result;
    } catch { if (request === generation && commands.open) error.value = '联想暂不可用，仍可执行本地命令或搜索完整结果。'; }
    finally { if (request === generation) loading.value = false; }
  }, 250);
}
watch([query, composing, () => commands.open], scheduleSuggestions);
watch(() => commands.open, open => {
  if (open) {
    query.value = '';
    composing.value = false;
    selectedKey.value = entries.value.find(item => !item.disabled)?.key || '';
  } else {
    stopSuggestions();
  }
}, { flush: 'sync' });
watch(() => auth.sessionRevision, () => commands.closePalette());

async function select(entry?: PaletteEntry) {
  if (!commands.open || !entry || entry.disabled || composing.value) return;
  commands.closePalette();
  await nextTick();
  if (entry.command) { await commands.execute(entry.command); return; }
  if (entry.path) {
    try { await router.push(entry.path); }
    catch { library.notify('页面暂时无法打开，请稍后重试。', { kind: 'error' }); }
  }
}
function move(direction: number) {
  const rows = entries.value;
  if (!rows.some(item => !item.disabled)) return;
  let index = selectedIndex.value;
  do { index = (index + direction + rows.length) % rows.length; } while (rows[index]?.disabled);
  selectedKey.value = rows[index]!.key;
  void nextTick(() => document.getElementById(`${id}-option-${index}`)?.scrollIntoView({ block: 'nearest' }));
}
function keys(event: KeyboardEvent) {
  if (isComposingKey(event) || composing.value) return;
  if ((event.ctrlKey || event.metaKey) && !event.altKey && !event.shiftKey && event.key.toLowerCase() === 'k') {
    event.preventDefault();
    if (!event.repeat) commands.closePalette();
    return;
  }
  if (event.ctrlKey || event.metaKey || event.altKey || event.shiftKey) return;
  if (event.target !== input.value) return;
  if (event.repeat && ['Enter', 'ArrowDown', 'ArrowUp'].includes(event.key)) { event.preventDefault(); return; }
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') { event.preventDefault(); move(event.key === 'ArrowDown' ? 1 : -1); }
  else if (event.key === 'Enter') { event.preventDefault(); void select(entries.value[selectedIndex.value]); }
}
onBeforeUnmount(() => {
  commands.closePalette();
  stopSuggestions();
});
</script>

<template>
  <Teleport to="body"><Transition name="command-palette"><div v-if="commands.open" class="command-backdrop" :style="overlay.style.value">
    <section ref="panel" class="command-dialog" role="dialog" aria-modal="true" :aria-labelledby="`${id}-title`" @keydown.stop="keys">
      <header><div><h2 :id="`${id}-title`">命令与搜索</h2><p :id="`${id}-help`">输入操作名称、专辑或创作者；↑ ↓ 选择，Enter 执行。</p></div><button type="button" class="icon-button" aria-label="关闭命令面板" @click="commands.closePalette()"><AppIcon name="X" :size="18" /></button></header>
      <div class="command-input"><AppIcon name="Search" :size="20" /><input ref="input" v-model="query" role="combobox" aria-label="查找命令、专辑或创作者" :aria-describedby="`${id}-help`" aria-autocomplete="list" aria-expanded="true" :aria-controls="`${id}-results`" :aria-activedescendant="selectedIndex >= 0 ? `${id}-option-${selectedIndex}` : undefined" placeholder="你想做什么？" autocomplete="off" maxlength="200" @compositionstart="composing = true" @compositionend="composing = false" /></div>
      <div :id="`${id}-results`" class="command-results" role="listbox" aria-label="可用命令与内容建议">
        <button v-for="(entry, index) in entries" :id="`${id}-option-${index}`" :key="entry.key" type="button" role="option" tabindex="-1" :aria-selected="entry.key === selectedKey" :disabled="entry.disabled" :class="{ selected: entry.key === selectedKey }" @pointerdown.prevent @pointermove="!entry.disabled && (selectedKey = entry.key)" @click="select(entry)"><AppIcon :name="entry.icon" :size="18" /><span><strong>{{ entry.label }}</strong><small>{{ entry.description }}{{ entry.disabled ? ' · 当前不可用' : '' }}</small></span><kbd v-if="entry.shortcut">{{ entry.shortcut }}</kbd></button>
      </div>
      <footer role="status"><span v-if="composing">正在输入中文，确认文字后再选择。</span><span v-else-if="loading">正在读取内容建议…</span><span v-else-if="error">{{ error }}</span><span v-else>{{ isDemoMode ? '离线体验 · 本地命令与演示内容搜索' : '内容建议来自现有搜索服务' }}</span><span>Esc 关闭</span></footer>
    </section>
  </div></Transition></Teleport>
</template>

<style scoped>
.command-backdrop{position:fixed;inset:0;z-index:450;display:flex;align-items:flex-start;justify-content:center;padding:clamp(24px,12vh,120px) 16px 24px;background:#000a;box-sizing:border-box;overflow:auto;overscroll-behavior:contain}.command-dialog{width:min(640px,100%);max-height:calc(100dvh - 64px);display:flex;flex-direction:column;background:var(--surface-overlay);border:1px solid var(--border-strong);border-radius:16px;box-shadow:var(--shadow-overlay);overflow:hidden;color:var(--text)}.command-dialog header{display:flex;justify-content:space-between;align-items:flex-start;gap:12px;padding:20px 20px 12px}.command-dialog h2{font-size:18px;margin:0}.command-dialog header p{font-size:12px;line-height:1.7;color:var(--muted);margin:6px 0 0}.command-input{display:flex;align-items:center;gap:10px;margin:0 20px 12px;padding:12px;border:1px solid var(--line);background:var(--surface-base);border-radius:8px}.command-input:focus-within{outline:2px solid var(--focus-ring);outline-offset:2px}.command-input input{width:100%;min-width:0;background:transparent;border:0;color:var(--text);font:inherit;outline:none}.command-results{min-height:0;max-height:45dvh;overflow-y:auto;overscroll-behavior:contain;padding:6px 8px;scroll-padding:6px}.command-results button{display:flex;align-items:center;gap:12px;width:100%;padding:12px;text-align:left;border-radius:8px;color:var(--text);background:transparent}.command-results button.selected,.command-results button:hover:not(:disabled){background:var(--surface-hover)}.command-results button:disabled{opacity:.45;cursor:not-allowed}.command-results button>span{flex:1;min-width:0}.command-results strong,.command-results small{display:block;overflow-wrap:anywhere}.command-results strong{font-size:13px;font-weight:600}.command-results small{font-size:11px;color:var(--muted);margin-top:3px;line-height:1.6}.command-results kbd{font-size:11px;color:var(--muted);white-space:nowrap}.command-dialog footer{display:flex;justify-content:space-between;gap:12px;flex-wrap:wrap;border-top:1px solid var(--line);padding:12px 20px;color:var(--muted);font-size:11px;line-height:1.7}.command-dialog button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:-2px}
.command-palette-enter-active,.command-palette-leave-active{transition:opacity 140ms ease}.command-palette-enter-active .command-dialog,.command-palette-leave-active .command-dialog{transition:transform 140ms ease}.command-palette-enter-from,.command-palette-leave-to{opacity:0}.command-palette-enter-from .command-dialog,.command-palette-leave-to .command-dialog{transform:translateY(-8px)}
@media(max-width:720px){.command-backdrop{padding:16px 10px}.command-dialog{max-height:calc(100dvh - 32px)}.command-dialog header{padding:16px 14px 12px}.command-input{margin-inline:14px}.command-results{max-height:55dvh}.command-results button{padding:12px 8px}}
@media(prefers-reduced-motion:reduce){.command-palette-enter-active,.command-palette-leave-active,.command-palette-enter-active .command-dialog,.command-palette-leave-active .command-dialog{transition:none}.command-palette-enter-from .command-dialog,.command-palette-leave-to .command-dialog{transform:none}}
</style>
