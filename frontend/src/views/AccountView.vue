<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { order } from '../api';
import type { BalanceSummary, ConsumeRecordInterface, PaidOrder, VipSettingInterface } from '../api/order/interfaces';
import { isDemoMode } from '../config';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import { useAuthStore } from '../stores/auth';
import AppIcon from '../components/AppIcon.vue';
import AvatarPicker from '../components/AvatarPicker.vue';
import ListeningAppearanceSettings from '../components/ListeningAppearanceSettings.vue';
import { resolveMediaUrl } from '../utils/media';

const route = useRoute();
const router = useRouter();
const library = useLibraryStore();
const player = usePlayerStore();
const auth = useAuthStore();
const plans = ref<VipSettingInterface[]>([]);
const status = ref('');
const wallet = ref<BalanceSummary | null>(null);
const consumes = ref<ConsumeRecordInterface[]>([]);
const orders = ref<PaidOrder[]>([]);
const page = ref(1);
const pages = ref(0);
const loading = ref(false);
const money = (value: number) => Number(value).toFixed(2);
const vipActive = computed(() => Boolean(auth.profile?.isVip && auth.profile?.vipExpireTime && new Date(auth.profile.vipExpireTime).getTime() > Date.now()));
const profileForm = ref({ nickname: '', avatarUrl: '', intro: '' });
const passwordForm = ref({ currentPassword: '', newPassword: '', confirmPassword: '' });
const profileMessage = ref('');
const avatarUploading = ref(false);
const profileSaving = ref(false);
const passwordMessage = ref('');
const isSettings = computed(() => route.path === '/settings' && route.query.section !== 'account');
const title = computed(() => route.path === '/settings' && route.query.section === 'account' ? '账号资料' : String(route.meta.title || '个人中心'));
const accountLinks = [{ title: '我的书架', subtitle: '管理收藏与订阅专辑', icon: 'Library', to: '/library' }, { title: '最近收听', subtitle: '从上次停下的位置继续', icon: 'History', to: '/history' }, { title: '我的订单', subtitle: '查看购买与订单记录', icon: 'BookOpen', to: '/orders' }, { title: '会员中心', subtitle: '使用余额开通或续费会员', icon: 'Headphones', to: '/membership' }, { title: '我的钱包', subtitle: '查看真实余额与消费流水', icon: 'User', to: '/wallet' }, { title: '设置', subtitle: '调整网页收听偏好', icon: 'Settings', to: '/settings' }];

watch(() => auth.profile, (current) => {
  if (current) {
    profileForm.value = {
      nickname: current.nickname || '',
      avatarUrl: current.avatarUrl || '',
      intro: current.intro || '',
    };
  }
}, { immediate: true });

async function saveProfile() {
  if (profileSaving.value || avatarUploading.value) return;
  profileSaving.value = true;
  profileMessage.value = '';
  try {
    await auth.updateProfile(profileForm.value);
    library.notify('个人资料已保存。');
  } catch (failure) {
    profileMessage.value = failure instanceof Error ? failure.message : '资料保存失败。';
  } finally { profileSaving.value = false; }
}

async function savePassword() {
  passwordMessage.value = '';
  if (passwordForm.value.newPassword !== passwordForm.value.confirmPassword) {
    passwordMessage.value = '两次输入的新密码不一致。';
    return;
  }
  try {
    await auth.changePassword(passwordForm.value);
    passwordForm.value = { currentPassword: '', newPassword: '', confirmPassword: '' };
    library.notify('密码已更新。');
  } catch (failure) {
    passwordMessage.value = failure instanceof Error ? failure.message : '密码修改失败。';
  }
}

async function handleLogout() {
  await auth.logout();
  library.notify('已退出当前网页账号。');
  void router.push('/login');
}

async function loadCommerce() {
  plans.value = [];
  status.value = '';
  wallet.value = null; consumes.value = []; orders.value = []; pages.value = 0;
  if (isDemoMode) return;
  loading.value = true;
  try {
    if (route.path === '/membership' && auth.isAuthenticated) plans.value = (await order.getVipSettingList()).data;
    if (auth.isAuthenticated && route.path === '/wallet') {
      const [summary, records] = await Promise.all([order.getBalanceSummary(), order.getConsumeRecordList({ page: page.value, limit: 10 })]);
      wallet.value = summary.data; consumes.value = records.data.records; pages.value = records.data.pages;
    }
    if (auth.isAuthenticated && route.path === '/orders') {
      const result = await order.queryOrdeList({ page: page.value, limit: 10 });
      orders.value = result.data.records; pages.value = result.data.pages;
    }
  } catch (failure) { status.value = failure instanceof Error ? failure.message : '账户数据暂时无法加载'; }
  finally { loading.value = false; }
}
watch([() => route.path, () => auth.isAuthenticated], () => {
  page.value = 1; void loadCommerce();
}, { immediate: true });
function changePage(next: number) {
  if (loading.value) return;
  page.value = next; void loadCommerce();
}
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">MAKE ROOM FOR YOURSELF</span><h1>{{ title }}</h1><p>{{ isSettings ? '让声音，按照你喜欢的方式发生。' : '一段属于你的声音时光。' }}</p></div><span class="quiet-tag">{{ isDemoMode ? '离线体验' : (auth.isAuthenticated ? '已登录网页账号' : '未登录') }}</span></section>
  <ListeningAppearanceSettings v-if="isSettings" />
  <template v-if="isSettings"><section class="settings-panel"><h2>播放偏好</h2><div class="setting-row"><div><strong>播放倍速</strong><p>适合自己的速度，听得更自在。</p></div><button class="secondary-button" @click="player.cycleSpeed()">{{ player.speed }}×<AppIcon name="ChevronDown" :size="15" /></button></div><div class="setting-row"><div><strong>默认音量</strong><p>仅保存在当前浏览器。</p></div><input aria-label="设置音量" type="range" min="0" max="1" step="0.01" :value="player.volume" @input="player.setVolume(Number(($event.target as HTMLInputElement).value))" /></div><div class="setting-row"><div><strong>定时暂停</strong><p>让好声音陪你入眠。</p></div><button class="secondary-button" @click="player.cycleTimer()">{{ player.timerMinutes ? `${player.timerMinutes} 分钟` : '已关闭' }}</button></div><div class="setting-row"><div><strong>快速搜索</strong><p>在任何页面开始寻找好声音。</p></div><kbd>Ctrl / ⌘ + K</kbd></div></section><section class="settings-panel"><h2>关于此版本</h2><p>恋上听书 Web · Vue 3 + TypeScript</p><p class="soft-note">界面由本项目的 Stitch 设计与 Figma 草稿实现。示例封面用于展示，公共器乐示例仅供播放器体验。账号、会员、支付与真实内容服务的完成状态以实际接入为准。</p></section></template>
  <template v-else-if="route.path === '/settings' && route.query.section === 'account'">
    <section class="profile-banner">
      <span class="avatar large"><img v-if="auth.profile?.avatarUrl" :src="resolveMediaUrl(auth.profile.avatarUrl)" alt="" /><AppIcon v-else name="User" :size="36" /></span>
      <div>
        <span class="eyebrow">{{ auth.isAuthenticated ? 'WEB ACCOUNT' : 'HELLO, LISTENER' }}</span>
        <h2>{{ auth.profile?.nickname || '欢迎，听书人' }}</h2>
        <p v-if="auth.isAuthenticated">
          {{ auth.profile?.username || auth.profile?.phoneMasked || `用户 #${auth.profile?.id}` }}
          <span v-if="vipActive"> · VIP 会员</span>
          <span v-if="auth.profile?.boundProviders?.length"> · 已绑定 {{ auth.profile.boundProviders.join(' / ') }}</span>
        </p>
        <p v-else>{{ isDemoMode ? '当前为离线演示，本地书架保存在当前浏览器。' : '登录后可同步书架、购买内容与客服查询。' }}</p>
      </div>
      <div class="profile-actions">
        <template v-if="auth.isAuthenticated">
          <button class="secondary-button" @click="handleLogout"><AppIcon name="LogOut" :size="16" />退出登录</button>
        </template>
        <template v-else>
          <RouterLink class="primary-button" to="/login">账号登录<AppIcon name="ArrowRight" :size="16" /></RouterLink>
          <RouterLink class="secondary-button" to="/register">注册账号</RouterLink>
        </template>
      </div>
    </section>
    <div v-if="auth.isAuthenticated" class="profile-forms-grid">
      <form class="settings-panel auth-inline-panel" @submit.prevent="saveProfile">
        <h2>编辑个人资料</h2>
        <label class="auth-field"><span>昵称</span><input v-model="profileForm.nickname" maxlength="32" required /></label>
        <AvatarPicker v-model="profileForm.avatarUrl" :disabled="profileSaving" @busy="avatarUploading = $event" />
        <label class="auth-field"><span>个人简介</span><textarea v-model="profileForm.intro" rows="3" maxlength="200" placeholder="介绍一下你喜欢听的题材…"></textarea></label>
        <p v-if="profileMessage" class="error-panel">{{ profileMessage }}</p>
        <button class="primary-button" type="submit" :disabled="auth.loading || profileSaving || avatarUploading">{{ profileSaving ? '正在保存…' : '保存资料' }}</button>
      </form>
      <form class="settings-panel auth-inline-panel" @submit.prevent="savePassword">
        <h2>{{ auth.profile?.hasPassword ? '修改登录密码' : '设置登录密码' }}</h2>
        <label v-if="auth.profile?.hasPassword" class="auth-field"><span>当前密码</span><input v-model="passwordForm.currentPassword" type="password" autocomplete="current-password" required /></label>
        <label class="auth-field"><span>新密码</span><input v-model="passwordForm.newPassword" type="password" autocomplete="new-password" placeholder="至少 8 位，含字母与数字" required /></label>
        <label class="auth-field"><span>确认新密码</span><input v-model="passwordForm.confirmPassword" type="password" autocomplete="new-password" required /></label>
        <p v-if="passwordMessage" class="error-panel">{{ passwordMessage }}</p>
        <button class="secondary-button" type="submit" :disabled="auth.loading"><AppIcon name="Lock" :size="15" />更新密码</button>
      </form>
    </div>
    <div class="account-link-grid"><RouterLink v-for="item in accountLinks" :key="item.to" :to="item.to"><AppIcon :name="item.icon" :size="25" /><div><h3>{{ item.title }}</h3><p>{{ item.subtitle }}</p></div><AppIcon name="ChevronRight" :size="17" /></RouterLink></div>
  </template>
  <template v-else-if="route.path === '/membership'">
    <section class="membership-banner"><span class="eyebrow">MORE ROOM FOR GOOD STORIES</span><h2>{{ vipActive ? '继续你的会员时光' : '让每一段好声音，都值得期待。' }}</h2><p v-if="vipActive">会员有效期至 {{ auth.profile?.vipExpireTime }}</p><p>使用账户余额开通或续费。会员免费内容可直接收听，普通付费内容仍需单独购买。</p><p v-if="isDemoMode">当前为离线展示，不能购买。</p><RouterLink v-else-if="!auth.isAuthenticated" class="primary-button" to="/login?redirect=/membership">登录后查看会员方案</RouterLink></section>
    <p v-if="status" class="error-panel">{{ status }}</p><div v-if="plans.length" class="membership-plans"><article v-for="plan in plans" :key="plan.id"><h3>{{ plan.name }}</h3><strong>¥{{ money(plan.discountPrice) }}</strong><p>{{ plan.serviceMonth }} 个月 · {{ plan.intro }}</p><RouterLink class="secondary-button" :to="{ path: '/checkout', query: { itemType: '1003', itemId: plan.id } }">{{ vipActive ? '余额续费' : '余额开通' }}</RouterLink></article></div>
  </template>
  <template v-else>
    <p v-if="status" class="error-panel" role="alert">{{ status }}</p><p v-if="loading" class="loading-panel">正在加载账户记录…</p>
    <section v-if="isDemoMode || !auth.isAuthenticated" class="empty-state"><AppIcon name="Lock" :size="36" /><h2>{{ isDemoMode ? '离线展示不读取账户数据' : '请先登录账号' }}</h2><p>余额、订单与消费流水均从当前登录账号读取。</p><RouterLink v-if="!isDemoMode" class="primary-button" to="/login">账号登录</RouterLink></section>
    <template v-else>
      <section v-if="wallet" class="settings-panel"><span class="eyebrow">AVAILABLE BALANCE</span><h2>{{ wallet.unlimited ? '超管测试额度 · 不限额' : `¥${money(wallet.availableAmount)}` }}</h2><p v-if="wallet.unlimited">实际余额 ¥{{ money(wallet.availableAmount) }}；使用测试额度购买时仍记录真实金额消费流水。</p><p class="soft-note">本版本不提供外部充值。消费明细保留订单号，可与订单核对。</p></section>
      <section class="settings-panel"><h2>{{ route.path === '/wallet' ? '消费明细' : '我的订单' }}</h2>
        <template v-if="route.path === '/wallet'"><article v-for="item in consumes" :key="item.id" class="setting-row commerce-row"><div><strong>{{ item.title }}</strong><p>{{ item.createTime }} · {{ item.orderNo }}</p></div><strong>−¥{{ money(item.amount) }}</strong></article><p v-if="!loading && !consumes.length">暂无消费流水。</p></template>
        <template v-else><article v-for="item in orders" :key="item.id" class="setting-row commerce-row"><div><strong>{{ item.orderTitle }}</strong><p>{{ item.createTime }} · {{ item.orderStatusName }} · {{ item.payWayName }}</p><p>订单号：{{ item.orderNo }}</p></div><strong>¥{{ money(item.orderAmount) }}</strong></article><p v-if="!loading && !orders.length">暂无订单记录。</p></template>
        <div v-if="pages > 1" class="profile-actions"><button class="secondary-button" :disabled="loading || page <= 1" @click="changePage(page - 1)">上一页</button><span>{{ page }} / {{ pages }}</span><button class="secondary-button" :disabled="loading || page >= pages" @click="changePage(page + 1)">下一页</button></div>
      </section>
    </template>
  </template>
</template>

<style scoped>
.commerce-row{gap:20px}.commerce-row>div{min-width:0}.commerce-row p{overflow-wrap:anywhere}.commerce-row>strong{white-space:nowrap}.membership-plans .secondary-button{display:inline-flex;margin-top:12px}
</style>
