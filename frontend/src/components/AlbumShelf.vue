<script setup lang="ts">
import { useId } from 'vue';
import type { ListeningAlbum } from '../data/catalog';
import AlbumCard from './AlbumCard.vue';
import AppIcon from './AppIcon.vue';
import ContentSkeleton from './ContentSkeleton.vue';

withDefaults(defineProps<{
  title: string; icon?: string; source: string; albums: ListeningAlbum[];
  loading?: boolean; error?: string; ranked?: boolean; emptyTitle?: string; emptyText?: string; allTo?: string; allLabel?: string;
}>(), { icon: 'Headphones', loading: false, ranked: false, emptyTitle: '暂时没有可展示的内容', emptyText: '稍后再来看看。' });
defineEmits<{ retry: [] }>();
const headingId = useId();
</script>

<template>
  <section class="album-shelf" :aria-labelledby="headingId">
    <header class="album-shelf-head"><div><h2 :id="headingId"><AppIcon :name="icon" :size="18" />{{ title }}</h2><p>{{ source }}</p></div><RouterLink v-if="allTo" :to="allTo">{{ allLabel || '查看全部' }}<AppIcon name="ArrowRight" :size="15" /></RouterLink></header>
    <ContentSkeleton v-if="loading" variant="cards" :count="5" label="正在读取货架内容" />
    <div v-else-if="error" class="album-shelf-error" role="status"><AppIcon name="CircleAlert" :size="20" /><div><h3>货架暂时无法加载</h3><p>{{ error }}</p></div><button class="secondary-button" @click="$emit('retry')">重新加载</button></div>
    <div v-else-if="albums.length" class="album-shelf-grid"><div v-for="(album, index) in albums" :key="album.id" class="album-shelf-item" :class="{ 'is-ranked': ranked }"><span v-if="ranked" class="album-shelf-rank" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span><AlbumCard :album="album" /></div></div>
    <div v-else class="album-shelf-empty"><AppIcon name="BookOpen" :size="28" /><div><h3>{{ emptyTitle }}</h3><p>{{ emptyText }}</p></div></div>
  </section>
</template>

<style scoped>
.album-shelf{display:flex;flex-direction:column;gap:18px;min-width:0}.album-shelf-head{display:flex;align-items:flex-end;justify-content:space-between;gap:16px}.album-shelf-head>div{min-width:0}.album-shelf-head h2{display:flex;align-items:center;gap:8px;font-size:var(--text-section);font-weight:700;letter-spacing:-.02em;line-height:1.3}.album-shelf-head h2 :deep(svg){color:var(--muted);flex-shrink:0}.album-shelf-head p{color:var(--muted);font-size:12px;line-height:1.7;margin-top:7px}.album-shelf-head>a{display:inline-flex;align-items:center;gap:4px;flex-shrink:0;font-size:14px;color:var(--muted)}.album-shelf-head>a:hover{color:var(--text)}.album-shelf-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,172px),1fr));gap:22px 16px;min-width:0}.album-shelf-item{min-width:0}.album-shelf-rank{display:block;margin-bottom:10px;padding-inline:6px;color:var(--muted);font-size:24px;font-weight:800;letter-spacing:-.04em;font-variant-numeric:tabular-nums}.album-shelf-empty{display:flex;align-items:center;gap:14px;padding:20px;border:1px solid var(--line);border-radius:var(--radius-panel);color:var(--muted);background:var(--surface-elevated)}.album-shelf-empty h3{color:var(--text);font-size:14px}.album-shelf-empty p{font-size:12px;line-height:1.7;margin-top:5px}.album-shelf :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}
.album-shelf-error{display:flex;align-items:center;flex-wrap:wrap;gap:14px;padding:20px;border:1px solid var(--line);border-radius:var(--radius-panel);color:var(--muted);background:var(--surface-elevated)}.album-shelf-error>div{flex:1;min-width:180px}.album-shelf-error h3{color:var(--text);font-size:14px}.album-shelf-error p{font-size:12px;line-height:1.7;margin-top:5px}.album-shelf-error button{flex-shrink:0}
@media(min-width:721px){
  .album-shelf{--shelf-columns:5}
  .album-shelf-grid,.album-shelf :deep(.sk-cards.album-grid){grid-template-columns:repeat(var(--shelf-columns),minmax(0,1fr));gap:22px 16px}
  @container main-canvas (max-width:1020px){.album-shelf{--shelf-columns:4}}
  @container main-canvas (max-width:780px){.album-shelf{--shelf-columns:3}}
  @container main-canvas (max-width:540px){.album-shelf{--shelf-columns:2}}
}
@media(max-width:720px){.album-shelf-head{flex-wrap:wrap;gap:10px}.album-shelf-grid{grid-template-columns:repeat(2,minmax(0,1fr));gap:20px 12px}}
</style>
