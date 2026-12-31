<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { albumsService, user } from '../api';
import type { ProfileListen, ProfileOverview } from '../api/user/interfaces';
import { isDemoMode, studyEnabled } from '../config';
import StudyStatistics from '../components/StudyStatistics.vue';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { resolveMediaUrl } from '../utils/media';
import { formatTime } from '../utils/storage';
import type { ListeningAlbum } from '../data/catalog';
import AppIcon from '../components/AppIcon.vue';
import AlbumCard from '../components/AlbumCard.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import PersonalStatisticsScope from '../components/PersonalStatisticsScope.vue';
import MediaHeroBackdrop from '../components/MediaHeroBackdrop.vue';
import HeroMediaPicker, { type HeroMedia } from '../components/HeroMediaPicker.vue';
import { personalMetricCount, personalMetrics } from '../utils/personalStatistics';

const auth = useAuthStore();
const library = useLibraryStore();
const player = usePlayerStore();
const router = useRouter();
const overview = ref<ProfileOverview | null>(null);
const loading = ref(false);
const error = ref('');
const avatarFailed = ref(false);
const heroDraft = ref<HeroMedia>({ url: null, type: null });
const heroUploading = ref(false);
const heroSaving = ref(false);
const heroError = ref('');
watch(() => auth.profile, value => { heroDraft.value = { url: value?.heroBgUrl || null, type: value?.heroBgType || null }; }, { immediate: true });
async function saveHero() {
  if (heroUploading.value || heroSaving.value || !auth.isAuthenticated || isDemoMode) return;
  const owner = auth.profile?.id;
  heroSaving.value = true; heroError.value = '';
  try {
    await auth.updateProfile({ heroBgUrl: heroDraft.value.url, heroBgType: heroDraft.value.type });
    if (owner === auth.profile?.id) library.notify('个人主页背景已保存。');
  } catch (failure) { if (owner === auth.profile?.id) heroError.value = failure instanceof Error ? failure.message : '背景保存失败。'; }
  finally { heroSaving.value = false; }
}
const failedCovers = reactive(new Set<string>());
const resuming = ref<number | null>(null);
const loadedAt = ref<number | null>(null);
let spotlightFrame = 0;
function statSpotlight(event: PointerEvent) {
  if (event.pointerType !== 'mouse' || matchMedia('(prefers-reduced-motion:reduce)').matches) return;
  const target = event.currentTarget as HTMLElement;
  cancelAnimationFrame(spotlightFrame);
  spotlightFrame = requestAnimationFrame(() => {
    if (!target.isConnected) return;
    const bounds = target.getBoundingClientRect();
    target.style.setProperty('--stat-x', `${event.clientX - bounds.left}px`);
    target.style.setProperty('--stat-y', `${event.clientY - bounds.top}px`);
  });
}
onBeforeUnmount(() => cancelAnimationFrame(spotlightFrame));
let overviewController: AbortController | undefined;
let resumeController: AbortController | undefined;
let generation = 0;
const vipActive = computed(() => Boolean(auth.profile?.isVip && auth.profile.vipExpireTime && new Date(auth.profile.vipExpireTime).getTime() > Date.now()));
const metrics = personalMetrics;
const services = [
  { title: '我的已购', subtitle: '查看已购买的专辑与单曲', icon: 'Library', to: '/library?tab=purchases' },
  { title: '收听记录报告', subtitle: '账号快照、最近断点与统计覆盖', icon: 'BarChart3', to: '/listening-report' },
  { title: '会员权益', subtitle: '查看有效期与续费方案', icon: 'Headphones', to: '/membership' },
  { title: '我的订单', subtitle: '购买记录与订单状态', icon: 'BookOpen', to: '/orders' },
  { title: '余额钱包', subtitle: '账户余额和消费流水', icon: 'User', to: '/wallet' },
  { title: '我的创作', subtitle: '专辑、音频与发布管理', icon: 'Mic', to: '/studio' },
  { title: '账号资料', subtitle: '昵称、简介与登录密码', icon: 'Settings', to: '/settings?section=account' },
];
const works = computed<ListeningAlbum[]>(() => (overview.value?.publishedAlbums || []).map(album => ({
  id: album.id, title: album.albumTitle, cover: resolveMediaUrl(album.coverUrl || ''), count: album.includeTrackCount,
  creator: auth.profile?.nickname || '', creatorId: auth.profile?.id, category: '', description: '', demo: false,
  payType: album.payType, priceType: album.priceType || undefined,
})));

async function load() {
  const request = ++generation;
  overviewController?.abort(); resumeController?.abort(); resuming.value = null;
  const operation = new AbortController(); overviewController = operation; loadedAt.value = null;
  overview.value = null; error.value = ''; loading.value = false; avatarFailed.value = false;
  if (!auth.isAuthenticated || isDemoMode) return;
  loading.value = true;
  try {
    const response = await user.getProfileOverview({ signal: operation.signal, session: { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined } });
    if (request === generation) { overview.value = response.data; loadedAt.value = Date.now(); }
  } catch (failure) {
    if (request === generation) error.value = failure instanceof Error ? failure.message : '云端资料暂时无法读取';
  } finally { if (request === generation) loading.value = false; }
}

async function resume(item: ProfileListen) {
  if (!item.available) { library.notify('这段声音当前不可用，保留了你的历史进度。'); return; }
  if (resuming.value !== null) return;
  const request = generation;
  const operation = new AbortController(); resumeController = operation;
  resuming.value = item.trackId;
  try {
    const detail = (await albumsService.getTrackDetail(item.trackId, { signal: operation.signal, session: { token: auth.token, refreshToken: localStorage.getItem('refreshToken') || undefined } })).data;
    if (request !== generation || operation.signal.aborted) return;
    if (!detail.playable) { await router.push(`/track/${item.trackId}`); return; }
    if (String(player.chapter?.id) === String(item.trackId)) {
      if (!player.playing) await player.toggle();
      return;
    }
    const album: ListeningAlbum = { id: detail.albumId, title: detail.albumTitle,
      cover: resolveMediaUrl(detail.albumCoverUrl || ''), creator: '', category: '', description: detail.albumIntro || '', count: 0, demo: false };
    await player.playAlbum(album, [{ id: item.trackId, title: detail.trackTitle, duration: Number(detail.mediaDuration || 0),
      resumePosition: Math.max(0, Number(item.position || 0)), accessState: detail.accessState, accessLabel: detail.accessLabel }]);
  } catch (failure) { if (request === generation && !operation.signal.aborted) library.notify(failure instanceof Error ? failure.message : '这段声音暂时无法继续播放'); }
  finally { if (request === generation) { resuming.value = null; resumeController = undefined; } }
}

function metricValue(key: keyof ProfileOverview['counts']) {
  const count = loading.value ? null : personalMetricCount(overview.value, key);
  return count === null ? '—' : count.toLocaleString('zh-CN');
}
function progressRatio(item: ProfileListen) { const position = Number(item.position); const duration = Number(item.duration); return Number.isFinite(position) && Number.isFinite(duration) && duration > 0 ? Math.min(1, Math.max(0, position / duration)) : 0; }
function progressText(value: number | null) { return typeof value === 'number' && Number.isFinite(value) && value >= 0 ? formatTime(value) : '未知'; }
watch([() => auth.token, () => auth.profile?.id, () => auth.isAuthenticated], load, { immediate: true, flush: 'sync' });
onBeforeUnmount(() => { generation++; overviewController?.abort(); resumeController?.abort(); });
</script>

<template>
  <div class="personal-page">
    <header class="personal-hero">
      <MediaHeroBackdrop :url="auth.profile?.heroBgUrl" :type="auth.profile?.heroBgType" :cover="auth.profile?.avatarUrl" :album-id="auth.profile?.id" />
      <div class="personal-avatar"><img v-if="auth.profile?.avatarUrl && !avatarFailed" :src="resolveMediaUrl(auth.profile.avatarUrl)" alt="个人头像" width="152" height="152" decoding="async" @error="avatarFailed = true" /><AppIcon v-else name="User" :size="56" /></div>
      <div class="personal-identity"><span class="eyebrow">属于你的声音空间</span><h1>{{ auth.profile?.nickname || '欢迎，听众' }}</h1><p>{{ auth.profile?.intro || (auth.isAuthenticated ? '还没有填写简介，去账号资料里介绍一下自己。' : '登录后，接着上一次的声音。') }}</p><div class="personal-meta"><span v-if="vipActive" class="personal-vip"><AppIcon name="ShieldCheck" :size="14" />VIP 会员</span><span>{{ auth.isAuthenticated ? '同一账号的云端记录' : isDemoMode ? '离线展示 · 云端服务未连接' : '登录后同步云端记录' }}</span></div></div>
      <RouterLink v-if="auth.isAuthenticated" class="secondary-button personal-edit" to="/settings?section=account"><AppIcon name="Settings" :size="16" />账号资料</RouterLink>
    </header>
    <details v-if="auth.isAuthenticated && !isDemoMode" class="personal-background-settings"><summary>自定义主页背景</summary><HeroMediaPicker v-model="heroDraft" :disabled="heroSaving" :cover="auth.profile?.avatarUrl" :title="auth.profile?.nickname" @busy="heroUploading = $event" /><button type="button" class="secondary-button" :disabled="heroSaving || heroUploading" @click="saveHero">{{ heroSaving ? '正在保存…' : '保存主页背景' }}</button><p v-if="heroError" class="error-panel" role="alert">{{ heroError }}</p></details>
    <section v-if="!auth.isAuthenticated || isDemoMode" class="personal-guest"><AppIcon name="Headphones" :size="36" /><h2>把喜欢的声音，留给下一次</h2><p>{{ isDemoMode ? '当前为离线展示；本地书架仍保留在当前浏览器。' : '登录后查看自己的订阅、已购内容、云端进度和创作。' }}</p><RouterLink class="primary-button" to="/login">登录 / 注册<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
    <template v-else>
      <div v-if="error" class="error-panel" role="alert">{{ error }}<button class="text-link" @click="load">重新读取</button></div>
      <p v-if="overview?.unavailableSections.length" class="soft-note" role="status">部分云端记录暂不可用，未使用零值替代。<button class="text-link" @click="load">重试</button></p>
      <div class="personal-metrics" :aria-busy="loading"><RouterLink v-for="metric in metrics" :key="metric.key" :to="metric.to" @pointermove="statSpotlight"><span><AppIcon :name="metric.icon" :size="16" />{{ metric.title }}</span><strong>{{ metricValue(metric.key) }}</strong></RouterLink></div>
      <PersonalStatisticsScope :overview="overview" :loaded-at="loadedAt" :loading="loading" />
      <StudyStatistics v-if="studyEnabled" />
      <p class="personal-storage-note">这里展示账号的云端收听记录。前往我的书架可管理跨设备收藏。</p>
      <p v-if="!overview && !loading" class="soft-note">尚未取得云端资料，不能判断收听记录或作品是否为空。</p>
      <div v-if="overview || loading" class="personal-columns">
        <div class="personal-main">
          <section class="personal-section"><header><h2>继续收听</h2><button class="text-link" :disabled="loading" @click="load"><AppIcon :name="loading ? 'LoaderCircle' : 'RotateCw'" :size="14" :class="{ spin: loading }" />刷新</button></header>
            <ContentSkeleton v-if="loading" variant="rows" :count="3" label="正在读取云端进度" />
            <div v-else-if="!overview || overview.unavailableSections.includes('recentListens')" class="personal-section-empty">云端收听记录暂不可用或尚未读取。</div>
            <div v-else-if="!overview?.recentListens.length" class="personal-section-empty"><AppIcon name="AudioLines" :size="26" /><p>这里还没有收听记录</p><RouterLink to="/" class="text-link">发现一段好声音<AppIcon name="ArrowRight" :size="14" /></RouterLink></div>
            <div v-else class="personal-history"><article v-for="item in overview.recentListens" :key="item.trackId"><RouterLink class="personal-listen-cover" :to="`/track/${item.trackId}`"><img v-if="item.coverUrl && !failedCovers.has(item.coverUrl)" :src="resolveMediaUrl(item.coverUrl)" alt="" width="52" height="52" loading="lazy" decoding="async" @error="failedCovers.add(item.coverUrl)" /><AppIcon v-else name="Headphones" :size="22" /></RouterLink><RouterLink class="personal-listen-title" :to="`/track/${item.trackId}`"><strong>{{ item.title }}</strong><small>{{ item.albumTitle }}</small><span v-if="Number(item.duration) > 0 && item.position !== null" class="personal-progress" aria-hidden="true"><i :style="{ transform: `scaleX(${progressRatio(item)})` }"></i></span></RouterLink><span class="personal-time">{{ progressText(item.position) }} / {{ progressText(item.duration) }}</span><button class="personal-resume" :disabled="resuming !== null" :aria-label="`继续收听${item.title}`" @click="resume(item)"><AppIcon :name="resuming === item.trackId ? 'LoaderCircle' : 'Play'" :class="{ spin: resuming === item.trackId }" :size="19" /></button></article></div>
          </section>
          <section class="personal-section"><header><h2>我的公开作品</h2><RouterLink class="text-link" to="/studio">创作中心<AppIcon name="ArrowRight" :size="14" /></RouterLink></header><ContentSkeleton v-if="loading" variant="cards" :count="3" label="正在读取公开作品" /><div v-else-if="overview?.unavailableSections.includes('publishedAlbums')" class="personal-section-empty">作品资料暂不可用。</div><div v-else-if="!works.length" class="personal-section-empty"><AppIcon name="Mic" :size="26" /><p>为自己的声音留个位置</p><RouterLink to="/studio" class="text-link">开始创作<AppIcon name="ArrowRight" :size="14" /></RouterLink></div><div v-else class="personal-works"><AlbumCard v-for="album in works" :key="album.id" :album="album" /></div></section>
        </div>
        <aside class="personal-services"><h2>账号与服务</h2><nav aria-label="账号与服务"><RouterLink v-for="service in services" :key="service.to" :to="service.to"><AppIcon :name="service.icon" :size="22" /><span><strong>{{ service.title }}</strong><small>{{ service.subtitle }}</small></span><AppIcon name="ChevronRight" :size="16" /></RouterLink></nav><RouterLink v-if="works.length && auth.profile?.id" class="personal-public-link" :to="`/creator/${auth.profile.id}`">查看我的公开创作者主页<AppIcon name="ArrowUpRight" :size="15" /></RouterLink></aside>
      </div>
    </template>
  </div>
</template>

<style scoped>
.personal-hero{position:relative;isolation:isolate;overflow:hidden}.personal-hero>:not(.media-hero-backdrop){position:relative;z-index:1}.personal-background-settings{margin-bottom:24px;padding:16px;border:1px solid var(--border-subtle);border-radius:12px;background:var(--surface-base)}.personal-background-settings summary{font-size:14px;cursor:pointer}.personal-background-settings :is(summary,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
.personal-page{max-width:1440px;margin:auto;min-width:0}.personal-hero{display:flex;align-items:center;gap:28px;margin-bottom:28px;padding:36px;background:radial-gradient(ellipse at 85% 0,var(--surface-hover),transparent 70%),var(--input-bg);border-radius:var(--radius-panel)}.personal-avatar{width:152px;aspect-ratio:1;flex-shrink:0;border-radius:50%;display:grid;place-items:center;background:var(--surface-elevated);box-shadow:var(--shadow-card);overflow:hidden;color:var(--muted)}.personal-avatar img{width:100%;height:100%;object-fit:cover}.personal-identity{min-width:0;flex:1}.personal-identity h1{font-size:clamp(32px,4.5vw,68px);line-height:1.2;margin:12px 0 16px;overflow-wrap:anywhere}.personal-identity>p{font-size:13px;line-height:1.9;color:var(--muted);max-width:700px;white-space:pre-wrap;overflow-wrap:anywhere}.personal-meta{display:flex;flex-wrap:wrap;align-items:center;gap:12px;margin-top:16px;font-size:11px;color:var(--muted)}.personal-vip{display:flex;align-items:center;gap:5px;color:var(--primary)}.personal-edit{align-self:flex-start;white-space:nowrap}
.personal-metrics{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:14px}.personal-metrics>a{display:grid;gap:16px;border-radius:var(--radius-panel);background:var(--surface-elevated);padding:20px;transition:background-color var(--motion-hover)}.personal-metrics>a:hover{background:var(--surface-hover)}.personal-metrics span{display:flex;flex-wrap:wrap;align-items:center;gap:8px;font-size:12px;color:var(--muted)}.personal-metrics strong{font-size:30px;line-height:1;font-variant-numeric:tabular-nums}.personal-storage-note{font-size:11px;color:var(--muted);margin:16px 0 32px}.personal-columns{display:grid;grid-template-columns:minmax(0,1fr) 280px;gap:28px;align-items:start}.personal-main{min-width:0}.personal-section+.personal-section{margin-top:32px}.personal-section>header{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:14px;margin-bottom:18px}.personal-section h2,.personal-services h2{font-size:22px}.personal-section-empty{display:flex;flex-direction:column;align-items:flex-start;gap:14px;padding:26px;background:var(--surface-elevated);border-radius:var(--radius-panel);font-size:13px;color:var(--muted);line-height:1.8}
.personal-history{border-radius:var(--radius-panel);background:var(--surface-elevated);overflow:hidden}.personal-history>article{display:flex;gap:14px;align-items:center;padding:14px 16px}.personal-history>article:hover{background:var(--surface-hover)}.personal-listen-cover{width:52px;aspect-ratio:1;flex-shrink:0;display:grid;place-items:center;background:var(--surface-hover);border-radius:var(--radius-sm);overflow:hidden}.personal-listen-cover img{width:100%;height:100%;object-fit:cover}.personal-listen-title{min-width:0;flex:1}.personal-listen-title strong,.personal-listen-title small{display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.personal-listen-title strong{font-size:13px}.personal-listen-title small{font-size:11px;color:var(--muted);margin-top:6px}.personal-progress{display:block;width:min(220px,100%);height:3px;border-radius:3px;margin-top:9px;background:var(--border-default);overflow:hidden}.personal-progress i{display:block;width:100%;height:100%;background:var(--primary);transform-origin:left center}.personal-time{white-space:nowrap;font-size:11px;font-variant-numeric:tabular-nums;color:var(--muted)}.personal-resume{width:34px;height:34px;flex-shrink:0;display:grid;place-items:center;border:1px solid var(--border-default);border-radius:50%;color:var(--text)}.personal-resume:hover{border-color:var(--border-interactive);background:var(--surface-base)}.personal-resume:disabled{opacity:.45}.personal-works{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}
.personal-services{min-width:0}.personal-services h2{margin-bottom:18px}.personal-services nav{background:var(--surface-elevated);border-radius:var(--radius-panel);padding:6px}.personal-services nav>a{display:flex;align-items:center;gap:13px;padding:18px 12px;border-radius:var(--radius-md)}.personal-services nav>a:hover{background:var(--surface-hover)}.personal-services nav>a>svg{flex-shrink:0;color:var(--muted)}.personal-services nav>a>span{flex:1;min-width:0}.personal-services strong{display:block;font-size:13px}.personal-services small{display:block;font-size:10px;color:var(--muted);margin-top:7px;line-height:1.7}.personal-public-link{display:flex;gap:6px;align-items:center;font-size:11px;color:var(--muted);margin-top:18px;line-height:1.8}.personal-guest{padding:36px;display:flex;flex-direction:column;align-items:flex-start;gap:20px;border-radius:var(--radius-panel);background:var(--surface-elevated)}.personal-guest h2{font-size:28px}.personal-guest p{color:var(--muted);line-height:1.8;font-size:13px}.personal-page .text-link{display:inline-flex;gap:6px;align-items:center;font-size:12px}.personal-page .error-panel,.personal-page .soft-note{margin-bottom:20px}.personal-page .error-panel>button,.personal-page .soft-note>button{margin-left:12px}.personal-page :is(button,a):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:1100px){.personal-columns{grid-template-columns:minmax(0,1fr) 230px;gap:22px}.personal-metrics{gap:8px}.personal-metrics>a{padding:16px 12px}.personal-works{grid-template-columns:repeat(2,minmax(0,1fr))}.personal-edit{padding-inline:14px}}
@media(max-width:800px){.personal-columns{grid-template-columns:1fr}.personal-services{margin-top:10px}.personal-services nav{display:grid;grid-template-columns:1fr 1fr}.personal-metrics{grid-template-columns:repeat(3,minmax(0,1fr))}.personal-avatar{width:110px}.personal-hero{flex-wrap:wrap;padding:28px 24px;gap:20px}.personal-edit{margin-left:0}.personal-time{display:none}}
@media(max-width:720px){.personal-hero{padding:24px 18px;flex-direction:column;align-items:flex-start}.personal-avatar{width:88px}.personal-identity{width:100%}.personal-identity h1{font-size:32px}.personal-metrics{grid-template-columns:repeat(2,minmax(0,1fr))}.personal-metrics>a{padding:18px}.personal-metrics>a:last-child{grid-column:1/-1}.personal-services nav{grid-template-columns:1fr}.personal-storage-note{line-height:1.8}.personal-works{gap:12px}.personal-history>article{padding:12px;gap:10px}.personal-listen-cover{width:44px}.personal-section h2{font-size:22px}.personal-section-empty{padding:24px}.personal-guest{padding:28px 20px}}
@media(prefers-reduced-motion:reduce){.personal-metrics>a{transition:none}}
@media(min-width:721px){.personal-avatar{width:clamp(88px,12cqi,128px);box-shadow:none}.personal-identity h1{font-size:calc(clamp(30px,4.5cqi,64px) * var(--font-scale,1));letter-spacing:var(--heading-tracking,-.03em)}.personal-vip{border-radius:999px;background:var(--accent-soft);padding:5px 9px}.personal-metrics{grid-template-columns:repeat(5,minmax(0,1fr))}.personal-metrics>a{border:1px solid var(--border-subtle);animation:profile-card-enter var(--dur-slow) var(--ease-spotify) both}.personal-metrics>a:hover,.personal-metrics>a:focus-visible{border-color:var(--border-strong);background:radial-gradient(ellipse at 25% 0,#ffffff0b,transparent 70%),var(--surface-elevated)}.personal-metrics>a:nth-child(2){animation-delay:35ms}.personal-metrics>a:nth-child(3){animation-delay:70ms}.personal-metrics>a:nth-child(4){animation-delay:105ms}.personal-metrics>a:nth-child(5){animation-delay:140ms}.personal-columns{grid-template-columns:minmax(0,1fr) 280px}.personal-history>article{min-height:56px;padding:8px 12px}.personal-listen-cover{width:40px;border-radius:4px}.personal-resume{opacity:0;transition:opacity var(--dur-fast)}.personal-history>article:hover .personal-resume,.personal-history>article:focus-within .personal-resume{opacity:1}.personal-services strong{font-size:13.5px}.personal-services small,.personal-meta,.personal-time,.personal-listen-title small,.personal-storage-note{font-size:12px}}@container main-canvas (max-width:980px){.personal-metrics{grid-template-columns:repeat(3,minmax(0,1fr))}}@container main-canvas (max-width:780px){.personal-columns{grid-template-columns:1fr}}@container main-canvas (max-width:540px){.personal-metrics{grid-template-columns:repeat(2,minmax(0,1fr))}}@media(hover:none){.personal-resume{opacity:1}}@keyframes profile-card-enter{from{opacity:0;transform:translateY(5px)}to{opacity:1;transform:none}}@media(prefers-reduced-motion:reduce){.personal-metrics>a{animation:none}.personal-resume{transition:none}}
.personal-metrics>a:hover{background:radial-gradient(160px circle at var(--stat-x,25%) var(--stat-y,0px),#ffffff0c,transparent 75%),var(--surface-elevated)}
</style>
