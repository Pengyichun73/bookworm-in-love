import { createRouter, createWebHistory } from 'vue-router';
import DiscoveryView from './views/DiscoveryView.vue';
import BrowseView from './views/BrowseView.vue';
import AlbumView from './views/AlbumView.vue';
import TrackView from './views/TrackView.vue';
import LibraryView from './views/LibraryView.vue';
import StudioView from './views/StudioView.vue';
import AccountView from './views/AccountView.vue';
import LiveUnavailableView from './views/LiveUnavailableView.vue';
import CheckoutView from './views/CheckoutView.vue';
import AuthView from './views/AuthView.vue';
import AuthCallbackView from './views/AuthCallbackView.vue';
import CreatorView from './views/CreatorView.vue';
import CreatorsView from './views/CreatorsView.vue';
import PersonalProfileView from './views/PersonalProfileView.vue';
import CloudActivityView from './views/CloudActivityView.vue';

export default createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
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
    { path: '/activity', component: CloudActivityView, meta: { title: '云端记录' } },
    { path: '/live/:pathMatch(.*)*', component: LiveUnavailableView, meta: { title: '直播已停用' } },
    { path: '/checkout', component: CheckoutView, meta: { title: '余额结算' } },
    { path: '/login', component: AuthView, meta: { title: '账号登录' } },
    { path: '/register', component: AuthView, meta: { title: '注册账号' } },
    { path: '/auth/callback', component: AuthCallbackView, meta: { title: '扫码登录验证' } },
    { path: '/auth/callback/:provider', component: AuthCallbackView, meta: { title: '扫码登录验证' } },
    ...['membership', 'orders', 'wallet', 'settings'].map((path, index) => ({
      path: `/${path}`, component: AccountView, meta: { title: ['会员中心', '我的订单', '我的钱包', '设置', '个人中心', '直播电台'][index] },
    })),
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
});
