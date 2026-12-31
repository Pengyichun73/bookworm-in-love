<script setup lang="ts">
import { computed, defineAsyncComponent, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from './components/AppIcon.vue';
import SearchSuggestionArtwork from './components/SearchSuggestionArtwork.vue';
import SearchSuggestionTitle from './components/SearchSuggestionTitle.vue';
import SidebarLibrary from './components/SidebarLibrary.vue';
import PlayerBar from './components/PlayerBar.vue';
import AiSupportDrawer from './components/AiSupportDrawer.vue';
import CommandPalette from './components/CommandPalette.vue';
import PlaylistPicker from './components/PlaylistPicker.vue';
import AlbumPreviewReelModal from './components/AlbumPreviewReelModal.vue';
import StudyFocusDrawer from './components/StudyFocusDrawer.vue';
import { useImmersiveNowPlaying } from './composables/useImmersiveNowPlaying';
import { usePlaybackVisual } from './composables/usePlaybackVisual';
import { useCommandsStore } from './stores/commands';
import { useLibraryStore } from './stores/library';
import { useAuthStore } from './stores/auth';
import { isDemoMode } from './config';
usePlaybackVisual();
import { getContentSuggestions, type ContentSuggestion } from './utils/contentSuggestions';
import { isComposingKey, isEditingTarget } from './utils/keyboard';
import { readLocal, saveLocal } from './utils/storage';
import { useSidebarResize } from './composables/useSidebarResize';
import { onReconnect, useConnectivity } from './composables/useConnectivity';
import { useOverlay, useOverlayHostStyle, useOverlayNoticeStyle } from './composables/useOverlay';

const route = useRoute();
const router = useRouter();
const library = useLibraryStore();
const auth = useAuthStore();
const { online, restored } = useConnectivity();
onReconnect(() => {
  if (!route.meta.embed && auth.restoreError && !auth.loading) void auth.initialize();
});
const commands = useCommandsStore();
const immersiveNowPlaying = useImmersiveNowPlaying();
const ImmersiveNowPlaying = defineAsyncComponent(() => import('./components/ImmersiveNowPlaying.vue'));
const immersiveLoaded = ref(false);
watch(() => immersiveNowPlaying.state.open, visible => { if (visible) immersiveLoaded.value = true; }, { immediate: true });
const mainContent = ref<HTMLElement>();
const mainOverlayStyle = useOverlayHostStyle(() => mainContent.value, false);
const noticeOverlayStyle = useOverlayNoticeStyle();
const sidebarCollapsed = ref(readLocal<boolean>('bookworm-sidebar-collapsed', false) === true);
const { resize: resizeSidebar, reset: resetSidebar, keyboard: sidebarKeyboard, currentWidth: sidebarWidth, maxWidth: sidebarMaxWidth } = useSidebarResize(sidebarCollapsed);
watch(sidebarCollapsed, collapsed => {
  document.documentElement.classList.toggle('library-sidebar-collapsed', collapsed);
  saveLocal('bookworm-sidebar-collapsed', collapsed);
}, { immediate: true });
onUnmounted(() => document.documentElement.classList.remove('library-sidebar-collapsed'));
const viewKey = computed(() => ['/login', '/register'].includes(route.path) ? 'web-auth' : route.matched[0]?.path || route.path);
const loginDialog = ref<HTMLElement>();
const loginOverlay = useOverlay({
  open: () => library.loginOpen,
  close: () => { library.loginOpen = false; },
  panel: () => loginDialog.value,
  modal: true,
  dismissOutside: true,
});
const query = ref('');
const searchInput = ref<HTMLInputElement>();
const searchBox = ref<HTMLElement>();
const suggestions = ref<ContentSuggestion[]>([]);
const suggestionIndex = ref(-1);
const suggestionsLoading = ref(false);
const suggestionsError = ref('');
const suggestionsReady = ref(false);
const searchFocused = ref(false);
const composing = ref(false);
let suggestionsTimer: ReturnType<typeof setTimeout> | undefined;
let suggestionsVersion = 0;
let suggestionController: AbortController | undefined;
const suggestionsOpen = computed(() => !isDemoMode && searchFocused.value && !composing.value && Boolean(query.value.trim())
  && (suggestionsLoading.value || suggestionsReady.value || Boolean(suggestionsError.value)));
const searchOverlay = useOverlay({ open: () => suggestionsOpen.value, close: closeSuggestions, panel: () => searchBox.value, trigger: () => searchInput.value, autoFocus: false, dismissOutside: true });
const navigation = [{ label: '发现首页', to: '/', icon: 'Compass' }, { label: '创作者', to: '/creators', icon: 'User' }, { label: '创作中心', to: '/studio', icon: 'Mic' }];
const personal = [{ label: '我的书架', to: '/library', icon: 'Library' }, { label: '个人主页', to: '/profile', icon: 'User' }, { label: 'MCP API 密钥', to: '/mcp/connections', icon: 'Key' }];
const mobileNavigation = [navigation[0], { label: '分类', to: '/categories', icon: 'LayoutGrid' }, personal[0], { label: '我的', to: '/profile', icon: 'User' }];

function searchContent() {
  if (composing.value) return;
  closeSuggestions();
  void router.push({ path: '/search', query: { ...(route.path === '/search' ? route.query : {}), q: query.value.trim() || undefined, page: undefined } });
}

function closeSuggestions() {
  clearTimeout(suggestionsTimer);
  suggestionController?.abort();
  suggestionController = undefined;
  suggestionsVersion++;
  searchFocused.value = false;
  suggestionsLoading.value = false;
  suggestionsReady.value = false;
  suggestionIndex.value = -1;
}

function scheduleSuggestions() {
  clearTimeout(suggestionsTimer);
  suggestionController?.abort();
  suggestionController = undefined;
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
    const operation = new AbortController();
    suggestionController = operation;
    try {
      const result = await getContentSuggestions(keyword, operation.signal);
      if (version !== suggestionsVersion || !searchFocused.value) return;
      suggestions.value = result;
      suggestionsReady.value = true;
    } catch {
      if (version === suggestionsVersion) suggestionsError.value = '搜索建议暂不可用，可按回车继续搜索。';
    } finally { if (version === suggestionsVersion) suggestionsLoading.value = false; }
  }, 250);
}

function focusSearch() { searchFocused.value = true; scheduleSuggestions(); }
function chooseSuggestion(value: ContentSuggestion) { closeSuggestions(); void router.push(value.path); }
function searchKey(event: KeyboardEvent) {
  if (isComposingKey(event) || composing.value) return;
  if (event.repeat && event.key === 'Enter') { event.preventDefault(); return; }
  if (suggestionsOpen.value && suggestions.value.length && (event.key === 'ArrowDown' || event.key === 'ArrowUp')) {
    event.preventDefault();
    suggestionIndex.value = event.key === 'ArrowDown' ? (suggestionIndex.value + 1) % suggestions.value.length
      : suggestionIndex.value <= 0 ? suggestions.value.length - 1 : suggestionIndex.value - 1;
    void nextTick(() => {
      if (!suggestionsOpen.value) return;
      const option = document.getElementById(`search-suggestion-${suggestionIndex.value}`);
      const panel = searchBox.value?.querySelector<HTMLElement>('.search-options');
      if (!option || !panel) return;
      const target = option.getBoundingClientRect();
      const bounds = panel.getBoundingClientRect();
      if (target.top < bounds.top) panel.scrollTop -= bounds.top - target.top;
      else if (target.bottom > bounds.bottom) panel.scrollTop += target.bottom - bounds.bottom;
    });
  } else if (event.key === 'Enter' && suggestionsOpen.value && suggestionIndex.value >= 0) {
    event.preventDefault(); chooseSuggestion(suggestions.value[suggestionIndex.value]!);
  }
}
function leaveSearch(event: FocusEvent) { if (!(event.relatedTarget instanceof Node) || !searchBox.value?.contains(event.relatedTarget)) closeSuggestions(); }
watch(query, scheduleSuggestions);

const unregisterSearchCommand = commands.registerHostCommand('search.focus', async () => {
  closeSuggestions();
  await nextTick();
  searchInput.value?.focus({ preventScroll: true });
});
onUnmounted(unregisterSearchCommand);
function openCommands() { closeSuggestions(); commands.openPalette(); }

function handleKey(event: KeyboardEvent) {
  if (route.meta.embed || event.defaultPrevented || isComposingKey(event)) return;
  if ((event.ctrlKey || event.metaKey) && !event.altKey && !event.shiftKey && event.key.toLowerCase() === 'k') {
    if (isEditingTarget(event.target)) return;
    event.preventDefault();
    if (!event.repeat) openCommands();
    return;
  }
}

watch(() => route.path, () => {
  if (document.activeElement?.closest('.mobile-navigation, .sidebar .nav-item')) {
    void nextTick(() => mainContent.value?.focus({ preventScroll: true }));
  }
});
watch(() => route.fullPath, () => {
  document.title = `${String(route.meta.title || '发现')} · 恋上听书`;
  closeSuggestions();
  commands.closePalette();
  if (route.path === '/search') query.value = String(route.query.q || '');
}, { immediate: true });
onMounted(() => { void router.isReady().then(() => { if (!route.meta.embed) void auth.initialize(); }); window.addEventListener('keydown', handleKey); });
watch(() => route.meta.embed, embed => { if (!embed) void auth.initialize(); });
onUnmounted(() => { closeSuggestions(); window.removeEventListener('keydown', handleKey); });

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
  <RouterView v-if="route.meta.embed" />
  <template v-else>
  <div class="app-shell">
  <a class="skip-link" href="#main-content">跳至主要内容</a>
  <aside id="library-sidebar" class="sidebar">
    <button class="sidebar-collapse" :aria-label="sidebarCollapsed ? '展开导航侧栏' : '收起导航侧栏'" :title="sidebarCollapsed ? '展开导航侧栏' : '收起导航侧栏'" :aria-expanded="!sidebarCollapsed" aria-controls="library-sidebar-links" @click="sidebarCollapsed = !sidebarCollapsed"><AppIcon :name="sidebarCollapsed ? 'PanelLeftOpen' : 'PanelLeftClose'" :size="20" /><span>你的声音馆藏</span></button>
    <div id="library-sidebar-links" class="sidebar-groups">
      <section><span class="nav-label">发现与创作</span><nav aria-label="发现导航"><RouterLink v-for="item in navigation" :key="item.to" :to="item.to" class="nav-item" :aria-label="item.label" :title="sidebarCollapsed ? item.label : undefined" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span></RouterLink></nav></section>
      <section><span class="nav-label">我的书架与空间</span><nav aria-label="个人导航"><RouterLink v-for="item in personal" :key="item.to" :to="item.to" class="nav-item" :aria-label="item.label" :title="sidebarCollapsed ? item.label : undefined" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span></RouterLink></nav></section>
      <SidebarLibrary :collapsed="sidebarCollapsed" />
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

  <div class="sidebar-resizer" role="separator" tabindex="0" aria-label="调整侧栏宽度，左右键调整，Home 恢复" aria-orientation="vertical" aria-controls="library-sidebar" :aria-valuenow="sidebarWidth" :aria-valuetext="sidebarCollapsed ? '已折叠为图标侧栏' : `${sidebarWidth} 像素`" :aria-valuemin="88" :aria-valuemax="sidebarMaxWidth" @pointerdown="resizeSidebar" @dblclick="resetSidebar" @keydown="sidebarKeyboard"></div>

  <header class="topbar" :style="suggestionsOpen ? searchOverlay.style.value : undefined">
    <RouterLink class="brand" to="/" aria-label="恋上听书首页"><span class="brand-mark"><AppIcon name="Headphones" :size="24" /></span><span><strong>恋上听书</strong><small>BOOKWORM AUDIO</small></span></RouterLink>
    <RouterLink class="mobile-brand" to="/"><span class="brand-mark"><AppIcon name="Headphones" :size="20" /></span><strong>恋上听书</strong></RouterLink>
    <RouterLink class="home-button" to="/" aria-label="返回发现首页" title="首页"><AppIcon name="House" :size="23" /></RouterLink>
    <div class="history-controls"><button class="icon-button" aria-label="后退" @click="router.back()"><AppIcon name="ArrowLeft" :size="16" /></button><button class="icon-button" aria-label="前进" @click="router.forward()"><AppIcon name="ArrowRight" :size="16" /></button></div>
    <form ref="searchBox" class="global-search" role="search" @submit.prevent="searchContent" @focusout="leaveSearch">
      <AppIcon name="Search" :size="18" /><input ref="searchInput" v-model="query" role="combobox" aria-label="搜索声音、专辑或创作者" placeholder="搜索声音、专辑或创作者…" aria-autocomplete="list" aria-controls="search-suggestions" :aria-expanded="suggestionsOpen" :aria-activedescendant="suggestionIndex >= 0 && suggestionsOpen ? `search-suggestion-${suggestionIndex}` : undefined" autocomplete="off" @focus="focusSearch" @input="searchFocused = true" @keydown="searchKey" @compositionstart="composing = true; scheduleSuggestions()" @compositionend="composing = false; scheduleSuggestions()" /><button type="submit" class="search-submit" aria-label="搜索声音、专辑或创作者">搜索</button>
      <div v-if="suggestionsOpen" class="search-options">
        <p v-if="suggestionsLoading" role="status">正在读取搜索建议…</p>
        <p v-else-if="suggestionsError" role="status">{{ suggestionsError }}</p>
        <ul v-else id="search-suggestions" role="listbox" aria-label="专辑、声音与创作者搜索建议"><li v-for="(item, index) in suggestions" :key="item.key"><button :id="`search-suggestion-${index}`" type="button" role="option" :aria-selected="index === suggestionIndex" :class="{ selected: index === suggestionIndex }" @pointerdown.prevent @click="chooseSuggestion(item)"><SearchSuggestionArtwork :cover="item.cover" :creator="item.type === 'creator'" :kind="item.type" /><span class="suggestion-copy"><SearchSuggestionTitle :title="item.title" :highlight="item.highlight" /><small><span>{{ ({ album: '专辑', track: '声音', creator: '创作者' }[item.type]) }}</span><template v-if="item.subtitle"> · {{ item.subtitle }}</template></small></span></button></li></ul>
        <p v-if="!suggestionsLoading && !suggestionsError && !suggestions.length">暂无匹配建议，按回车继续搜索。</p>
      </div>
    </form>
    <span class="mode-tag"><i></i>{{ isDemoMode ? '演示内容 · 离线体验' : '内容服务已配置' }}</span>
    <div class="topbar-actions"><button class="icon-button command-trigger" aria-label="打开命令与搜索面板" title="命令与搜索（Ctrl / ⌘ K）" aria-haspopup="dialog" aria-keyshortcuts="Control+K Meta+K" :aria-expanded="commands.open" @click="openCommands"><AppIcon name="Menu" :size="19" /></button><button class="icon-button notification-button" aria-label="消息通知" @click="library.notify(isDemoMode ? '通知服务尚未连接。' : '通知功能暂未开放。')"><AppIcon name="Bell" :size="19" /></button><RouterLink class="mcp-entry" to="/mcp/connections" aria-label="MCP 接入与 API 密钥"><i aria-hidden="true" /><span>MCP 接入</span></RouterLink><RouterLink class="icon-button" to="/settings" aria-label="设置"><AppIcon name="Settings" :size="19" /></RouterLink><button class="avatar" :aria-label="auth.isAuthenticated ? '查看个人中心' : '前往登录或注册'" @click="openAccountEntry"><img v-if="auth.profile?.avatarUrl" :src="auth.profile.avatarUrl" alt="" /><AppIcon v-else name="User" :size="19" /></button></div>
  </header>

  <main id="main-content" ref="mainContent" class="main-content" :style="mainOverlayStyle" tabindex="-1">
    <div v-if="!online || restored || auth.restoreError" class="connection-status" role="status" aria-live="polite">
      <span v-if="!online">网络已断开，联网功能暂不可用</span>
      <span v-else-if="auth.restoreError">{{ auth.restoreError }}</span>
      <span v-else>网络已恢复</span>
      <button v-if="online && auth.restoreError" type="button" :disabled="auth.restoring || auth.loading" @click="auth.initialize()">{{ auth.restoring ? '正在确认…' : '重试' }}</button>
    </div>
    <RouterView v-slot="{ Component }"><Transition name="page"><div :key="viewKey" class="route-surface"><component :is="Component" /></div></Transition></RouterView>
  </main>
  <PlayerBar />
  <StudyFocusDrawer />
  <AiSupportDrawer />
  <CommandPalette />
  <PlaylistPicker />
  <AlbumPreviewReelModal />
  <ImmersiveNowPlaying v-if="immersiveLoaded" :open="immersiveNowPlaying.state.open" :artist-avatar-url="immersiveNowPlaying.state.artistAvatarUrl" :artist-intro="immersiveNowPlaying.state.artistIntro" :artist-track-key="immersiveNowPlaying.state.trackKey" :initial-mode="immersiveNowPlaying.state.initialMode" :return-focus-el="immersiveNowPlaying.trigger.value" @close="immersiveNowPlaying.close" />
  <nav class="mobile-navigation" aria-label="移动端导航"><RouterLink v-for="item in mobileNavigation" :key="item.to" :to="item.to" :class="{ selected: route.path === item.to }"><AppIcon :name="item.icon" :size="20" /><span>{{ item.label }}</span></RouterLink></nav>
  <Transition name="toast">
    <div v-if="library.notice" :key="`${library.noticeKind}:${library.notice}`" class="toast-message" :style="noticeOverlayStyle" :class="{ 'error-notice': library.noticeKind === 'error' }" :role="library.noticeKind === 'error' ? 'alert' : 'status'">
      <AppIcon :name="library.noticeKind === 'error' ? 'X' : 'Check'" :size="17" />
      <span>{{ library.notice }}<code v-if="library.noticeTraceId" class="notice-trace">追溯号：{{ library.noticeTraceId }}</code></span>
      <button v-if="library.noticeTraceId" class="notice-copy" type="button" @click="copyNoticeTrace">复制追溯号</button>
      <i class="toast-progress" aria-hidden="true" />
    </div>
  </Transition>

  <Transition name="dialog"><div v-if="library.loginOpen" class="modal-backdrop" :style="loginOverlay.style.value">
    <section ref="loginDialog" class="account-dialog" role="dialog" aria-modal="true" aria-labelledby="login-title">
      <button class="dialog-close icon-button" aria-label="关闭登录提示" @click="library.loginOpen = false"><AppIcon name="X" /></button>
      <span class="brand-mark large"><AppIcon name="Headphones" :size="30" /></span><span class="eyebrow">YOUR OWN LISTENING ROOM</span><h2 id="login-title">把喜欢的声音，<br />留在你的书架。</h2>
      <p>{{ isDemoMode ? '当前页面为离线展示。注册、登录和个人内容管理请在本地开发环境使用。' : '使用网页账号密码登录或注册，同步你的书架、购买记录与客服记录；支持配置微信/QQ 开放平台扫码。' }}</p>
      <button class="primary-button" @click="library.loginOpen = false; router.push('/login')"><AppIcon name="User" :size="18" />前往登录 / 注册</button><small>本地收藏与收听记录在未登录时仅保存在当前浏览器。</small>
    </section>
  </div></Transition>
  </div>
  </template>
</template>

<style scoped>
.connection-status{position:sticky;top:0;z-index:4;display:flex;align-items:center;justify-content:center;gap:12px;padding:8px 14px;margin-bottom:12px;background:var(--surface-overlay);border:1px solid var(--border-strong);border-radius:8px;color:var(--text);font-size:13px;line-height:1.6}
.connection-status button{flex:none;color:var(--primary);font-weight:700;padding:5px}
.connection-status button:focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}
.search-submit{flex-shrink:0;padding:5px 9px;border-radius:999px;color:var(--muted);font-size:14px}.search-submit:hover{color:var(--text);background:var(--surface-hover)}.search-submit:focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}
.error-notice{border-color:var(--muted)}
.notice-trace{display:block;overflow-wrap:anywhere;font-size:10px;user-select:text}
.notice-copy{flex-shrink:0;text-decoration:underline;font-size:inherit}
.global-search{position:relative;overflow:visible}
.search-options{position:absolute;top:calc(100% + 8px);left:0;width:100%;max-height:min(360px,calc(100dvh - 160px));overflow:auto;overscroll-behavior:contain;background:var(--surface-overlay);border:1px solid var(--line);border-radius:var(--radius-panel);box-shadow:var(--shadow-overlay);z-index:200}
.suggestion-copy{display:grid;flex:1;gap:4px;min-width:0;text-align:left}.suggestion-copy strong{font-weight:600;font-size:14px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.suggestion-copy small{font-size:12px;color:var(--muted)}
.search-options ul{list-style:none;margin:0;padding:6px}
.search-options button{display:flex;align-items:center;gap:10px;width:100%;padding:11px 12px;text-align:left;border-radius:6px;color:var(--text);font-size:12px;line-height:1.7}
.search-options button:hover,.search-options button.selected,.search-options button:focus-visible{background:var(--surface-hover);color:var(--primary)}
.search-options p{padding:12px;font-size:12px;line-height:1.7;color:var(--muted)}
</style>
