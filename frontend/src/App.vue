<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from './components/AppIcon.vue';
import PlayerBar from './components/PlayerBar.vue';
import AiSupportDrawer from './components/AiSupportDrawer.vue';
import { useLibraryStore } from './stores/library';
import { useContentStore } from './stores/content';
import { useAuthStore } from './stores/auth';
import { isDemoMode } from './config';

const route = useRoute();
const router = useRouter();
const library = useLibraryStore();
const content = useContentStore();
const auth = useAuthStore();
const query = ref('');
const searchInput = ref<HTMLInputElement>();
const navigation = [{ label: '发现', to: '/', icon: 'Compass' }, { label: '分类', to: '/categories', icon: 'LayoutGrid' }, { label: '排行榜', to: '/ranking', icon: 'BarChart3' }];
const personal = [{ label: '我的书架', to: '/library', icon: 'Library' }, { label: '最近收听', to: '/history', icon: 'History' }, { label: '创作中心', to: '/studio', icon: 'Mic' }];
const mobileNavigation = [...navigation.slice(0, 2), personal[0], { label: '我的', to: '/profile', icon: 'User' }];

function searchContent() {
  void router.push({ path: '/search', query: query.value.trim() ? { q: query.value.trim() } : {} });
}

function handleKey(event: KeyboardEvent) {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') { event.preventDefault(); searchInput.value?.focus(); }
  if (event.key === 'Escape') library.loginOpen = false;
}

watch(() => route.fullPath, () => {
  document.title = `${String(route.meta.title || '发现')} · 恋上听书`;
  if (route.path === '/search') query.value = String(route.query.q || '');
}, { immediate: true });
onMounted(() => { void content.initialize(); void auth.initialize(); window.addEventListener('keydown', handleKey); });
onUnmounted(() => window.removeEventListener('keydown', handleKey));

function openAccountEntry() {
  if (auth.isAuthenticated) {
    void router.push('/profile');
  } else {
    void router.push({ path: '/login', query: route.path === '/login' || route.path === '/register' ? {} : { redirect: route.fullPath } });
  }
}

async function copyNoticeTrace() {
  const traceId = library.noticeTraceId;
  if (!traceId) return;
  try {
    await navigator.clipboard.writeText(traceId);
    if (library.noticeTraceId === traceId) library.notify('追溯号已复制');
  } catch {
    library.notify('复制失败，请手动选择追溯号复制。', { kind: 'error', traceId });
  }
}
</script>

<template>
  <a class="skip-link" href="#main-content">跳至主要内容</a>
  <aside class="sidebar">
    <RouterLink class="brand" to="/"><span class="brand-mark"><AppIcon name="Headphones" :size="24" /></span><span><strong>恋上听书</strong><small>BOOKWORM AUDIO</small></span></RouterLink>
    <div class="sidebar-groups">
      <section><span class="nav-label">发现内容</span><nav aria-label="发现导航"><RouterLink v-for="item in navigation" :key="item.to" :to="item.to" class="nav-item" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span></RouterLink></nav></section>
      <section><span class="nav-label">我的馆藏</span><nav aria-label="个人导航"><RouterLink v-for="item in personal" :key="item.to" :to="item.to" class="nav-item" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span><span v-if="item.to === '/library' && library.saved.length" class="nav-count">{{ library.saved.length }}</span></RouterLink></nav></section>
      <div class="sidebar-note"><span class="quiet-line"></span><p>留一点时间，<br />给好故事。</p><RouterLink to="/categories">寻找下一段旅程 <AppIcon name="ArrowUpRight" :size="14" /></RouterLink></div>
    </div>
    <button class="sidebar-account" @click="openAccountEntry">
      <span class="avatar"><img v-if="auth.profile?.avatarUrl" :src="auth.profile.avatarUrl" alt="" /><AppIcon v-else name="User" :size="18" /></span>
      <span>
        <strong>{{ auth.profile?.nickname || '登录 / 注册' }}</strong>
        <small>{{ auth.isAuthenticated ? (auth.profile?.username || auth.profile?.phoneMasked || '网页账号已登录') : (isDemoMode ? '离线体验 · 本地书架' : '网页账号与扫码登录') }}</small>
      </span>
      <AppIcon name="ChevronRight" :size="16" />
    </button>
  </aside>

  <header class="topbar">
    <RouterLink class="mobile-brand" to="/"><span class="brand-mark"><AppIcon name="Headphones" :size="20" /></span><strong>恋上听书</strong></RouterLink>
    <div class="history-controls"><button class="icon-button" aria-label="后退" @click="router.back()"><AppIcon name="ArrowLeft" :size="16" /></button><button class="icon-button" aria-label="前进" @click="router.forward()"><AppIcon name="ArrowRight" :size="16" /></button></div>
    <form class="global-search" role="search" @submit.prevent="searchContent"><AppIcon name="Search" :size="18" /><input ref="searchInput" v-model="query" aria-label="搜索专辑、声音或创作者" placeholder="搜索专辑、声音或创作者…" /><kbd>Ctrl K</kbd></form>
    <span class="mode-tag"><i></i>{{ isDemoMode ? '演示内容 · 离线体验' : '内容服务已配置' }}</span>
    <div class="topbar-actions"><button class="icon-button notification-button" aria-label="消息通知" @click="library.notify(isDemoMode ? '通知服务尚未连接。' : '通知功能暂未开放。')"><AppIcon name="Bell" :size="19" /></button><RouterLink class="icon-button" to="/settings" aria-label="设置"><AppIcon name="Settings" :size="19" /></RouterLink><button class="avatar" :aria-label="auth.isAuthenticated ? '查看个人中心' : '前往登录或注册'" @click="openAccountEntry"><img v-if="auth.profile?.avatarUrl" :src="auth.profile.avatarUrl" alt="" /><AppIcon v-else name="User" :size="19" /></button></div>
  </header>

  <main id="main-content" class="main-content"><RouterView /></main>
  <PlayerBar />
  <AiSupportDrawer />
  <nav class="mobile-navigation" aria-label="移动端导航"><RouterLink v-for="item in mobileNavigation" :key="item.to" :to="item.to" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span></RouterLink></nav>
  <Transition name="toast">
    <div v-if="library.notice" class="toast-message" :class="{ 'error-notice': library.noticeKind === 'error' }" :role="library.noticeKind === 'error' ? 'alert' : 'status'">
      <AppIcon :name="library.noticeKind === 'error' ? 'X' : 'Check'" :size="17" />
      <span>{{ library.notice }}<code v-if="library.noticeTraceId" class="notice-trace">追溯号：{{ library.noticeTraceId }}</code></span>
      <button v-if="library.noticeTraceId" class="notice-copy" type="button" @click="copyNoticeTrace">复制追溯号</button>
    </div>
  </Transition>

  <div v-if="library.loginOpen" class="modal-backdrop" @click.self="library.loginOpen = false">
    <section class="account-dialog" role="dialog" aria-modal="true" aria-labelledby="login-title">
      <button class="dialog-close icon-button" aria-label="关闭登录提示" @click="library.loginOpen = false"><AppIcon name="X" /></button>
      <span class="brand-mark large"><AppIcon name="Headphones" :size="30" /></span><span class="eyebrow">YOUR OWN LISTENING ROOM</span><h2 id="login-title">把喜欢的声音，<br />留在你的书架。</h2>
      <p>{{ isDemoMode ? '当前页面为离线展示。注册、登录和个人内容管理请在本地开发环境使用。' : '使用网页账号密码登录或注册，同步你的书架、购买记录与客服记录；支持配置微信/QQ 开放平台扫码。' }}</p>
      <button class="primary-button" @click="library.loginOpen = false; router.push('/login')"><AppIcon name="User" :size="18" />前往登录 / 注册</button><small>本地收藏与收听记录在未登录时仅保存在当前浏览器。</small>
    </section>
  </div>
</template>

<style scoped>
.error-notice{border-color:var(--muted)}
.notice-trace{display:block;overflow-wrap:anywhere;font-size:10px;user-select:text}
.notice-copy{flex-shrink:0;text-decoration:underline;font-size:inherit}
</style>
