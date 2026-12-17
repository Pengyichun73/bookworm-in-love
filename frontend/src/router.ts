import { createRouter, createWebHistory } from 'vue-router';
import { nextTick } from 'vue';
import { pageScrollRoot, readPageScroll, restorePageScroll, scrollPageTo, type PageScrollPosition } from './utils/pageScroll';
const DiscoveryView = () => import('./views/DiscoveryView.vue');
const BrowseView = () => import('./views/BrowseView.vue');
const AlbumView = () => import('./views/AlbumView.vue');
const TrackView = () => import('./views/TrackView.vue');
const LibraryView = () => import('./views/LibraryView.vue');
const StudioView = () => import('./views/StudioView.vue');
const AccountView = () => import('./views/AccountView.vue');
const LiveUnavailableView = () => import('./views/LiveUnavailableView.vue');
const CheckoutView = () => import('./views/CheckoutView.vue');
const AuthView = () => import('./views/AuthView.vue');
const AuthCallbackView = () => import('./views/AuthCallbackView.vue');
const CreatorView = () => import('./views/CreatorView.vue');
const CreatorsView = () => import('./views/CreatorsView.vue');
const PersonalProfileView = () => import('./views/PersonalProfileView.vue');
const ListeningReportView = () => import('./views/ListeningReportView.vue');
const CloudActivityView = () => import('./views/CloudActivityView.vue');

const panelPositions = new Map<string, PageScrollPosition>();
let cancelScrollRestore: (() => void) | undefined;
const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: async (to, from, savedPosition) => {
    await nextTick();
    const panel = pageScrollRoot();
    if (savedPosition) {
      if (panel) { cancelScrollRestore = restorePageScroll(panelPositions.get(to.fullPath) || { top: savedPosition.top || 0, left: savedPosition.left || 0 }); return false; }
      return savedPosition;
    }
    if (to.path === from.path && to.hash === from.hash && ['/search', '/categories', '/ranking'].includes(to.path)) return false;
    if (to.path === '/library' && from.path === '/library' && to.hash === from.hash && JSON.stringify({ ...to.query, playlist: undefined }) === JSON.stringify({ ...from.query, playlist: undefined })) return false;
    if (to.name === 'track-detail' && from.name === 'track-detail' && to.path === from.path && to.hash === from.hash) {
      const queryKeys = Object.keys(to.query).filter(key => key !== 'view');
      if (queryKeys.length === Object.keys(from.query).filter(key => key !== 'view').length && queryKeys.every(key => JSON.stringify(to.query[key]) === JSON.stringify(from.query[key]))) return false;
    }
    if (panel) { scrollPageTo({ top: 0, left: 0 }); return false; }
    return { top: 0 };
  },
  routes: [
    { path: '/embed/track/:id', component: () => import('./views/EmbedTrackView.vue'), meta: { title: '声音分享', embed: true } },
    { path: '/', component: DiscoveryView, meta: { title: '发现' } },
    { path: '/categories', component: BrowseView, meta: { title: '分类' } },
    { path: '/ranking', component: BrowseView, meta: { title: '排行榜' } },
    { path: '/search', component: BrowseView, meta: { title: '搜索' } },
    { path: '/creators', component: CreatorsView, meta: { title: '发现创作者' } },
    { path: '/creator/:id', component: CreatorView, meta: { title: '创作者主页' } },
    { path: '/album/:id', component: AlbumView, meta: { title: '专辑详情' } },
    { path: '/track/:id', name: 'track-detail', component: TrackView, meta: { title: '声音详情' } },
    { path: '/library', component: LibraryView, meta: { title: '我的书架' } },
    { path: '/history', component: LibraryView, meta: { title: '最近收听' } },
    { path: '/studio', component: StudioView, meta: { title: '创作中心' } },
    { path: '/profile', component: PersonalProfileView, meta: { title: '个人主页' } },
    { path: '/listening-report', component: ListeningReportView, meta: { title: '收听记录报告' } },
    { path: '/activity', component: CloudActivityView, meta: { title: '云端记录' } },
    { path: '/live/:pathMatch(.*)*', component: LiveUnavailableView, meta: { title: '直播已停用' } },
    { path: '/checkout', component: CheckoutView, meta: { title: '余额结算' } },
    { path: '/orders/:orderNo', component: () => import('./views/OrderReceiptView.vue'), meta: { title: '订单详情' } },
    { path: '/login', component: AuthView, meta: { title: '账号登录' } },
    { path: '/register', component: AuthView, meta: { title: '注册账号' } },
    { path: '/auth/callback', component: AuthCallbackView, meta: { title: '扫码登录验证' } },
    { path: '/auth/callback/:provider', component: AuthCallbackView, meta: { title: '扫码登录验证' } },
    { path: '/mcp/consent', component: () => import('./views/McpConsentView.vue'), meta: { title: '授权 AI 工具' } },
    { path: '/mcp/connections', component: () => import('./views/McpConnectionsView.vue'), meta: { title: '已连接的 AI 工具' } },
    { path: '/mcp/confirm', component: () => import('./views/McpLibraryConfirmView.vue'), meta: { title: '确认账号操作' } },
    ...['membership', 'orders', 'wallet', 'settings'].map((path, index) => ({
      path: `/${path}`, component: AccountView, meta: { title: ['会员中心', '我的订单', '我的钱包', '设置', '个人中心', '直播电台'][index] },
    })),
    { path: '/:pathMatch(.*)*', name: 'not-found', component: () => import('./components/ContentUnavailable.vue'), meta: { title: '页面未找到' } },
  ],
});

router.beforeEach((_to, from) => {
  cancelScrollRestore?.();
  cancelScrollRestore = undefined;
  panelPositions.delete(from.fullPath);
  panelPositions.set(from.fullPath, readPageScroll());
  if (panelPositions.size > 100) panelPositions.delete(panelPositions.keys().next().value!);
});

export default router;
