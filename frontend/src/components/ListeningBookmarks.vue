<script setup lang="ts">
import { computed, nextTick, ref, useId, watch } from 'vue';
import type { ListeningAlbum, ListeningChapter } from '../data/catalog';
import { bookmarkNoteLimit, useBookmarksStore, type ListeningBookmark } from '../stores/bookmarks';
import { usePlayerStore } from '../stores/player';
import { useLibraryStore } from '../stores/library';
import { useAuthStore } from '../stores/auth';
import { usePublishedTranscript } from '../composables/usePublishedTranscript';
import type { BookmarkTitleLookup } from '../utils/bookmarkExport';
import { formatTime } from '../utils/storage';
import AppIcon from './AppIcon.vue';

const props = defineProps<{ album: ListeningAlbum; chapter: ListeningChapter }>();
const bookmarks = useBookmarksStore();
const player = usePlayerStore();
const library = useLibraryStore();
const auth = useAuthStore();
const headingId = useId();
const inputId = useId();
const input = ref<HTMLTextAreaElement>();
let formTrigger: HTMLElement | null = null;
const form = ref<'add' | 'edit' | null>(null);
const editingId = ref('');
const note = ref('');
const capturedPosition = ref(0);
const formRevision = ref(0);
const deletingId = ref('');
const message = ref('');
const jumping = ref(false);
const current = computed(() => String(player.album?.id) === String(props.album.id) && String(player.chapter?.id) === String(props.chapter.id));
const canCapture = computed(() => bookmarks.writable && current.value && !player.loading && player.duration > 0 && !props.chapter.locked);
const items = computed(() => bookmarks.records.filter(item => String(item.albumId) === String(props.album.id) && String(item.trackId) === String(props.chapter.id))
  .sort((left, right) => left.positionSeconds - right.positionSeconds || left.createdAt - right.createdAt));
const scopeLabel = computed(() => bookmarks.owner === null ? '正在确认身份' : bookmarks.owner === 'guest' ? '本浏览器 · 游客书签' : '本浏览器 · 当前账号书签');
const subtitleTrackId = computed(() => {
  if (!form.value || props.album.demo) return 0;
  const id = Number(props.chapter.id);
  return Number.isSafeInteger(id) && id > 0 ? id : 0;
});
const { transcript } = usePublishedTranscript(subtitleTrackId, () => auth.token);
const activeCueText = computed(() => {
  const list = transcript.value?.trackId === subtitleTrackId.value && transcript.value.available !== false ? transcript.value.cues || [] : [];
  if (!list.length) return '';
  const targetMs = Math.round(capturedPosition.value * 1000);
  let matched = list[0];
  for (const cue of list) {
    if (cue.startMs <= targetMs) matched = cue;
    else break;
  }
  return matched?.text?.trim() || '';
});

function quoteCurrentCue() {
  if (!activeCueText.value) return;
  const prefix = `> ${activeCueText.value}\n`;
  note.value = (note.value.trim() ? `${prefix}${note.value}` : prefix).slice(0, bookmarkNoteLimit);
  void nextTick(() => input.value?.focus({ preventScroll: true }));
}

function buildTitleLookup(): BookmarkTitleLookup {
  const albumTitles: Record<string, string> = { [String(props.album.id)]: props.album.title };
  const trackTitles: Record<string, string> = { [String(props.chapter.id)]: props.chapter.title };
  for (const item of library.saved) albumTitles[String(item.id)] = item.title;
  for (const item of library.history) {
    albumTitles[String(item.album.id)] = item.album.title;
    trackTitles[String(item.chapter.id)] = item.chapter.title;
  }
  return { albumTitles, trackTitles };
}

async function copyMarkdownNotes() {
  const md = bookmarks.formatMarkdown(buildTitleLookup());
  if (!md) { library.notify('暂无可复制的书签笔记。'); return; }
  try {
    await navigator.clipboard.writeText(md);
    library.notify('已复制全部 Markdown 书签笔记');
  } catch {
    library.notify('复制失败，可改为导出 Markdown 文件。', { kind: 'error' });
  }
}

function exportMarkdownNotes() {
  if (!bookmarks.exportMarkdown(buildTitleLookup())) library.notify('Markdown 导出未完成，请检查浏览器下载权限。', { kind: 'error' });
  else library.notify('已导出 Markdown 书签笔记');
}

function reset() { form.value = null; editingId.value = ''; note.value = ''; deletingId.value = ''; message.value = ''; }
watch([() => props.album.id, () => props.chapter.id, () => bookmarks.revision], reset, { flush: 'sync' });
function focusForm() {
  formTrigger = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  void nextTick(() => { if (form.value) input.value?.focus({ preventScroll: true }); });
}
function closeForm() {
  reset();
  if (formTrigger?.isConnected) formTrigger.focus({ preventScroll: true });
  formTrigger = null;
}

function startAdd() {
  const position = player.captureBookmarkPosition(props.album.id, props.chapter.id);
  if (!canCapture.value || position === null) { message.value = '请先载入并收听这段声音，再标记当前时间。'; return; }
  reset();
  capturedPosition.value = position;
  formRevision.value = bookmarks.revision;
  form.value = 'add';
  focusForm();
}
function edit(item: ListeningBookmark) {
  reset();
  editingId.value = item.id;
  note.value = item.note;
  capturedPosition.value = item.positionSeconds;
  formRevision.value = bookmarks.revision;
  form.value = 'edit';
  focusForm();
}
function save() {
  if (!form.value) return;
  const saved = form.value === 'add'
    ? bookmarks.add(props.album.id, props.chapter.id, capturedPosition.value, note.value, formRevision.value)
    : bookmarks.update(editingId.value, note.value, formRevision.value);
  if (saved) { closeForm(); message.value = '书签已保存在当前浏览器。'; }
  else message.value = '保存失败或账号、书签已变化，请重试。';
}
function remove(item: ListeningBookmark) {
  const removed = bookmarks.remove(item.id, bookmarks.revision);
  deletingId.value = '';
  message.value = removed ? '已删除这条本地书签。' : '删除未完成，请重新检查当前书签。';
}
async function jump(item: ListeningBookmark) {
  if (!bookmarks.owner || props.chapter.locked || player.loading || jumping.value) return;
  jumping.value = true;
  try {
    if (current.value) {
      if (player.captureBookmarkPosition(props.album.id, props.chapter.id) === null) { message.value = '音频尚未就绪，请先播放后定位。'; return; }
      player.seek(item.positionSeconds);
      if (!player.playing) await player.toggle();
    } else {
      await player.playAlbum(props.album, [{ ...props.chapter, resumePosition: item.positionSeconds }]);
    }
  } finally { jumping.value = false; }
}
function exportBookmarks() {
  if (!bookmarks.exportJson()) library.notify('书签导出未完成，请检查浏览器存储和下载权限。');
}
</script>

<template>
  <section class="listening-bookmarks" :aria-labelledby="headingId">
    <header><div><h2 :id="headingId"><AppIcon name="BookOpen" :size="18" />书签与笔记 <small>{{ items.length }}</small></h2><p>{{ scopeLabel }}，不会同步到云端。</p></div><button type="button" :disabled="!canCapture" @click="startAdd">标记当前时间</button></header>
    <p v-if="bookmarks.owner === null" role="status">正在确认登录身份，暂不可读写书签。</p>
    <p v-if="bookmarks.error" class="bookmark-error" role="alert">{{ bookmarks.error }} <button type="button" @click="bookmarks.reload">重新读取</button></p>
    <p v-if="!current && bookmarks.owner !== null && !chapter.locked" class="bookmark-hint">播放本曲后即可添加时间书签。</p>
    <p v-if="chapter.locked" class="bookmark-hint">解锁本曲后才能定位收听；已有笔记仍可查看与编辑。</p>
    <form v-if="form" class="bookmark-form" @submit.prevent="save">
      <label :for="inputId">{{ form === 'edit' ? '编辑笔记' : '添加笔记' }} · {{ formatTime(capturedPosition) }}</label>
      <textarea :id="inputId" ref="input" v-model="note" rows="3" :maxlength="bookmarkNoteLimit" placeholder="记下此刻想法（可留空）" />
      <div><button v-if="activeCueText" type="button" class="bookmark-quote-btn" @click="quoteCurrentCue"><AppIcon name="Quote" :size="13" />引用当前字幕句</button><small>{{ note.length }} / {{ bookmarkNoteLimit }}</small><button type="button" @click="closeForm">取消</button><button type="submit" :disabled="!bookmarks.writable">保存书签</button></div>
    </form>
    <p class="bookmark-status" role="status">{{ message }}</p>
    <ul v-if="items.length" class="bookmark-list">
      <li v-for="item in items" :key="item.id">
        <div class="bookmark-entry"><button type="button" class="bookmark-position" :aria-label="`从书签 ${formatTime(item.positionSeconds)} 收听`" :disabled="chapter.locked || player.loading || jumping || bookmarks.owner === null" @click="jump(item)"><AppIcon name="Play" :size="14" />{{ formatTime(item.positionSeconds) }}</button><p>{{ item.note || '未填写笔记' }}</p></div>
        <div class="bookmark-actions"><button type="button" :disabled="!bookmarks.writable" @click="edit(item)">编辑</button><button type="button" :disabled="!bookmarks.writable" @click="deletingId = item.id">删除</button></div>
        <div v-if="deletingId === item.id" class="bookmark-confirm"><span>删除此条本地书签？</span><button type="button" @click="deletingId = ''">取消</button><button type="button" :disabled="!bookmarks.writable" @click="remove(item)">确认删除</button></div>
      </li>
    </ul>
    <p v-else-if="bookmarks.owner !== null && !bookmarks.error" class="bookmark-hint">这段声音还没有本地书签。</p>
    <footer><span>仅保存时间与笔记；清除浏览器数据会丢失。</span><div class="bookmark-export-actions"><button type="button" :disabled="!bookmarks.writable || !bookmarks.records.length" @click="copyMarkdownNotes">复制 Markdown</button><button type="button" :disabled="!bookmarks.writable || !bookmarks.records.length" @click="exportMarkdownNotes">导出 Markdown</button><button type="button" :disabled="!bookmarks.writable || !bookmarks.records.length" @click="exportBookmarks">导出 JSON</button></div></footer>
  </section>
</template>

<style scoped>
.listening-bookmarks{margin:18px 0;padding:18px;border:1px solid var(--line);border-radius:12px;background:var(--surface-elevated);min-width:0}
.listening-bookmarks header,.bookmark-entry,.bookmark-actions,.bookmark-form>div,.bookmark-confirm,.listening-bookmarks footer{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
.listening-bookmarks header{justify-content:space-between;align-items:flex-start}.listening-bookmarks h2{display:flex;align-items:center;gap:8px;font-size:16px;margin:0}.listening-bookmarks h2 small{color:var(--muted);font-size:12px;font-variant-numeric:tabular-nums}
.listening-bookmarks header p,.bookmark-hint,.listening-bookmarks footer{color:var(--muted);font-size:12px;line-height:1.6}.listening-bookmarks header p{margin:6px 0}.listening-bookmarks button{color:var(--text);border:1px solid var(--line);border-radius:999px;min-height:36px;padding:6px 12px;font-size:12px;background:transparent}.listening-bookmarks button:hover:not(:disabled){background:var(--surface-overlay)}.listening-bookmarks button:disabled{opacity:.45;cursor:not-allowed}
.listening-bookmarks :is(button,textarea):focus-visible{outline:2px solid #fff;outline-offset:3px}.bookmark-form{display:grid;gap:10px;margin-top:12px}.bookmark-form label{font-size:13px;font-variant-numeric:tabular-nums}.bookmark-form textarea{width:100%;box-sizing:border-box;resize:vertical;min-height:80px;background:var(--surface-overlay);color:var(--text);border:1px solid var(--line);border-radius:8px;padding:10px;font:inherit}.bookmark-form small{color:var(--muted);margin-right:auto}.bookmark-error{color:var(--text);line-height:1.6}.bookmark-status{font-size:12px;color:var(--muted);margin:8px 0}.bookmark-status:empty{display:none}
.bookmark-list{list-style:none;padding:0;margin:12px 0}.bookmark-list>li{padding:12px 0;border-top:1px solid var(--line)}.bookmark-entry{align-items:flex-start;flex-wrap:nowrap}.bookmark-entry p{margin:6px 0;white-space:pre-wrap;overflow-wrap:anywhere;min-width:0;line-height:1.6;font-size:13px}.bookmark-position{flex-shrink:0;display:flex;align-items:center;gap:5px;font-variant-numeric:tabular-nums}.bookmark-actions{justify-content:flex-end;margin-top:8px}.bookmark-confirm{margin-top:12px;font-size:12px}.listening-bookmarks footer{border-top:1px solid var(--line);padding-top:12px;justify-content:space-between}.listening-bookmarks footer button{text-align:left}
.bookmark-quote-btn{display:inline-flex;align-items:center;gap:5px;border-color:var(--accent-line)!important;color:var(--primary)!important}
.bookmark-export-actions{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
@media(max-width:720px){.listening-bookmarks{padding:14px}.bookmark-entry{flex-wrap:wrap}.bookmark-entry p{flex-basis:100%}}
</style>
