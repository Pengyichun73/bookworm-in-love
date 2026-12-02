import { createRouter, createWebHistory } from 'vue-router';
import DiscoveryView from './views/DiscoveryView.vue';
import BrowseView from './views/BrowseView.vue';
import AlbumView from './views/AlbumView.vue';
import LibraryView from './views/LibraryView.vue';
import StudioView from './views/StudioView.vue';
import AccountView from './views/AccountView.vue';
import LiveListView from './views/LiveListView.vue';
import LiveRoomView from './views/LiveRoomView.vue';
import LiveCreateView from './views/LiveCreateView.vue';
import AuthView from './views/AuthView.vue';
import AuthCallbackView from './views/AuthCallbackView.vue';

export default createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/', component: DiscoveryView, meta: { title: '发现' } },
    { path: '/categories', component: BrowseView, meta: { title: '分类' } },
    { path: '/ranking', component: BrowseView, meta: { title: '排行榜' } },
    { path: '/search', component: BrowseView, meta: { title: '搜索' } },
    { path: '/album/:id', component: AlbumView, meta: { title: '专辑详情' } },
    { path: '/library', component: LibraryView, meta: { title: '我的书架' } },
    { path: '/history', component: LibraryView, meta: { title: '最近收听' } },
    { path: '/studio', component: StudioView, meta: { title: '创作中心' } },
    { path: '/live', component: LiveListView, meta: { title: '直播电台' } },
    { path: '/live/create', component: LiveCreateView, meta: { title: '创建直播间' } },
    { path: '/live/:id', component: LiveRoomView, meta: { title: '直播间' } },
    { path: '/login', component: AuthView, meta: { title: '账号登录' } },
    { path: '/register', component: AuthView, meta: { title: '注册账号' } },
    { path: '/auth/callback', component: AuthCallbackView, meta: { title: '扫码登录验证' } },
    { path: '/auth/callback/:provider', component: AuthCallbackView, meta: { title: '扫码登录验证' } },
    ...['membership', 'orders', 'wallet', 'settings', 'profile'].map((path, index) => ({
      path: `/${path}`, component: AccountView, meta: { title: ['会员中心', '我的订单', '我的钱包', '设置', '个人中心', '直播电台'][index] },
    })),
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
});
