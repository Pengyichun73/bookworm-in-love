<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from './components/AppIcon.vue';
import PlayerBar from './components/PlayerBar.vue';
import AiSupportDrawer from './components/AiSupportDrawer.vue';
import { useLibraryStore } from './stores/library';
import { useContentStore } from './stores/content';
import { useAuthStore } from './stores/auth';
import { isDemoMode } from './config';
import { search } from './api';
import { creatorsApi } from './api/creators';
import { readLocal, saveLocal } from './utils/storage';

const route = useRoute();
const router = useRouter();
const library = useLibraryStore();
const content = useContentStore();
const auth = useAuthStore();
const sidebarCollapsed = ref(readLocal<boolean>('bookworm-sidebar-collapsed', false) === true);
watch(sidebarCollapsed, collapsed => {
  document.documentElement.classList.toggle('library-sidebar-collapsed', collapsed);
  saveLocal('bookworm-sidebar-collapsed', collapsed);
}, { immediate: true });
onUnmounted(() => document.documentElement.classList.remove('library-sidebar-collapsed'));
const viewKey = computed(() => ['/login', '/register'].includes(route.path) ? 'web-auth' : route.matched[0]?.path || route.path);
const loginDialog = ref<HTMLElement>();
let loginReturn: HTMLElement | null = null;
let previousBodyOverflow = '';
onUnmounted(() => { if (library.loginOpen) document.body.style.overflow = previousBodyOverflow; });
watch(() => library.loginOpen, async open => {
  if (open) {
    loginReturn = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    previousBodyOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    await nextTick();
    loginDialog.value?.querySelector<HTMLButtonElement>('button')?.focus();
  } else {
    document.body.style.overflow = previousBodyOverflow;
    if (loginReturn?.isConnected) loginReturn.focus();
  }
});
function trapLoginFocus(event: KeyboardEvent) {
  const elements = Array.from(loginDialog.value?.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], input:not(:disabled), [tabindex="0"]') || []);
  const first = elements[0];
  const last = elements[elements.length - 1];
  if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus(); }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
}
const query = ref('');
const searchInput = ref<HTMLInputElement>();
const searchBox = ref<HTMLElement>();
interface SearchSuggestion { key: string; title: string; path: string; creator: boolean }
const suggestions = ref<SearchSuggestion[]>([]);
const suggestionIndex = ref(-1);
const suggestionsLoading = ref(false);
const suggestionsError = ref('');
const suggestionsReady = ref(false);
const searchFocused = ref(false);
const composing = ref(false);
let suggestionsTimer: ReturnType<typeof setTimeout> | undefined;
let suggestionsVersion = 0;
const suggestionsOpen = computed(() => !isDemoMode && searchFocused.value && !composing.value && Boolean(query.value.trim())
  && (suggestionsLoading.value || suggestionsReady.value || Boolean(suggestionsError.value)));
const navigation = [{ label: '发现', to: '/', icon: 'Compass' }, { label: '分类', to: '/categories', icon: 'LayoutGrid' }, { label: '排行榜', to: '/ranking', icon: 'BarChart3' }, { label: '创作者', to: '/creators', icon: 'User' }];
const personal = [{ label: '我的书架', to: '/library', icon: 'Library' }, { label: '最近收听', to: '/history', icon: 'History' }, { label: '创作中心', to: '/studio', icon: 'Mic' }];
const mobileNavigation = [...navigation.slice(0, 2), personal[0], { label: '我的', to: '/profile', icon: 'User' }];

function searchContent() {
  if (composing.value) return;
  closeSuggestions();
  void router.push({ path: '/search', query: query.value.trim() ? { q: query.value.trim() } : {} });
}

function closeSuggestions() {
  clearTimeout(suggestionsTimer);
  suggestionsVersion++;
  searchFocused.value = false;
  suggestionsLoading.value = false;
  suggestionsReady.value = false;
  suggestionIndex.value = -1;
}

function scheduleSuggestions() {
  clearTimeout(suggestionsTimer);
  const version = ++suggestionsVersion;
  suggestions.value = [];
  suggestionIndex.value = -1;
  suggestionsError.value = '';
  suggestionsReady.value = false;
  suggestionsLoading.value = false;
  if (isDemoMode || composing.value || !searchFocused.value || !query.value.trim()) return;
  const keyword = query.value.trim();
  suggestionsLoading.value = true;
  suggestionsTimer = setTimeout(async () => {
    try {
      const [albumResult, creatorResult] = await Promise.allSettled([search.getSearchSuggestions(keyword), creatorsApi.search(keyword, 1, 4)]);
      if (version !== suggestionsVersion || !searchFocused.value) return;
      if (albumResult.status === 'rejected' && creatorResult.status === 'rejected') throw new Error('搜索建议不可用');
      const albums = albumResult.status === 'fulfilled' ? [...new Set((Array.isArray(albumResult.value.data) ? albumResult.value.data : []).filter(item => typeof item === 'string' && item.trim()))].slice(0, 6) : [];
      suggestions.value = [
        ...albums.map(title => ({ key: `album-${title}`, title, path: `/search?q=${encodeURIComponent(title)}`, creator: false })),
        ...(creatorResult.status === 'fulfilled' ? creatorResult.value.data.records.map(item => ({ key: `creator-${item.id}`, title: item.nickname, path: `/creator/${item.id}`, creator: true })) : []),
      ];
      suggestionsReady.value = true;
    } catch {
      if (version === suggestionsVersion) suggestionsError.value = '搜索建议暂不可用，可按回车继续搜索。';
    } finally { if (version === suggestionsVersion) suggestionsLoading.value = false; }
  }, 250);
}

function focusSearch() { searchFocused.value = true; scheduleSuggestions(); }
function chooseSuggestion(value: SearchSuggestion) { closeSuggestions(); void router.push(value.path); }
function searchKey(event: KeyboardEvent) {
  if (event.isComposing || composing.value) return;
  if (event.key === 'Escape') { event.preventDefault(); closeSuggestions(); return; }
  if (suggestionsOpen.value && suggestions.value.length && (event.key === 'ArrowDown' || event.key === 'ArrowUp')) {
    event.preventDefault();
    suggestionIndex.value = event.key === 'ArrowDown' ? (suggestionIndex.value + 1) % suggestions.value.length
      : suggestionIndex.value <= 0 ? suggestions.value.length - 1 : suggestionIndex.value - 1;
  } else if (event.key === 'Enter' && suggestionsOpen.value && suggestionIndex.value >= 0) {
    event.preventDefault(); chooseSuggestion(suggestions.value[suggestionIndex.value]!);
  }
}
function outsideSearch(event: PointerEvent) { if (event.target instanceof Node && !searchBox.value?.contains(event.target)) closeSuggestions(); }
function leaveSearch(event: FocusEvent) { if (!(event.relatedTarget instanceof Node) || !searchBox.value?.contains(event.relatedTarget)) closeSuggestions(); }
watch(query, scheduleSuggestions);

function handleKey(event: KeyboardEvent) {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') { event.preventDefault(); searchInput.value?.focus(); }
  if (event.key === 'Escape') { library.loginOpen = false; closeSuggestions(); }
}

watch(() => route.fullPath, () => {
  document.title = `${String(route.meta.title || '发现')} · 恋上听书`;
  closeSuggestions();
  if (route.path === '/search') query.value = String(route.query.q || '');
}, { immediate: true });
onMounted(() => { void content.initialize(); void auth.initialize(); window.addEventListener('keydown', handleKey); document.addEventListener('pointerdown', outsideSearch); });
onUnmounted(() => { closeSuggestions(); window.removeEventListener('keydown', handleKey); document.removeEventListener('pointerdown', outsideSearch); });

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
  <RouterLink class="brand" to="/" aria-label="恋上听书首页"><span class="brand-mark"><AppIcon name="Headphones" :size="24" /></span><span><strong>恋上听书</strong><small>BOOKWORM AUDIO</small></span></RouterLink>
  <aside id="library-sidebar" class="sidebar">
    <button class="sidebar-collapse" :aria-label="sidebarCollapsed ? '展开导航侧栏' : '收起导航侧栏'" :title="sidebarCollapsed ? '展开导航侧栏' : '收起导航侧栏'" :aria-expanded="!sidebarCollapsed" aria-controls="library-sidebar-links" @click="sidebarCollapsed = !sidebarCollapsed"><AppIcon :name="sidebarCollapsed ? 'PanelLeftOpen' : 'PanelLeftClose'" :size="20" /><span>你的声音馆藏</span></button>
    <div id="library-sidebar-links" class="sidebar-groups">
      <section><span class="nav-label">发现内容</span><nav aria-label="发现导航"><RouterLink v-for="item in navigation" :key="item.to" :to="item.to" class="nav-item" :aria-label="item.label" :title="sidebarCollapsed ? item.label : undefined" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span></RouterLink></nav></section>
      <section><span class="nav-label">我的馆藏</span><nav aria-label="个人导航"><RouterLink v-for="item in personal" :key="item.to" :to="item.to" class="nav-item" :aria-label="item.label" :title="sidebarCollapsed ? item.label : undefined" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span><span v-if="item.to === '/library' && library.saved.length" class="nav-count">{{ library.saved.length }}</span></RouterLink></nav></section>
      <div class="sidebar-note"><span class="quiet-line"></span><p>留一点时间，<br />给好故事。</p><RouterLink to="/categories">寻找下一段旅程 <AppIcon name="ArrowUpRight" :size="14" /></RouterLink></div>
    </div>
    <button class="sidebar-account" :aria-label="auth.isAuthenticated ? '查看个人中心' : '登录或注册'" :title="sidebarCollapsed ? (auth.profile?.nickname || '登录 / 注册') : undefined" @click="openAccountEntry">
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
    <form ref="searchBox" class="global-search" role="search" @submit.prevent="searchContent" @focusout="leaveSearch">
      <AppIcon name="Search" :size="18" /><input ref="searchInput" v-model="query" role="combobox" aria-label="搜索专辑或创作者" placeholder="搜索专辑或创作者…" aria-autocomplete="list" aria-controls="search-suggestions" :aria-expanded="suggestionsOpen" :aria-activedescendant="suggestionsOpen && suggestionIndex >= 0 ? `search-suggestion-${suggestionIndex}` : undefined" autocomplete="off" @focus="focusSearch" @input="searchFocused = true" @keydown="searchKey" @compositionstart="composing = true; scheduleSuggestions()" @compositionend="composing = false; scheduleSuggestions()" /><kbd>Ctrl K</kbd>
      <div v-if="suggestionsOpen" class="search-options">
        <p v-if="suggestionsLoading" role="status">正在读取搜索建议…</p>
        <p v-else-if="suggestionsError" role="status">{{ suggestionsError }}</p>
        <ul v-else id="search-suggestions" role="listbox" aria-label="专辑与创作者搜索建议"><li v-for="(item, index) in suggestions" :key="item.key"><button :id="`search-suggestion-${index}`" type="button" role="option" :aria-selected="index === suggestionIndex" :class="{ selected: index === suggestionIndex }" @pointerdown.prevent @click="chooseSuggestion(item)"><AppIcon :name="item.creator ? 'User' : 'BookOpen'" :size="14" /> {{ item.title }} · {{ item.creator ? '创作者' : '专辑' }}</button></li></ul>
        <p v-if="!suggestionsLoading && !suggestionsError && !suggestions.length">暂无匹配建议，按回车继续搜索。</p>
      </div>
    </form>
    <span class="mode-tag"><i></i>{{ isDemoMode ? '演示内容 · 离线体验' : '内容服务已配置' }}</span>
    <div class="topbar-actions"><button class="icon-button notification-button" aria-label="消息通知" @click="library.notify(isDemoMode ? '通知服务尚未连接。' : '通知功能暂未开放。')"><AppIcon name="Bell" :size="19" /></button><RouterLink class="icon-button" to="/settings" aria-label="设置"><AppIcon name="Settings" :size="19" /></RouterLink><button class="avatar" :aria-label="auth.isAuthenticated ? '查看个人中心' : '前往登录或注册'" @click="openAccountEntry"><img v-if="auth.profile?.avatarUrl" :src="auth.profile.avatarUrl" alt="" /><AppIcon v-else name="User" :size="19" /></button></div>
  </header>

  <main id="main-content" class="main-content" tabindex="-1"><RouterView v-slot="{ Component }"><Transition name="page"><div :key="viewKey" class="route-surface"><component :is="Component" /></div></Transition></RouterView></main>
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

  <Transition name="dialog"><div v-if="library.loginOpen" class="modal-backdrop" @click.self="library.loginOpen = false">
    <section ref="loginDialog" class="account-dialog" role="dialog" aria-modal="true" aria-labelledby="login-title" @keydown.tab="trapLoginFocus">
      <button class="dialog-close icon-button" aria-label="关闭登录提示" @click="library.loginOpen = false"><AppIcon name="X" /></button>
      <span class="brand-mark large"><AppIcon name="Headphones" :size="30" /></span><span class="eyebrow">YOUR OWN LISTENING ROOM</span><h2 id="login-title">把喜欢的声音，<br />留在你的书架。</h2>
      <p>{{ isDemoMode ? '当前页面为离线展示。注册、登录和个人内容管理请在本地开发环境使用。' : '使用网页账号密码登录或注册，同步你的书架、购买记录与客服记录；支持配置微信/QQ 开放平台扫码。' }}</p>
      <button class="primary-button" @click="library.loginOpen = false; router.push('/login')"><AppIcon name="User" :size="18" />前往登录 / 注册</button><small>本地收藏与收听记录在未登录时仅保存在当前浏览器。</small>
    </section>
  </div></Transition>
</template>

<style scoped>
.error-notice{border-color:var(--muted)}
.notice-trace{display:block;overflow-wrap:anywhere;font-size:10px;user-select:text}
.notice-copy{flex-shrink:0;text-decoration:underline;font-size:inherit}
.global-search{position:relative;overflow:visible}
.search-options{position:absolute;top:calc(100% + 8px);left:0;width:100%;max-height:min(360px,calc(100dvh - 160px));overflow:auto;overscroll-behavior:contain;background:var(--surface-overlay);border:1px solid var(--line);border-radius:var(--radius-panel);box-shadow:var(--shadow-overlay);z-index:200}
.search-options ul{list-style:none;margin:0;padding:6px}
.search-options button{display:block;width:100%;padding:11px 12px;text-align:left;border-radius:6px;color:var(--text);font-size:12px;line-height:1.7}
.search-options button:hover,.search-options button.selected,.search-options button:focus-visible{background:var(--surface-hover);color:var(--primary)}
.search-options p{padding:12px;font-size:12px;line-height:1.7;color:var(--muted)}
</style>
