<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from './components/AppIcon.vue';
import PlayerBar from './components/PlayerBar.vue';
import AiSupportDrawer from './components/AiSupportDrawer.vue';
import { useLibraryStore } from './stores/library';
import { useContentStore } from './stores/content';
import { isDemoMode } from './config';

const route = useRoute();
const router = useRouter();
const library = useLibraryStore();
const content = useContentStore();
const query = ref('');
const searchInput = ref<HTMLInputElement>();
const navigation = [{ label: '发现', to: '/', icon: 'Compass' }, { label: '分类', to: '/categories', icon: 'LayoutGrid' }, { label: '排行榜', to: '/ranking', icon: 'BarChart3' }, { label: '直播电台', to: '/live', icon: 'Radio' }];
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
onMounted(() => { void content.initialize(); window.addEventListener('keydown', handleKey); });
onUnmounted(() => window.removeEventListener('keydown', handleKey));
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
    <button class="sidebar-account" @click="library.loginOpen = true"><span class="avatar"><AppIcon name="User" :size="18" /></span><span><strong>欢迎，听书人</strong><small>{{ isDemoMode ? '离线体验 · 本地书架' : '登录后同步你的书架' }}</small></span><AppIcon name="ChevronDown" :size="16" /></button>
  </aside>

  <header class="topbar">
    <RouterLink class="mobile-brand" to="/"><span class="brand-mark"><AppIcon name="Headphones" :size="20" /></span><strong>恋上听书</strong></RouterLink>
    <div class="history-controls"><button class="icon-button" aria-label="后退" @click="router.back()"><AppIcon name="ArrowLeft" :size="16" /></button><button class="icon-button" aria-label="前进" @click="router.forward()"><AppIcon name="ArrowRight" :size="16" /></button></div>
    <form class="global-search" role="search" @submit.prevent="searchContent"><AppIcon name="Search" :size="18" /><input ref="searchInput" v-model="query" aria-label="搜索专辑、声音或创作者" placeholder="搜索专辑、声音或创作者…" /><kbd>Ctrl K</kbd></form>
    <span class="mode-tag"><i></i>{{ isDemoMode ? '演示内容 · 离线体验' : '内容服务已配置' }}</span>
    <div class="topbar-actions"><button class="icon-button notification-button" aria-label="消息通知" @click="library.notify(isDemoMode ? '通知服务尚未连接。' : '通知功能暂未开放。')"><AppIcon name="Bell" :size="19" /></button><RouterLink class="icon-button" to="/settings" aria-label="设置"><AppIcon name="Settings" :size="19" /></RouterLink><button class="avatar" aria-label="登录或查看账号" @click="library.loginOpen = true"><AppIcon name="User" :size="19" /></button></div>
  </header>

  <main id="main-content" class="main-content"><RouterView /></main>
  <PlayerBar />
  <AiSupportDrawer />
  <nav class="mobile-navigation" aria-label="移动端导航"><RouterLink v-for="item in mobileNavigation" :key="item.to" :to="item.to" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span></RouterLink></nav>
  <Transition name="toast"><div v-if="library.notice" class="toast-message" role="status"><AppIcon name="Check" :size="17" />{{ library.notice }}</div></Transition>

  <div v-if="library.loginOpen" class="modal-backdrop" @click.self="library.loginOpen = false">
    <section class="account-dialog" role="dialog" aria-modal="true" aria-labelledby="login-title">
      <button class="dialog-close icon-button" aria-label="关闭登录提示" @click="library.loginOpen = false"><AppIcon name="X" /></button>
      <span class="brand-mark large"><AppIcon name="Headphones" :size="30" /></span><span class="eyebrow">YOUR OWN LISTENING ROOM</span><h2 id="login-title">把喜欢的声音，<br />留在你的书架。</h2>
      <p>{{ isDemoMode ? '当前正在体验网页演示。账号服务尚未接入，你可以先探索专辑、体验播放器，或将喜欢的内容保存在本地书架。' : '网页版微信登录尚未开放。现有账号接口已保留，当前不会模拟登录或创建虚构账号。' }}</p>
      <button class="primary-button" @click="library.loginOpen = false; router.push('/library')"><AppIcon name="Library" :size="18" />先看看本地书架</button><small>本地收藏与收听记录仅保存在当前浏览器。</small>
    </section>
  </div>
</template>
