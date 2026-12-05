<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { albumsService, user } from '../api';
import type { ProfileListen, ProfileOverview } from '../api/user/interfaces';
import { isDemoMode } from '../config';
import { useAuthStore } from '../stores/auth';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { resolveMediaUrl } from '../utils/media';
import { formatTime } from '../utils/storage';
import type { ListeningAlbum } from '../data/catalog';
import AppIcon from '../components/AppIcon.vue';
import AlbumCard from '../components/AlbumCard.vue';

const auth = useAuthStore();
const library = useLibraryStore();
const player = usePlayerStore();
const router = useRouter();
const overview = ref<ProfileOverview | null>(null);
const loading = ref(false);
const error = ref('');
const avatarFailed = ref(false);
const resuming = ref<number | null>(null);
let generation = 0;
const vipActive = computed(() => Boolean(auth.profile?.isVip && auth.profile.vipExpireTime && new Date(auth.profile.vipExpireTime).getTime() > Date.now()));
const metrics = [
  { key: 'subscriptions', title: '云端订阅', icon: 'Library', to: '/library?tab=remote' },
  { key: 'collections', title: '收藏声音', icon: 'Heart', to: '/activity?tab=collections' },
  { key: 'listeningRecords', title: '播放记录', icon: 'History', to: '/activity?tab=history' },
  { key: 'purchases', title: '已购内容', icon: 'ShieldCheck', to: '/library?tab=purchases' },
  { key: 'createdAlbums', title: '创作专辑', icon: 'Mic', to: '/studio' },
] as const;
const services = [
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
  overview.value = null; error.value = ''; loading.value = false; avatarFailed.value = false;
  if (!auth.isAuthenticated || isDemoMode) return;
  loading.value = true;
  try {
    const response = await user.getProfileOverview();
    if (request === generation) overview.value = response.data;
  } catch (failure) {
    if (request === generation) error.value = failure instanceof Error ? failure.message : '云端资料暂时无法读取';
  } finally { if (request === generation) loading.value = false; }
}

async function resume(item: ProfileListen) {
  if (!item.available) { library.notify('这段声音当前不可用，保留了你的历史进度。'); return; }
  if (resuming.value !== null) return;
  resuming.value = item.trackId;
  try {
    const detail = (await albumsService.getTrackDetail(item.trackId)).data;
    if (!detail.playable) { await router.push(`/track/${item.trackId}`); return; }
    if (String(player.chapter?.id) === String(item.trackId)) {
      if (!player.playing) await player.toggle();
      return;
    }
    const album: ListeningAlbum = { id: detail.albumId, title: detail.albumTitle,
      cover: resolveMediaUrl(detail.albumCoverUrl || ''), creator: '', category: '', description: detail.albumIntro || '', count: 0, demo: false };
    await player.playAlbum(album, [{ id: item.trackId, title: detail.trackTitle, duration: Number(detail.mediaDuration || 0),
      resumePosition: Math.max(0, Number(item.position || 0)), accessState: detail.accessState, accessLabel: detail.accessLabel }]);
  } catch (failure) { library.notify(failure instanceof Error ? failure.message : '这段声音暂时无法继续播放'); }
  finally { resuming.value = null; }
}

watch(() => auth.token, load, { immediate: true });
</script>

<template>
  <div class="personal-page">
    <header class="personal-hero">
      <div class="personal-avatar"><img v-if="auth.profile?.avatarUrl && !avatarFailed" :src="resolveMediaUrl(auth.profile.avatarUrl)" alt="个人头像" @error="avatarFailed = true" /><AppIcon v-else name="User" :size="56" /></div>
      <div class="personal-identity"><span class="eyebrow">属于你的声音空间</span><h1>{{ auth.profile?.nickname || '欢迎，听众' }}</h1><p>{{ auth.profile?.intro || (auth.isAuthenticated ? '还没有填写简介，去账号资料里介绍一下自己。' : '登录后，接着上一次的声音。') }}</p><div class="personal-meta"><span v-if="vipActive" class="personal-vip"><AppIcon name="ShieldCheck" :size="14" />VIP 会员</span><span>{{ auth.isAuthenticated ? '同一账号的云端记录' : isDemoMode ? '离线展示 · 云端服务未连接' : '登录后同步云端记录' }}</span></div></div>
      <RouterLink v-if="auth.isAuthenticated" class="secondary-button personal-edit" to="/settings?section=account"><AppIcon name="Settings" :size="16" />账号资料</RouterLink>
    </header>
    <section v-if="!auth.isAuthenticated || isDemoMode" class="personal-guest"><AppIcon name="Headphones" :size="36" /><h2>把喜欢的声音，留给下一次</h2><p>{{ isDemoMode ? '当前为离线展示；本地书架仍保留在当前浏览器。' : '登录后查看自己的订阅、已购内容、云端进度和创作。' }}</p><RouterLink class="primary-button" to="/login">登录 / 注册<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
    <template v-else>
      <div v-if="error" class="error-panel" role="alert">{{ error }}<button class="text-link" @click="load">重新读取</button></div>
      <p v-if="overview?.unavailableSections.length" class="soft-note" role="status">部分云端记录暂不可用，未使用零值替代。<button class="text-link" @click="load">重试</button></p>
      <div class="personal-metrics" :aria-busy="loading"><RouterLink v-for="metric in metrics" :key="metric.key" :to="metric.to"><span><AppIcon :name="metric.icon" :size="16" />{{ metric.title }}</span><strong>{{ loading ? '—' : overview?.counts[metric.key]?.toLocaleString() ?? '—' }}</strong></RouterLink></div>
      <p class="personal-storage-note">本地书架与本机收听历史独立保存；这里展示账号的云端记录。</p>
      <div class="personal-columns">
        <div class="personal-main">
          <section class="personal-section"><header><h2>继续收听</h2><button class="text-link" :disabled="loading" @click="load"><AppIcon :name="loading ? 'LoaderCircle' : 'RotateCw'" :size="14" :class="{ spin: loading }" />刷新</button></header>
            <div v-if="loading" class="personal-section-empty" role="status">正在读取云端进度…</div>
            <div v-else-if="overview?.unavailableSections.includes('recentListens')" class="personal-section-empty">云端收听记录暂不可用。</div>
            <div v-else-if="!overview?.recentListens.length" class="personal-section-empty"><AppIcon name="AudioLines" :size="26" /><p>这里还没有收听记录</p><RouterLink to="/" class="text-link">发现一段好声音<AppIcon name="ArrowRight" :size="14" /></RouterLink></div>
            <div v-else class="personal-history"><article v-for="item in overview.recentListens" :key="item.trackId"><RouterLink class="personal-listen-cover" :to="`/track/${item.trackId}`"><img v-if="item.coverUrl" :src="resolveMediaUrl(item.coverUrl)" alt="" loading="lazy" /><AppIcon v-else name="Headphones" :size="22" /></RouterLink><RouterLink class="personal-listen-title" :to="`/track/${item.trackId}`"><strong>{{ item.title }}</strong><small>{{ item.albumTitle }}</small><span class="personal-progress" aria-hidden="true"><i :style="{ width: `${Math.min(100, Math.max(0, Number(item.position || 0) / Math.max(1, Number(item.duration || 0)) * 100))}%` }"></i></span></RouterLink><span class="personal-time">{{ formatTime(Number(item.position || 0)) }} / {{ item.duration ? formatTime(Number(item.duration)) : '—' }}</span><button class="personal-resume" :disabled="resuming !== null" :aria-label="`继续收听${item.title}`" @click="resume(item)"><AppIcon :name="resuming === item.trackId ? 'LoaderCircle' : 'Play'" :class="{ spin: resuming === item.trackId }" :size="19" /></button></article></div>
          </section>
          <section class="personal-section"><header><h2>我的公开作品</h2><RouterLink class="text-link" to="/studio">创作中心<AppIcon name="ArrowRight" :size="14" /></RouterLink></header><div v-if="loading" class="personal-section-empty">正在读取作品…</div><div v-else-if="overview?.unavailableSections.includes('publishedAlbums')" class="personal-section-empty">作品资料暂不可用。</div><div v-else-if="!works.length" class="personal-section-empty"><AppIcon name="Mic" :size="26" /><p>为自己的声音留个位置</p><RouterLink to="/studio" class="text-link">开始创作<AppIcon name="ArrowRight" :size="14" /></RouterLink></div><div v-else class="personal-works"><AlbumCard v-for="album in works" :key="album.id" :album="album" /></div></section>
        </div>
        <aside class="personal-services"><h2>账号与服务</h2><nav aria-label="账号与服务"><RouterLink v-for="service in services" :key="service.to" :to="service.to"><AppIcon :name="service.icon" :size="22" /><span><strong>{{ service.title }}</strong><small>{{ service.subtitle }}</small></span><AppIcon name="ChevronRight" :size="16" /></RouterLink></nav><RouterLink v-if="works.length && auth.profile?.id" class="personal-public-link" :to="`/creator/${auth.profile.id}`">查看我的公开创作者主页<AppIcon name="ArrowUpRight" :size="15" /></RouterLink></aside>
      </div>
    </template>
  </div>
</template>

<style scoped>
.personal-page{max-width:1440px;margin:auto}.personal-hero{display:flex;align-items:center;gap:28px;margin:-28px -28px 28px;padding:48px 32px 40px;background:linear-gradient(160deg,#37463e,#202823 68%,#121212);border-radius:8px 8px 0 0}.personal-avatar{width:152px;height:152px;flex-shrink:0;border-radius:50%;display:grid;place-items:center;background:#ffffff0e;box-shadow:0 14px 40px #0004;overflow:hidden;color:#b3b3b3}.personal-avatar img{width:100%;height:100%;object-fit:cover}.personal-identity{min-width:0;flex:1}.personal-identity h1{font-size:clamp(32px,4.5vw,68px);line-height:1.2;margin:12px 0 16px;overflow-wrap:anywhere}.personal-identity>p{font-size:13px;line-height:1.9;color:var(--muted);max-width:700px;white-space:pre-wrap;overflow-wrap:anywhere}.personal-meta{display:flex;flex-wrap:wrap;align-items:center;gap:12px;margin-top:16px;font-size:11px;color:var(--muted)}.personal-vip{display:flex;align-items:center;gap:5px;color:var(--primary)}.personal-edit{align-self:flex-start;white-space:nowrap}.personal-metrics{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:14px}.personal-metrics>a{display:grid;gap:16px;border-radius:8px;background:var(--surface);padding:20px}.personal-metrics>a:hover{background:var(--raised)}.personal-metrics span{display:flex;align-items:center;gap:8px;font-size:12px;color:var(--muted)}.personal-metrics strong{font-size:30px;line-height:1;font-variant-numeric:tabular-nums}.personal-storage-note{font-size:11px;color:var(--muted);margin:16px 0 32px}.personal-columns{display:grid;grid-template-columns:minmax(0,1fr) 280px;gap:32px;align-items:start}.personal-main{min-width:0}.personal-section+ .personal-section{margin-top:36px}.personal-section>header{display:flex;align-items:center;justify-content:space-between;gap:16px;margin-bottom:18px}.personal-section h2,.personal-services h2{font-size:23px}.personal-section-empty{display:flex;flex-direction:column;align-items:flex-start;gap:14px;padding:30px;background:var(--surface);border-radius:8px;font-size:13px;color:var(--muted);line-height:1.8}.personal-history{border-radius:8px;background:var(--surface);overflow:hidden}.personal-history>article{display:flex;gap:14px;align-items:center;padding:13px 16px}.personal-history>article:hover{background:var(--raised)}.personal-listen-cover{width:52px;height:52px;flex-shrink:0;display:grid;place-items:center;background:var(--raised);border-radius:5px;overflow:hidden}.personal-listen-cover img{width:100%;height:100%;object-fit:cover}.personal-listen-title{min-width:0;flex:1}.personal-listen-title strong,.personal-listen-title small{display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.personal-listen-title strong{font-size:13px}.personal-listen-title small{font-size:11px;color:var(--muted);margin-top:6px}.personal-progress{display:block;width:min(220px,100%);height:3px;border-radius:3px;margin-top:9px;background:#ffffff18;overflow:hidden}.personal-progress i{display:block;height:100%;background:var(--primary)}.personal-time{white-space:nowrap;font-size:11px;font-variant-numeric:tabular-nums;color:var(--muted)}.personal-resume{width:34px;height:34px;flex-shrink:0;display:grid;place-items:center;border:1px solid #777;border-radius:50%;color:var(--text)}.personal-resume:hover{border-color:#fff;background:#ffffff14}.personal-resume:disabled{opacity:.45}.personal-works{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}.personal-services h2{margin-bottom:18px}.personal-services nav{background:var(--surface);border-radius:8px;padding:6px}.personal-services nav>a{display:flex;align-items:center;gap:13px;padding:19px 12px;border-radius:6px}.personal-services nav>a:hover{background:var(--raised)}.personal-services nav>a>svg:first-child{color:var(--muted);flex-shrink:0}.personal-services nav>a>span{flex:1;min-width:0}.personal-services strong{display:block;font-size:13px}.personal-services small{display:block;font-size:10px;color:var(--muted);margin-top:7px}.personal-public-link{display:flex;gap:6px;align-items:center;font-size:11px;color:var(--muted);margin-top:18px;line-height:1.8}.personal-guest{padding:48px 32px;display:flex;flex-direction:column;align-items:flex-start;gap:20px;border-radius:8px;background:var(--surface)}.personal-guest h2{font-size:28px}.personal-guest p{color:var(--muted);line-height:1.8;font-size:13px}.personal-page .text-link{display:inline-flex;gap:6px;align-items:center;font-size:12px}.personal-page .error-panel,.personal-page .soft-note{margin-bottom:20px}.personal-page .error-panel>button,.personal-page .soft-note>button{margin-left:12px}.personal-page :is(button,a):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:1100px){.personal-columns{grid-template-columns:minmax(0,1fr) 230px;gap:22px}.personal-metrics{gap:8px}.personal-metrics>a{padding:16px 12px}.personal-hero{margin:-24px -20px 24px}.personal-works{grid-template-columns:repeat(2,minmax(0,1fr))}.personal-edit{padding-inline:14px}}
@media(max-width:800px){.personal-columns{grid-template-columns:1fr}.personal-services{margin-top:10px}.personal-services nav{display:grid;grid-template-columns:1fr 1fr}.personal-metrics{grid-template-columns:repeat(3,minmax(0,1fr))}.personal-avatar{width:110px;height:110px}.personal-hero{flex-wrap:wrap;padding:32px 24px;gap:20px}.personal-edit{margin-left:130px}.personal-time{display:none}}
@media(max-width:720px){.personal-hero{margin:-22px -14px 24px;padding:28px 20px}.personal-avatar{width:88px;height:88px}.personal-identity h1{font-size:32px}.personal-edit{margin-left:108px}.personal-metrics{grid-template-columns:repeat(2,minmax(0,1fr))}.personal-metrics>a{padding:18px}.personal-metrics>a:last-child{grid-column:1/-1}.personal-services nav{grid-template-columns:1fr}.personal-storage-note{line-height:1.8}.personal-works{gap:12px}.personal-history>article{padding:12px;gap:10px}.personal-listen-cover{width:44px;height:44px}.personal-section h2{font-size:22px}.personal-section-empty{padding:24px}.personal-guest{padding:32px 24px}}
</style>
