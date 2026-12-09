<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import { usePlayerStore } from '../stores/player';
import AppIcon from './AppIcon.vue';
import SearchSuggestionArtwork from './SearchSuggestionArtwork.vue';

const player = usePlayerStore();
const list = ref<HTMLOListElement>();
const currentRow = ref<HTMLElement>();
const currentEntry = computed(() => player.queueEntries[player.chapterIndex]);
const pending = computed(() => player.queueEntries.map((entry, index) => ({ entry, index })).filter(item => item.index > player.chapterIndex));
const confirmingClear = ref(false);
const message = ref('');
const dragged = ref('');
const dropTarget = ref('');
const dropPlacement = ref<'before' | 'after'>('before');
function endDrag() { dragged.value = ''; dropTarget.value = ''; }
function startDrag(event: DragEvent, entryId: string) {
  const index = player.queueEntries.findIndex(entry => entry.entryId === entryId);
  if (!player.canEditQueue || index <= player.chapterIndex || !event.dataTransfer) { event.preventDefault(); return; }
  dragged.value = entryId;
  event.dataTransfer.effectAllowed = 'move';
  event.dataTransfer.setData('application/x-bookworm-queue-entry', entryId);
  const preview = row(entryId);
  if (preview) event.dataTransfer.setDragImage(preview, 24, 20);
}
function over(event: DragEvent, entryId: string) {
  if (!dragged.value || !player.canEditQueue || entryId === dragged.value || player.queueEntries.findIndex(entry => entry.entryId === entryId) <= player.chapterIndex) return;
  event.preventDefault();
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move';
  const target = (event.currentTarget as HTMLElement).getBoundingClientRect();
  dropTarget.value = entryId;
  dropPlacement.value = event.clientY < target.top + target.height / 2 ? 'before' : 'after';
}
function drop(event: DragEvent, entryId: string) {
  if (!dragged.value || dropTarget.value !== entryId) return;
  event.preventDefault();
  const source = dragged.value;
  const title = player.queueEntries.find(entry => entry.entryId === source)?.chapter.title;
  if (player.reorderPendingEntry(source, entryId, dropPlacement.value)) {
    message.value = `已调整待播顺序：${title}；当前声音与播放位置不变。`;
    void focusRow(source);
  }
  endDrag();
}
function leave(event: DragEvent, entryId: string) {
  const target = event.currentTarget;
  if (dropTarget.value === entryId && target instanceof Element && (!(event.relatedTarget instanceof Node) || !target.contains(event.relatedTarget))) dropTarget.value = '';
}
const hasMorePages = computed(() => Boolean(player.queueSource && player.queueSource.lastPage < player.queueSource.pages));
const canClear = computed(() => Boolean(player.canEditQueue && (player.pendingQueueCount > 0 || (hasMorePages.value || player.hasShelfContinuation) && player.queueContinuationEnabled)));
watch(() => player.queueRevision, () => { confirmingClear.value = false; });
watch(() => player.currentQueueEntryId, () => { confirmingClear.value = false; message.value = ''; endDrag(); });
watch(() => player.canEditQueue, value => { if (!value) endDrag(); });
watch(() => player.queueRevision, endDrag);

function row(entryId: string) {
  if (entryId === player.currentQueueEntryId) return currentRow.value;
  return Array.from(list.value?.querySelectorAll<HTMLElement>('[data-entry-id]') || []).find(element => element.dataset.entryId === entryId);
}
async function focusRow(entryId: string, scroll = false) {
  await nextTick();
  const target = row(entryId);
  if (!target) return;
  if (scroll) {
    const body = target.closest<HTMLElement>('.queue-body');
    if (body) body.scrollTo({ top: Math.max(0, body.scrollTop + target.getBoundingClientRect().top - body.getBoundingClientRect().top - 8),
      behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
  }
  target.focus({ preventScroll: true });
}
function move(entryId: string, direction: number) {
  const entry = player.queueEntries.find(item => item.entryId === entryId);
  if (!entry || !player.movePendingEntry(entryId, direction)) return;
  message.value = `已${direction < 0 ? '上移' : '下移'}：${entry.chapter.title}`;
  void focusRow(entryId);
}
function remove(entryId: string) {
  const index = player.queueEntries.findIndex(item => item.entryId === entryId);
  const entry = player.queueEntries[index];
  if (!entry || !player.removePendingEntry(entryId)) return;
  message.value = `已从待播移除：${entry.chapter.title}；当前声音继续保留。`;
  const next = player.queueEntries[index] || player.queueEntries.at(-1);
  if (next) void focusRow(next.entryId);
}
function clear() {
  if (!canClear.value || !player.clearPendingQueue()) return;
  confirmingClear.value = false;
  message.value = '已清空待播；保留当前声音和之前的条目，后续页不会自动补回。';
  void focusRow(player.currentQueueEntryId, true);
}
</script>

<template>
  <section class="playback-queue" aria-label="队列编辑">
    <div class="queue-edit-toolbar"><span>{{ player.pendingQueueCount }} 项已载入待播</span><button type="button" :disabled="!canClear" @click="confirmingClear = true">{{ !player.pendingQueueCount && hasMorePages ? '停止后续加载' : '清空待播' }}</button></div>
    <div v-if="confirmingClear" class="queue-clear-confirm"><p>清空当前声音之后的条目并暂停后续页加载？当前播放、位置与定时不会改变。</p><button type="button" @click="confirmingClear = false">取消</button><button type="button" :disabled="!canClear" @click="clear">确认清空待播</button></div>
    <p v-if="player.queuePageLoading" class="queue-source-note" role="status">正在读取相邻页，暂不可编辑队列。</p>
    <p v-if="player.queueSource" class="queue-source-note">来源：专辑分页 · 已读取第 {{ player.queueSource.firstPage }}～{{ player.queueSource.lastPage }} 页 / {{ player.queueSource.pages }} 页。<template v-if="hasMorePages">{{ player.queueSource.continuationEnabled ? '后续页仍按需加载。' : '后续页加载已暂停。' }}</template><button v-if="hasMorePages && !player.queueSource.continuationEnabled" type="button" :disabled="!player.canEditQueue" @click="player.resumeQueueContinuation()">恢复未载入后续页的加载</button></p>
    <p class="queue-edit-status" role="status">{{ message }}</p>
    <p v-if="!player.queueEntries.length" class="empty-copy">这里还没有声音。去选择一段喜欢的内容吧。</p>
    <template v-if="currentEntry"><h3 class="queue-section-title">当前播放</h3><article ref="currentRow" class="queue-entry current" tabindex="-1" :data-entry-id="currentEntry.entryId" aria-current="true"><div class="queue-entry-heading"><button class="queue-cover-button" :disabled="player.loading" :aria-label="player.playing ? '暂停当前声音' : '继续当前声音'" @click="player.toggle"><SearchSuggestionArtwork :cover="player.album?.cover" /><span><AppIcon :name="player.playing ? 'Pause' : 'Play'" :size="18" /></span></button><div class="queue-entry-copy"><RouterLink :to="`/track/${currentEntry.chapter.id}`" @click="player.queueOpen = false">{{ currentEntry.chapter.title }}</RouterLink><small>{{ player.album?.creator || player.album?.title }}</small></div></div></article></template>
    <h3 v-if="player.queueEntries.length" class="queue-section-title">下一首</h3>
    <ol v-if="pending.length" ref="list" class="queue-entry-list" aria-label="当前项之后的待播队列">
      <li v-for="{ entry, index } in pending" :key="entry.entryId" :data-entry-id="entry.entryId" class="queue-entry" :class="{ 'is-dragged': dragged === entry.entryId, 'drop-before': dropTarget === entry.entryId && dropPlacement === 'before', 'drop-after': dropTarget === entry.entryId && dropPlacement === 'after' }" tabindex="0" @keydown.alt.up.prevent="move(entry.entryId, -1)" @keydown.alt.down.prevent="move(entry.entryId, 1)" @dragover="over($event, entry.entryId)" @drop="drop($event, entry.entryId)" @dragleave="leave($event, entry.entryId)">
        <div class="queue-entry-heading"><button type="button" class="queue-cover-button" :disabled="player.loading || player.queuePageLoading || entry.chapter.locked" :aria-label="`播放 ${entry.chapter.title}`" @click="player.playQueueEntry(entry.entryId)"><SearchSuggestionArtwork :cover="(entry.album ?? player.album)?.cover" /><span><AppIcon :name="entry.chapter.locked ? 'Lock' : 'Play'" :size="18" /></span></button><div class="queue-entry-copy"><RouterLink :to="`/track/${entry.chapter.id}`" @click="player.queueOpen = false">{{ entry.chapter.title }}</RouterLink><small>{{ (entry.album ?? player.album)?.creator || (entry.album ?? player.album)?.title }}</small></div></div>
        <div class="queue-entry-actions"><span class="queue-drag-handle" :draggable="player.canEditQueue" title="拖动调整待播顺序；或聚焦此行后按 Alt + 上/下" aria-hidden="true" @dragstart="startDrag($event, entry.entryId)" @dragend="endDrag"><AppIcon name="GripVertical" :size="16" /></span><button type="button" :disabled="!player.canEditQueue || index === player.chapterIndex + 1" :aria-label="`上移 ${entry.chapter.title}`" title="上移" @click="move(entry.entryId, -1)"><AppIcon name="ChevronDown" class="queue-up" :size="15" /></button><button type="button" :disabled="!player.canEditQueue || index === player.queueEntries.length - 1" :aria-label="`下移 ${entry.chapter.title}`" title="下移" @click="move(entry.entryId, 1)"><AppIcon name="ChevronDown" :size="15" /></button><button type="button" :disabled="!player.canEditQueue" :aria-label="`从待播移除 ${entry.chapter.title}`" title="移除" @click="remove(entry.entryId)"><AppIcon name="X" :size="15" /></button></div>
      </li>
    </ol>
    <p v-if="player.queueEntries.length && !player.pendingQueueCount" class="queue-source-note">没有已载入的待播项。{{ hasMorePages && player.queueSource?.continuationEnabled ? '下一章会尝试读取后续页。' : '当前声音会保留。' }}</p>
    <button v-if="player.hasShelfContinuation" class="text-link" :disabled="!player.canEditQueue" @click="player.queueContinuationEnabled ? player.loadShelfPage() : player.resumeQueueContinuation()">{{ player.queueContinuationEnabled ? '载入后续书架声音' : '恢复书架续播' }}</button>
    <details class="queue-source-note"><summary>队列来源与编辑说明</summary><p>悬停或聚焦时显示编辑操作；Alt + 上/下调整。仅可编辑当前项之后的条目，不修改专辑目录。未载入内容不计入当前项数。</p></details>
  </section>
</template>

<style scoped>
.playback-queue{margin-top:14px;min-width:0}.queue-edit-toolbar{display:flex;align-items:center;gap:8px;flex-wrap:wrap;margin-bottom:12px}.playback-queue button{min-height:32px;padding:6px 10px;border:1px solid var(--line);border-radius:999px;font-size:11px;color:var(--text);background:transparent}.playback-queue button:hover:not(:disabled){background:var(--surface-hover)}.playback-queue button:disabled{opacity:.4;cursor:not-allowed}.playback-queue :is(button,a,li):focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}.queue-edit-toolbar>span{font-size:11px;color:var(--muted);font-variant-numeric:tabular-nums}.queue-source-note,.queue-edit-status{font-size:11px;line-height:1.8;color:var(--muted);overflow-wrap:anywhere;margin:8px 0}.queue-source-note button{display:block;margin-top:8px;text-align:left}.queue-edit-status:empty{display:none}.queue-clear-confirm{padding:12px;border:1px solid var(--line);border-radius:8px;margin:10px 0;font-size:12px;line-height:1.8}.queue-clear-confirm p{margin:0 0 8px}.queue-clear-confirm button+button{margin-left:8px}.queue-entry-list{list-style:none;padding:0;margin:12px 0}.queue-entry{padding:12px 8px;border-radius:8px;min-width:0}.queue-entry+.queue-entry{border-top:1px solid var(--line)}.queue-entry.current{background:var(--surface-hover)}.queue-entry.current .queue-entry-copy>a{color:var(--primary)}.queue-entry-heading{display:flex;align-items:center;gap:10px;min-width:0}.queue-entry-play{display:grid;place-items:center;flex-shrink:0;width:32px;height:32px;padding:0!important}.queue-entry-copy{flex:1;min-width:0}.queue-entry-copy>a{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;color:var(--text);font-size:12px;font-weight:600}.queue-entry-copy>a:hover{text-decoration:underline}.queue-entry-copy>small{display:block;color:var(--muted);font-size:10px;line-height:1.7;margin-top:4px;font-variant-numeric:tabular-nums}.queue-entry-duration{font-size:10px;font-variant-numeric:tabular-nums;color:var(--muted);flex-shrink:0}.queue-entry-actions{display:flex;justify-content:flex-end;gap:6px;flex-wrap:wrap;margin-top:8px}
@media(max-width:720px){.queue-entry{padding-inline:6px}.queue-entry-heading{gap:8px}}
.queue-entry{position:relative;transition:opacity 150ms ease,background-color 150ms ease}.queue-entry.is-dragged{opacity:.4}.queue-entry.drop-before:before,.queue-entry.drop-after:after{content:'';position:absolute;left:6px;right:6px;height:2px;background:var(--primary);border-radius:2px;pointer-events:none}.queue-entry.drop-before:before{top:0}.queue-entry.drop-after:after{bottom:0}.queue-drag-handle{display:flex;align-items:center;gap:3px;margin-right:auto;min-height:32px;color:var(--muted);font-size:10px;cursor:grab;user-select:none}.queue-drag-handle:active{cursor:grabbing}.queue-drag-handle[draggable=false]{opacity:.3;cursor:default}@media(pointer:coarse){.queue-drag-handle{display:none}}@media(prefers-reduced-motion:reduce){.queue-entry{transition:none}}
.queue-section-title{font-size:14px;font-weight:700;margin:22px 8px 10px}.queue-entry{display:flex;align-items:center;gap:8px;min-height:64px;padding:8px;border-radius:6px}.queue-entry+.queue-entry{border:0}.queue-entry-heading{flex:1;min-width:0}.queue-entry.current{background:transparent}.queue-entry:hover,.queue-entry:focus-within{background:var(--row-hover)}.queue-entry-copy>a{font-size:calc(15px * var(--font-scale,1));font-weight:700}.queue-entry-copy>small{font-size:calc(12.5px * var(--font-scale,1));line-height:1.4;margin-top:5px}.queue-cover-button{position:relative;flex-shrink:0;padding:0!important;width:48px!important;height:48px!important;border:0!important;border-radius:4px!important;overflow:hidden}.queue-cover-button :deep(.suggestion-artwork){width:48px;height:48px}.queue-cover-button>span{position:absolute;inset:0;display:grid;place-items:center;background:#0008;opacity:0;transition:opacity var(--dur-fast)}.queue-entry:hover .queue-cover-button>span,.queue-entry:focus-within .queue-cover-button>span{opacity:1}.queue-entry-actions{display:none;gap:2px;flex-wrap:nowrap;margin:0;flex-shrink:0}.queue-entry:hover .queue-entry-actions,.queue-entry:focus-within .queue-entry-actions{display:flex}.queue-entry-actions button{width:26px;min-height:28px;height:28px;padding:0;border:0;display:grid;place-items:center}.queue-drag-handle{margin:0;min-height:28px}.queue-up{transform:rotate(180deg)}.queue-edit-toolbar{justify-content:space-between}.queue-source-note,.queue-edit-status,.queue-edit-toolbar>span{font-size:12px}@media(hover:none){.queue-entry-actions{display:flex}.queue-cover-button>span{opacity:1}}@media(prefers-reduced-motion:reduce){.queue-cover-button>span{transition:none}}
.queue-cover-button>.suggestion-artwork{position:relative;inset:auto;opacity:1;background:var(--surface-elevated)}
</style>
