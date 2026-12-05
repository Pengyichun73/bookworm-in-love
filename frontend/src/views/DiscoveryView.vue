<script setup lang="ts">
import { computed, ref } from 'vue';
import AlbumCard from '../components/AlbumCard.vue';
import AppIcon from '../components/AppIcon.vue';
import CreatorSearchSection from '../components/CreatorSearchSection.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import { demoAlbums, demoChapters, rankedAlbums, recommendations } from '../data/catalog';
import { useContentStore } from '../stores/content';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { isDemoMode } from '../config';

const content = useContentStore();
const library = useLibraryStore();
const player = usePlayerStore();
const activeCategory = ref<number | string>('');
const featured = computed(() => content.albums[0]);
const recommended = computed(() => {
  const source = isDemoMode ? recommendations : content.albums;
  return activeCategory.value && isDemoMode ? demoAlbums.filter(album => album.category === activeCategory.value).slice(0, 5) : source.slice(0, 5);
});
const continueAlbums = computed(() => library.history.length ? library.history.slice(0, 3).map(record => record.album) : isDemoMode ? demoAlbums.slice(0, 3) : []);

function selectCategory(id: number | string) { activeCategory.value = id; if (!isDemoMode) void content.loadCategory(id || undefined); }
function progressFor(id: number | string) {
  const record = library.history.find(item => item.album.id === id);
  return record?.chapter.duration ? Math.min(100, record.position / record.chapter.duration * 100) : 0;
}
function playFeatured() {
  if (!featured.value) return;
  if (featured.value.demo) void player.playAlbum(featured.value, demoChapters(featured.value));
  else library.notify('打开专辑后选择章节即可收听。');
}
</script>

<template>
  <section class="page-heading discovery-heading"><div><span class="eyebrow"><i></i>CURATED FOR YOU</span><h1>为你发现</h1><p>今天想听点什么？挑选一段沉浸时光。</p></div><div class="category-chips"><button :class="{ selected: !activeCategory }" @click="selectCategory('')">全部</button><button v-for="category in content.categoryOptions" :key="category.id" :class="{ selected: activeCategory === category.id }" @click="selectCategory(category.id)">{{ category.name }}</button></div></section>
  <ContentSkeleton v-if="content.loading && !featured" variant="feature" label="正在加载精选内容" />
  <section v-else class="editorial-feature">
    <div class="feature-copy"><span class="feature-label"><AppIcon name="AudioLines" :size="15" />本周编辑精选</span><h2>让好故事，<br class="small-break" />在耳边发生。</h2><p>从一本好书开始，给日常留一段只属于自己的时间。<br class="wide-break" />在声音里，重温文字的温度与生活的辽阔。</p><div class="feature-actions"><button class="primary-button" :disabled="!featured" @click="playFeatured"><AppIcon name="Play" :size="18" />开始收听</button><RouterLink class="secondary-button" :to="featured ? `/album/${featured.id}` : '/categories'">探索精选专辑<AppIcon name="ArrowRight" :size="17" /></RouterLink></div></div>
    <RouterLink v-if="featured" class="feature-album" :to="`/album/${featured.id}`"><img :src="featured.cover" :alt="featured.title" /><div><span class="tiny-label">{{ featured.demo ? '示例专辑' : featured.category || '精选专辑' }}</span><h3>{{ featured.title }}</h3><p>{{ featured.demo ? '演示内容 · 非真实业务数据' : featured.creator }}</p><span class="feature-preview"><AppIcon name="AudioLines" :size="15" />发现这本书<AppIcon name="ArrowUpRight" :size="16" /></span></div></RouterLink>
  </section>

  <p v-if="content.error" class="error-panel" role="status">{{ content.error }} <button @click="content.loadCategory()">重新加载</button></p>
  <section v-if="continueAlbums.length" class="content-section"><header class="section-heading"><h2><AppIcon name="History" :size="20" />{{ library.history.length ? '接着上次，继续听' : '从这几本，开始一段旅程' }}</h2><RouterLink to="/history">{{ library.history.length ? '查看收听记录' : '你的收听记录' }}<AppIcon name="ChevronRight" :size="15" /></RouterLink></header><div class="continue-grid"><RouterLink v-for="album in continueAlbums" :key="album.id" :to="`/album/${album.id}`" class="continue-card"><img :src="album.cover" :alt="album.title" /><div><strong>{{ album.title }}</strong><p>{{ library.history.find(record => record.album.id === album.id)?.chapter.title || '选择一个章节，开始收听' }}</p><span class="continue-line"><i :style="{ width: `${progressFor(album.id)}%` }"></i></span></div><span class="continue-play"><AppIcon name="Play" :size="16" /></span></RouterLink></div></section>

  <section class="content-section"><header class="section-heading"><div><h2><AppIcon name="Headphones" :size="20" />为你推荐的好声音</h2><p>编辑精选 · 让日常，多一点值得聆听的片刻</p></div><RouterLink to="/categories">探索全部<AppIcon name="ArrowRight" :size="17" /></RouterLink></header><ContentSkeleton v-if="content.loading" variant="cards" label="正在寻找好声音" /><div v-else class="album-grid"><AlbumCard v-for="album in recommended" :key="album.id" :album="album" /></div><div v-if="!content.loading && !recommended.length" class="empty-state"><AppIcon name="BookOpen" :size="34" /><h3>好故事正在路上</h3><p>这一分类暂时没有可展示的内容。</p></div></section>

  <section v-if="isDemoMode" class="content-section ranking-section"><header class="section-heading"><div><h2><AppIcon name="BarChart3" :size="20" />听见更多可能</h2><p>示例榜单 · 仅用于展示内容布局，不代表真实热度</p></div><RouterLink to="/ranking">查看示例榜单<AppIcon name="ChevronRight" :size="15" /></RouterLink></header><div class="ranking-grid"><RouterLink v-for="(album, index) in rankedAlbums" :key="album.id" class="ranking-card" :to="`/album/${album.id}`"><span class="rank-number">{{ String(index + 1).padStart(2, '0') }}</span><img :src="album.cover" :alt="album.title" /><div><span class="tiny-label">{{ album.category }} · 演示</span><h3>{{ album.title }}</h3><p>{{ album.creator }}</p></div><AppIcon name="ArrowUpRight" :size="18" /></RouterLink></div></section>
  <CreatorSearchSection v-if="!isDemoMode" />
  <p class="content-footnote">{{ isDemoMode ? '当前为离线体验，专辑与章节均为演示内容。收藏与收听记录仅保存在此浏览器。' : '内容由已配置的后端服务加载，实际播放与账号权限由服务端决定。' }}</p>
</template>
