<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import AppIcon from '../components/AppIcon.vue';
import AlbumShelf from '../components/AlbumShelf.vue';
import OfficialPlaylists from '../components/OfficialPlaylists.vue';
import CreatorSearchSection from '../components/CreatorSearchSection.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import AtmosphereImage from '../components/AtmosphereImage.vue';
import SoundscapeShelf from '../components/SoundscapeShelf.vue';
import { photoSoundscapes, type PhotoSoundscapeId } from '../data/soundscapes';
import { useAppearanceStore } from '../stores/appearance';
import { demoAlbums, demoChapters, rankedAlbums } from '../data/catalog';
import { albumsService } from '../api';
import type { SearchItemInterface } from '../api/search/interfaces';
import { useContentStore, toListeningAlbum } from '../stores/content';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { useListeningProgressStore } from '../stores/listeningProgress';
import { formatTime } from '../utils/storage';
import { demoAudioUrl, isDemoMode } from '../config';
import type { ListeningAlbum } from '../data/catalog';

const content = useContentStore();
const library = useLibraryStore();
const player = usePlayerStore();
const progress = useListeningProgressStore();
const router = useRouter();
const appearance = useAppearanceStore();
const heroSceneId = ref<PhotoSoundscapeId>(photoSoundscapes.find(scene => scene.id === appearance.scene)?.id || 'coastal-dusk');
const heroScene = computed(() => photoSoundscapes.find(scene => scene.id === heroSceneId.value)!);
function selectSoundscape(id: PhotoSoundscapeId) { heroSceneId.value = id; appearance.select(id); }
const activeCategory = ref<number | string>('');
onMounted(() => { void content.initialize(); });
const failedCovers = reactive(new Set<string>());
const featured = computed(() => content.albums[0]);
const activeCategoryName = computed(() => content.categoryOptions.find(item => item.id === activeCategory.value)?.name || '全部内容');
const isFeaturedCurrent = computed(() => Boolean(featured.value && player.chapter && String(player.album?.id) === String(featured.value.id)));
const featuredDisabled = computed(() => content.loading || !featured.value || Boolean(featured.value.demo && !demoAudioUrl));
const featuredLabel = computed(() => !featured.value?.demo ? '打开专辑收听' : !demoAudioUrl ? '未配置演示音源' : isFeaturedCurrent.value ? player.playing ? '暂停体验' : '继续体验' : '体验播放器');
const categoryShelf = computed(() => (isDemoMode
  ? activeCategory.value ? demoAlbums.filter(album => album.category === activeCategory.value) : demoAlbums
  : content.albums).slice(0, 5));
const categoryShelfSource = computed(() => isDemoMode
  ? '示例数据，仅展示货架布局，不代表真实推荐、热度或发布时间排序。'
  : `${activeCategoryName.value} · 分类搜索接口第 1 页，最多展示 5 项；没有额外的推荐分、标签或发布时间排序。`);

const rankingAlbums = ref<ListeningAlbum[]>([]);
const rankingLoading = ref(false);
const rankingError = ref('');
const rankingCategory = computed(() => content.categoryOptions.find(item => item.id === activeCategory.value) || content.categoryOptions[0]);
const rankingSource = computed(() => rankingCategory.value
  ? `${rankingCategory.value.name} · 播放榜累计指标顺序，展示前 5 项；榜单由服务端返回，不代表个性化推荐。`
  : '等待分类数据后读取服务端播放榜。');
let rankingVersion = 0;

async function loadRanking() {
  if (isDemoMode) return;
  const category = rankingCategory.value?.id;
  if (category === undefined) { rankingAlbums.value = []; rankingError.value = ''; return; }
  const version = ++rankingVersion;
  rankingLoading.value = true;
  rankingError.value = '';
  try {
    const response = await albumsService.findRankingList(Number(category), 'playStatNum');
    if (version !== rankingVersion) return;
    rankingAlbums.value = (response.data as SearchItemInterface[]).slice(0, 5).map(toListeningAlbum);
  } catch (failure) {
    if (version !== rankingVersion) return;
    rankingAlbums.value = [];
    rankingError.value = failure instanceof Error ? failure.message : '榜单暂时无法加载';
  } finally {
    if (version === rankingVersion) rankingLoading.value = false;
  }
}

watch(() => [rankingCategory.value?.id, content.categoryOptions.length], () => { void loadRanking(); });
onBeforeUnmount(() => { rankingVersion++; });

const continueAlbums = computed(() => {
  if (library.history.length) {
    return library.history
      .filter(record => !/^演示·/.test(record.album.title) && !/^演示片段\s/.test(record.chapter.title))
      .slice(0, 3)
      .map(record => record.album);
  }
  return isDemoMode ? demoAlbums.slice(0, 3) : [];
});

function selectCategory(id: number | string) { activeCategory.value = id; if (!isDemoMode) void content.loadCategory(id || undefined, { userInitiated: true }); }
function retryCategoryShelf() {
  if (!content.categoryOptions.length) void content.initialize();
  else void content.loadCategory(activeCategory.value || undefined);
}
function historyRecordFor(id: number | string) {
  return library.history.find(item => String(item.album.id) === String(id));
}
function progressRatioFor(id: number | string) {
  const record = historyRecordFor(id);
  return record && Number.isFinite(record.position) && Number.isFinite(record.chapter.duration) && record.chapter.duration > 0 ? Math.min(1, Math.max(0, record.position / record.chapter.duration)) : 0;
}
function hasValidCover(url?: string) { return Boolean(url && !failedCovers.has(url)); }
function markCoverFailed(url?: string) { if (url) failedCovers.add(url); }
function playFeatured() {
  if (!featured.value || featuredDisabled.value) return;
  if (!featured.value.demo) { void router.push(`/album/${featured.value.id}`); return; }
  if (isFeaturedCurrent.value) { void player.toggle(); return; }
  void player.playAlbum(featured.value, demoChapters(featured.value));
}
</script>

<template>
  <div class="discovery-page">
    <header class="disc-header"><div><span class="eyebrow">YOUR LISTENING SHELF</span><h1>为你发现</h1><p>今天想听点什么？挑选一段沉浸时光。</p></div><div class="disc-chips" role="group" aria-label="内容分类筛选"><button :class="{ 'is-selected': !activeCategory }" :aria-pressed="!activeCategory" @click="selectCategory('')">全部</button><button v-for="category in content.categoryOptions" :key="category.id" :class="{ 'is-selected': activeCategory === category.id }" :aria-pressed="activeCategory === category.id" @click="selectCategory(category.id)">{{ category.name }}</button></div></header>
    <div v-if="!isDemoMode && (player.restoredPending || progress.latest)" class="home-resume">
      <div><strong>继续收听</strong><p>{{ player.restoredPending ? player.chapter?.title : '上次收听位置' }} · {{ formatTime(player.restoredPending ? player.position : progress.latest?.positionSeconds || 0) }}</p></div>
      <button class="secondary-button" :disabled="player.loading || player.restoring || player.playing" @click="player.restoredPending ? player.toggle() : player.resumeLatest()"><AppIcon name="Play" :size="16" />{{ player.playing ? '正在播放' : '接着听' }}</button>
    </div>
    <div class="disc-feature-shell" :aria-busy="content.loading">
      <ContentSkeleton v-if="content.loading && !featured" variant="feature" label="正在加载精选内容" />
      <section v-else class="disc-hero" aria-labelledby="discovery-feature-title">
        <AtmosphereImage :scene="heroScene" :motion="appearance.motion" active priority />
        <div class="disc-hero-inner"><div class="disc-hero-copy"><span class="disc-feature-label"><AppIcon name="AudioLines" :size="15" />{{ heroScene.name }} · 原创声景</span><h2 id="discovery-feature-title">给日常，<br />留一点声景。</h2><p>把视线留给远处，把此刻交给声音。选择一张专辑，或先换一种喜欢的光线。</p><div class="disc-hero-actions"><button class="primary-button" :disabled="featuredDisabled" @click="playFeatured"><AppIcon :name="featured?.demo && isFeaturedCurrent && player.playing ? 'Pause' : featured?.demo ? 'Play' : 'ArrowRight'" :size="18" />{{ featuredLabel }}</button><RouterLink class="disc-secondary" to="/categories">探索内容<AppIcon name="ArrowRight" :size="16" /></RouterLink></div><div class="disc-scene-tabs" role="group" aria-label="首页声景，选择后同步收听背景"><button v-for="scene in photoSoundscapes" :key="scene.id" :aria-pressed="heroSceneId === scene.id" @click="selectSoundscape(scene.id)"><i :style="{ backgroundColor: scene.color }" aria-hidden="true"></i>{{ scene.name }}</button></div></div>
          <RouterLink v-if="featured" class="disc-hero-card" :to="`/album/${featured.id}`"><div class="disc-hero-art"><img v-if="hasValidCover(featured.cover)" :key="featured.cover" :src="featured.cover" :alt="featured.title" width="92" height="92" decoding="async" @error="markCoverFailed(featured.cover)" /><div v-else class="disc-art-fallback"><AppIcon name="BookOpen" :size="26" /></div></div><div class="disc-card-copy"><span class="disc-card-kicker">{{ featured.demo ? '示例专辑' : featured.category || '当前分类首项' }}</span><h3>{{ featured.title }}</h3><p>{{ featured.demo ? '演示内容 · 非真实业务数据' : featured.creator }}</p><span class="disc-card-link">查看专辑<AppIcon name="ArrowUpRight" :size="15" /></span></div></RouterLink>
        </div>
      </section>
    </div>
    <SoundscapeShelf :selected="heroSceneId" @select="selectSoundscape" />
    <section v-if="continueAlbums.length" class="disc-section"><header class="disc-section-head"><h2><AppIcon name="History" :size="18" />{{ library.history.length ? '接着上次，继续听' : '从这几本，开始一段旅程' }}</h2><RouterLink to="/history">{{ library.history.length ? '查看收听记录' : '你的收听记录' }}<AppIcon name="ChevronRight" :size="15" /></RouterLink></header><div class="disc-continue-grid"><RouterLink v-for="album in continueAlbums" :key="album.id" :to="`/album/${album.id}`" class="disc-continue-card"><div class="disc-continue-art"><img v-if="hasValidCover(album.cover)" :key="album.cover" :src="album.cover" :alt="album.title" width="58" height="58" loading="lazy" decoding="async" @error="markCoverFailed(album.cover)" /><div v-else class="disc-art-fallback"><AppIcon name="BookOpen" :size="20" /></div></div><div class="disc-card-copy"><strong>{{ album.title }}</strong><p>{{ historyRecordFor(album.id)?.chapter.title || '选择一个章节，开始收听' }}</p><span class="disc-progress" aria-hidden="true"><i :style="{ transform: `scaleX(${progressRatioFor(album.id)})` }" /></span></div><AppIcon name="ChevronRight" class="disc-continue-arrow" :size="17" /></RouterLink></div></section>
    <OfficialPlaylists />
    <AlbumShelf title="当前分类内容" icon="Headphones" :source="categoryShelfSource" :albums="categoryShelf" :loading="content.loading" :error="content.error" all-to="/categories" all-label="浏览全部分类" empty-title="这一分类暂时没有可展示的内容" empty-text="可以切换分类，或稍后重新加载。" @retry="retryCategoryShelf" />
    <AlbumShelf v-if="isDemoMode" title="示例榜单" icon="BarChart3" source="演示数据，仅展示榜单货架布局，不代表真实热度。" :albums="rankedAlbums" ranked all-to="/ranking" all-label="查看示例榜单" />
    <AlbumShelf v-else title="播放榜" icon="BarChart3" :source="rankingSource" :albums="rankingAlbums" :loading="rankingLoading" :error="rankingError" ranked all-to="/ranking" all-label="查看完整榜单" empty-title="当前分类暂时没有榜单数据" empty-text="榜单接口没有返回公开专辑，切换分类后再试。" @retry="loadRanking" />
    <CreatorSearchSection v-if="!isDemoMode" />
    <p class="disc-footnote">{{ isDemoMode ? '当前为离线体验，专辑与章节均为演示内容。收藏与收听记录仅保存在此浏览器。' : '内容由已配置的后端服务加载，实际播放与账号权限由服务端决定。' }}</p>
  </div>
</template>

<style scoped>
.home-resume { display:flex; justify-content:space-between; align-items:center; gap:16px; padding:14px 18px; background:var(--surface-elevated); border-radius:var(--radius-panel) }
.home-resume p { color:var(--muted); font-size:13px; font-variant-numeric:tabular-nums }
.discovery-page{display:flex;flex-direction:column;gap:28px;max-width:1440px;min-width:0;margin-inline:auto}
.disc-header{display:flex;align-items:flex-end;justify-content:space-between;flex-wrap:wrap;gap:20px}.disc-header h1{margin-top:10px;font-size:clamp(28px,3vw,38px);letter-spacing:-.035em;line-height:1.15}.disc-header p{margin-top:10px;font-size:13px;color:var(--muted)}
.disc-chips{display:flex;flex-wrap:wrap;gap:8px;min-width:0;max-width:100%}.disc-chips button{min-height:34px;padding:6px 15px;border-radius:var(--radius-pill);background:var(--surface-elevated);color:var(--text);white-space:nowrap;font-size:12px;transition:background-color var(--motion-hover),color var(--motion-hover),transform var(--motion-press)}.disc-chips button:hover{background:var(--surface-hover)}.disc-chips button:active{transform:scale(.96)}.disc-chips button.is-selected{background:var(--selected-bg);color:var(--selected-text)}
.disc-feature-shell{min-height:420px}.disc-feature-shell :deep(.sk-feature){min-height:420px}.disc-hero{position:relative;isolation:isolate;overflow:hidden;border-radius:var(--radius-panel);background:var(--input-bg);min-height:420px}.disc-hero-inner{position:relative;z-index:1;display:flex;align-items:center;justify-content:space-between;gap:28px;min-height:420px;padding:42px}.disc-hero-copy{flex:1;min-width:0;max-width:600px}.disc-feature-label{display:inline-flex;align-items:center;gap:7px;padding:5px 11px;border:1px solid #ffffff29;border-radius:var(--radius-pill);font-size:11px;background:#10171d4d;color:#fff}.disc-feature-label svg{color:#d6e7df}.disc-hero-copy h2{margin-top:18px;font-size:clamp(38px,4.2vw,62px);font-weight:800;letter-spacing:-.055em;line-height:1.16}.disc-hero-copy p{max-width:380px;margin-top:14px;font-size:13px;line-height:1.85;color:#ffffffc4}.disc-hero-actions{display:flex;align-items:center;flex-wrap:wrap;gap:12px;margin-top:22px}.disc-hero-actions .primary-button,.disc-secondary{min-height:44px;border-radius:var(--radius-pill)}.disc-secondary{display:inline-flex;align-items:center;gap:8px;padding:0 18px;border:1px solid #ffffff40;font-size:12px;background:#10171d61;color:#fff}.disc-secondary:hover{background:var(--surface-hover)}
.disc-hero-card{display:flex;align-items:center;align-self:flex-end;gap:16px;width:312px;flex-shrink:0;padding:16px;border:1px solid #ffffff24;border-radius:var(--radius-lg);background:#161c20d9;box-shadow:var(--shadow-card);transition:background-color var(--motion-hover)}.disc-hero-card:hover{background:var(--surface-elevated)}.disc-hero-art{width:92px;aspect-ratio:1;flex-shrink:0;border-radius:var(--radius-md);overflow:hidden;background:var(--surface-hover)}.disc-hero-art img,.disc-continue-art img{width:100%;height:100%;object-fit:cover}.disc-art-fallback{display:grid;place-items:center;width:100%;height:100%;color:var(--subdued);background:var(--surface-hover)}.disc-card-copy{flex:1;min-width:0}.disc-card-kicker{display:block;color:var(--muted);font-size:10px}.disc-card-copy h3{display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;margin:6px 0;font-size:14px;font-weight:700;line-height:1.5;overflow-wrap:anywhere}.disc-card-copy>p,.disc-card-copy>strong{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.disc-card-copy>p{margin-top:5px;color:var(--muted);font-size:11px}.disc-card-copy>strong{font-size:13px;font-weight:650}.disc-card-link{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-top:14px;font-size:11px;color:var(--text)}
.disc-section{display:flex;flex-direction:column;gap:18px;min-width:0}.disc-section-head{display:flex;align-items:flex-end;justify-content:space-between;gap:16px}.disc-section-head h2{display:flex;align-items:center;gap:8px;font-size:clamp(18px,2vw,22px);font-weight:750;letter-spacing:-.025em}.disc-section-head h2 svg{color:var(--primary);flex-shrink:0}.disc-section-head p{margin-top:7px;color:var(--muted);font-size:12px}.disc-section-head>a{display:inline-flex;align-items:center;gap:4px;flex-shrink:0;font-size:12px;color:var(--muted)}.disc-section-head>a:hover{color:var(--text)}
.disc-continue-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:14px}.disc-continue-card{display:flex;align-items:center;gap:12px;min-width:0;padding:12px;border-radius:var(--radius-lg);background:var(--surface-elevated);transition:background-color var(--motion-hover)}.disc-continue-card:hover{background:var(--surface-hover)}.disc-continue-art{width:58px;aspect-ratio:1;flex-shrink:0;overflow:hidden;border-radius:var(--radius-sm)}.disc-continue-arrow{flex-shrink:0;color:var(--muted)}.disc-progress{display:block;height:3px;margin-top:10px;border-radius:var(--radius-pill);background:var(--border-default);overflow:hidden}.disc-progress>i{display:block;width:100%;height:100%;transform-origin:left center;background:var(--primary)}
.disc-footnote{padding-top:18px;border-top:1px solid var(--border-subtle);color:var(--subdued);font-size:11px;line-height:1.85}.discovery-page :is(button,a):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
.disc-scene-tabs{display:flex;flex-wrap:wrap;gap:8px;margin-top:30px}.disc-scene-tabs button{display:flex;align-items:center;gap:7px;min-height:32px;padding:6px 10px;border:1px solid #ffffff26;border-radius:20px;background:#0d141954;color:#ffffffc2;font-size:10px}.disc-scene-tabs i{width:7px;height:7px;border-radius:50%}.disc-scene-tabs button[aria-pressed=true]{background:#f4f0e7;color:#1d2327;border-color:transparent}.disc-scene-tabs button:hover{border-color:#ffffffb0}
@media(max-width:720px){.disc-hero-inner{flex-direction:column;align-items:flex-start;justify-content:center}.disc-hero-card{width:100%}}
@media(max-width:720px){.disc-header>div:first-child{width:100%}.disc-chips{width:100%;flex-wrap:nowrap;overflow-x:auto;padding-bottom:5px;scrollbar-width:none}.disc-chips::-webkit-scrollbar{display:none}.disc-feature-shell,.disc-feature-shell :deep(.sk-feature),.disc-hero{min-height:540px}.disc-hero-inner{min-height:540px;padding:24px 18px;gap:24px}.disc-hero-copy h2{font-size:34px}.disc-hero-actions{gap:10px}.disc-hero-actions .primary-button,.disc-secondary{padding-inline:14px;font-size:12px}.disc-continue-grid{grid-template-columns:1fr}.disc-section-head{flex-wrap:wrap;gap:10px}.disc-hero-art{width:76px}.disc-hero-card{padding:14px}.disc-feature-shell :deep(.sk-feature){flex-direction:column;align-items:flex-start;justify-content:center}.disc-feature-shell :deep(.sk-feature .sk-copy){flex:0;width:100%}}
@media(prefers-reduced-motion:reduce){.disc-chips button,.disc-hero-card,.disc-continue-card{transition:none}.disc-chips button:active{transform:none}}
@media(min-width:721px){.disc-header p{font-size:14px;line-height:1.65}.disc-chips button{font-size:14px;transition:background-color var(--dur-base) var(--ease-spotify),color var(--dur-base) var(--ease-spotify)}.disc-hero{border-radius:var(--radius-panel)}.disc-hero-card{border:0;border-radius:var(--radius-card);background:var(--surface-elevated);box-shadow:none}.disc-secondary{background:var(--surface-elevated);font-size:14px}.disc-section-head h2{font-size:24px;font-weight:700;line-height:1.3;letter-spacing:-.02em}.disc-section-head h2 svg{color:var(--muted)}.disc-section-head>a{font-size:14px}.disc-continue-card{border-radius:var(--radius-card)}.discovery-page :is(button,a):focus-visible{outline-offset:2px}}
@media(min-width:721px){
  .disc-continue-grid{grid-template-columns:repeat(3,minmax(0,1fr))}
  .disc-continue-card{display:grid;grid-template-columns:minmax(0,1fr) auto;align-content:start;gap:10px}
  .disc-continue-art{grid-column:1/-1}
  .disc-card-copy{min-width:0}
  .disc-continue-arrow{margin-left:auto}
  @container main-canvas (max-width:1020px){.disc-hero-card{width:272px}}
  @container main-canvas (max-width:850px){.disc-header{flex-wrap:wrap;gap:16px}.disc-feature-shell,.disc-feature-shell :deep(.sk-feature),.disc-hero,.disc-hero-inner{min-height:480px}.disc-hero-inner{flex-direction:column;align-items:stretch;justify-content:center;gap:24px}.disc-hero-copy{max-width:100%;width:auto}.disc-hero-card{width:100%;align-self:stretch}}
  @container main-canvas (max-width:780px){.disc-continue-grid{grid-template-columns:repeat(2,minmax(0,1fr))}}
  @container main-canvas (max-width:500px){.disc-continue-grid{grid-template-columns:minmax(0,1fr)}.disc-hero-inner{padding:24px}.disc-scene-tabs{flex-wrap:wrap}.disc-section-head{flex-wrap:wrap;gap:10px}}
}
</style>
