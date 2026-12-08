<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { usePlaylistsStore, playlistItemKey } from '../stores/playlists';
import AppIcon from './AppIcon.vue';
import SearchSuggestionArtwork from './SearchSuggestionArtwork.vue';
const lists = usePlaylistsStore();
const route = useRoute();
const router = useRouter();
const active = computed(() => lists.playlists.find(list => list.id === route.query.playlist));
const rename = ref('');
const deleting = ref(false);
watch(active, value => { rename.value = value?.name || ''; deleting.value = false; });
function remove() { if (active.value && lists.remove(active.value.id)) { const query = { ...route.query }; delete query.playlist; void router.replace({ path: route.path, query }); } }
</script>
<template>
  <section class="custom-playlists" aria-labelledby="custom-playlists-heading"><header><div><h2 id="custom-playlists-heading"><AppIcon name="ListMusic" :size="22" />自定义歌单</h2><p>{{ lists.scopeLabel }} · 收藏单曲或专辑时可同时选择多个歌单</p></div><button class="secondary-button" :disabled="!lists.scope" @click="lists.chooseCreate"><AppIcon name="Plus" :size="16" />新建歌单</button></header>
    <p v-if="lists.error" class="soft-note" role="alert">{{ lists.error }} <button @click="lists.reload">重新读取</button></p>
    <nav class="playlist-tabs" aria-label="自定义歌单"><RouterLink v-for="list in lists.playlists" :key="list.id" :to="{ path: '/library', query: { ...route.query, playlist: list.id } }" :aria-current="active?.id === list.id ? 'page' : undefined"><AppIcon name="ListMusic" :size="17" /><span>{{ list.name }}</span><small>{{ list.items.length }}</small></RouterLink></nav>
    <p v-if="!lists.playlists.length && !lists.error" class="playlist-empty">为通勤、夜读或喜欢的声音留一张歌单。它不会改变默认书架或购买权益。</p>
    <template v-if="active"><div class="playlist-manage"><form @submit.prevent="lists.rename(active.id, rename)"><input v-model="rename" aria-label="修改当前歌单名称" maxlength="60" required /><button class="text-link" :disabled="!rename.trim() || rename.trim() === active.name">保存名称</button></form><button class="text-link" @click="deleting = !deleting">删除歌单</button></div><div v-if="deleting" class="soft-note" role="alert">仅删除此歌单，不删除音频、默认收藏或购买记录。<button @click="deleting = false">取消</button> <button @click="remove">确认删除</button></div>
      <div class="playlist-entries"><article v-for="item in active.items" :key="playlistItemKey(item)"><RouterLink :to="`/${item.kind === 'track' ? 'track' : 'album'}/${encodeURIComponent(item.id)}`"><SearchSuggestionArtwork :cover="item.cover" /><span><strong>{{ item.title }}</strong><small>{{ item.kind === 'track' ? '单曲' : '专辑' }} · {{ item.creator }}</small></span></RouterLink><button class="icon-button" :aria-label="`从${active.name}移除${item.title}`" @click="lists.removeItem(active.id, playlistItemKey(item))"><AppIcon name="X" :size="17" /></button></article></div><p v-if="!active.items.length" class="playlist-empty">歌单还是空的。点击专辑卡片或播放器的收藏按钮，将喜欢的内容放进来。</p>
    </template><p v-else-if="route.query.playlist && !lists.error" class="playlist-empty">此歌单在当前账号的浏览器记录中不存在，请选择其他歌单。</p>
  </section>
</template>
<style scoped>
.custom-playlists{display:grid;gap:18px;padding:24px 0;border-bottom:1px solid var(--line)}.custom-playlists>header{display:flex;gap:16px;align-items:center;justify-content:space-between;flex-wrap:wrap}.custom-playlists h2{display:flex;align-items:center;gap:10px;font-size:24px}.custom-playlists header p,.playlist-empty{font-size:12px;color:var(--muted);line-height:1.8;margin-top:8px}.custom-playlists header button{display:flex;align-items:center;gap:6px}.playlist-tabs{display:flex;flex-wrap:wrap;gap:8px}.playlist-tabs a{display:flex;align-items:center;gap:8px;padding:10px 14px;border-radius:var(--radius-pill);background:var(--surface-elevated);font-size:13px;max-width:100%}.playlist-tabs a>span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.playlist-tabs small{opacity:.65}.playlist-tabs [aria-current=page]{background:var(--selected-bg);color:var(--selected-text)}.playlist-manage,.playlist-manage form{display:flex;align-items:center;gap:12px;flex-wrap:wrap}.playlist-manage{justify-content:space-between}.playlist-manage input{padding:9px 12px;max-width:100%;border:1px solid var(--border-interactive);border-radius:var(--radius-sm);background:var(--surface-base);color:var(--text);font:inherit;font-size:14px}.playlist-manage button{font-size:12px}.playlist-entries{display:grid;gap:4px}.playlist-entries article{display:flex;align-items:center;min-height:64px;gap:12px;padding:8px;border-radius:var(--radius-sm)}.playlist-entries article:hover,.playlist-entries article:focus-within{background:var(--row-hover)}.playlist-entries article>a{display:flex;align-items:center;gap:12px;flex:1;min-width:0}.playlist-entries article>a>span{min-width:0}.playlist-entries strong{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:14px}.playlist-entries small{display:block;color:var(--muted);font-size:12px;margin-top:4px}.custom-playlists button:disabled{opacity:.4}.custom-playlists :is(button,input,a):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
</style>
