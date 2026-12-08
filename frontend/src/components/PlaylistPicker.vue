<script setup lang="ts">
import { nextTick, ref, useId, watch } from 'vue';
import { usePlaylistsStore, playlistItemKey } from '../stores/playlists';
import { useLibraryStore } from '../stores/library';
import { useOverlay } from '../composables/useOverlay';
import AppIcon from './AppIcon.vue';
const lists = usePlaylistsStore();
const library = useLibraryStore();
const panel = ref<HTMLElement>();
const nameInput = ref<HTMLInputElement>();
const selected = ref<string[]>([]);
const name = ref('');
const observedRevision = ref(0);
const heading = useId();
const overlay = useOverlay({ open: () => lists.dialogOpen, close: lists.close, panel: () => panel.value, initialFocus: () => nameInput.value, modal: true, dismissOutside: true });
watch(() => lists.dialogOpen, visible => {
  if (!visible) return;
  lists.reload(); name.value = ''; observedRevision.value = lists.revision;
  const key = lists.target && playlistItemKey(lists.target);
  selected.value = lists.playlists.filter(list => key && list.items.some(item => playlistItemKey(item) === key)).map(list => list.id);
});
async function create() {
  const id = lists.create(name.value, lists.target ? observedRevision.value : undefined);
  if (!id) return;
  name.value = ''; observedRevision.value = lists.revision;
  if (lists.target) selected.value.push(id);
  else library.notify('自定义歌单已创建，仅保存在此浏览器');
  await nextTick(); nameInput.value?.focus();
}
function refresh() {
  if (!lists.reload()) return;
  observedRevision.value = lists.revision;
  const key = lists.target && playlistItemKey(lists.target);
  selected.value = lists.playlists.filter(list => key && list.items.some(item => playlistItemKey(item) === key)).map(list => list.id);
}
</script>
<template>
  <Teleport to="body"><Transition name="dialog"><div v-if="lists.dialogOpen" class="playlist-backdrop" :style="overlay.style.value" @click.self="overlay.close()">
    <section ref="panel" class="playlist-picker" role="dialog" aria-modal="true" :aria-labelledby="heading" tabindex="-1">
      <header><div><span class="eyebrow">YOUR LISTENING COLLECTION</span><h2 :id="heading">{{ lists.target ? '收藏到歌单' : '创建自定义歌单' }}</h2></div><button class="icon-button" aria-label="关闭歌单窗口" @click="overlay.close()"><AppIcon name="X" /></button></header>
      <p v-if="lists.target" class="playlist-target">{{ lists.target.kind === 'track' ? '单曲' : '专辑' }} · {{ lists.target.title }}</p>
      <p class="playlist-note">{{ lists.scopeLabel }}，不跨设备同步；添加歌单不会解锁付费内容。</p>
      <form class="playlist-create-form" @submit.prevent="create"><label class="sr-only" :for="`${heading}-name`">新歌单名称</label><input :id="`${heading}-name`" ref="nameInput" v-model="name" maxlength="60" placeholder="给新歌单起个名字" required /><button class="secondary-button" :disabled="!name.trim() || !lists.scope"><AppIcon name="Plus" :size="16" />创建</button></form>
      <p v-if="lists.error" class="soft-note" role="alert">{{ lists.error }} <button @click="refresh">重新读取</button></p>
      <p v-if="observedRevision !== lists.revision && lists.target" class="soft-note" role="status">歌单已发生变化，请重新读取并核对选择。<button @click="refresh">重新读取</button></p>
      <div class="playlist-options" role="group" aria-label="选择收藏歌单"><label v-for="list in lists.playlists" :key="list.id"><input v-if="lists.target" v-model="selected" type="checkbox" :value="list.id" /><AppIcon name="ListMusic" :size="22" /><span><strong>{{ list.name }}</strong><small>{{ list.items.length }} 项</small></span><AppIcon v-if="lists.target && selected.includes(list.id)" name="Check" :size="18" /></label><p v-if="!lists.playlists.length" class="playlist-note">还没有自定义歌单，先在上方创建一个。</p></div>
      <div v-if="lists.sourceAlbum && lists.target?.kind === 'album'" class="playlist-legacy"><span>原默认书架（此浏览器共享）</span><button class="text-link" @click="library.toggleSaved(lists.sourceAlbum)">{{ library.saved.some(item => String(item.id) === String(lists.sourceAlbum?.id)) ? '已收藏 · 移出默认书架' : '单独加入默认书架' }}</button></div>
      <footer><button class="secondary-button" @click="overlay.close()">{{ lists.target ? '取消' : '完成' }}</button><button v-if="lists.target" class="playlist-confirm" :disabled="Boolean(lists.error) || observedRevision !== lists.revision" @click="lists.saveMembership(selected, observedRevision)">保存选择<span v-if="selected.length"> · {{ selected.length }}</span></button></footer>
    </section>
  </div></Transition></Teleport>
</template>
<style scoped>
.playlist-backdrop{position:fixed;inset:0;display:grid;place-items:center;padding:20px;background:var(--scrim)}.playlist-picker{width:min(480px,100%);max-height:calc(100dvh - 40px);display:flex;flex-direction:column;gap:18px;padding:28px;background:var(--surface-overlay);border-radius:var(--radius-dialog);box-shadow:var(--shadow-dialog);overflow:auto}.playlist-picker header,.playlist-picker footer,.playlist-create-form{display:flex;align-items:center;gap:12px}.playlist-picker header>div{flex:1}.playlist-picker h2{font-size:26px;line-height:1.3;margin-top:8px}.playlist-target{font-size:14px;overflow-wrap:anywhere}.playlist-note{color:var(--muted);font-size:12px;line-height:1.7}.playlist-create-form input{flex:1;min-width:0;padding:12px;border:1px solid var(--border-interactive);border-radius:var(--radius-sm);background:var(--surface-base);color:var(--text);font:inherit;font-size:14px}.playlist-create-form button{display:flex;align-items:center;gap:4px;flex-shrink:0}.playlist-options{display:grid;gap:6px;max-height:300px;overflow:auto;overscroll-behavior:contain}.playlist-options label{display:flex;align-items:center;gap:12px;padding:12px;border-radius:var(--radius-sm);cursor:pointer;transition:background-color var(--motion-fast)}.playlist-options label:hover,.playlist-options label:focus-within{background:var(--row-hover)}.playlist-options label>span{flex:1;min-width:0}.playlist-options strong{display:block;font-size:14px;overflow-wrap:anywhere}.playlist-options small{display:block;font-size:12px;color:var(--muted);margin-top:4px}.playlist-options input{width:18px;height:18px;accent-color:var(--text)}.playlist-legacy{display:flex;flex-wrap:wrap;gap:8px;justify-content:space-between;border-top:1px solid var(--line);padding-top:16px;font-size:12px;color:var(--muted)}.playlist-picker footer{justify-content:flex-end}.playlist-confirm{padding:12px 22px;border-radius:var(--radius-pill);background:var(--selected-bg);color:var(--selected-text);font-weight:700}.playlist-picker button:disabled{opacity:.4;cursor:not-allowed}.playlist-picker :is(button,input):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}@media(max-width:720px){.playlist-picker{padding:22px}.playlist-picker h2{font-size:23px}}@media(prefers-reduced-motion:reduce){.playlist-options label{transition:none}}
</style>
