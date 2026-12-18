<script setup lang="ts">
import CreatorCertificationPanel from '../components/CreatorCertificationPanel.vue';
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
import HeroMediaPicker, { type HeroMedia } from '../components/HeroMediaPicker.vue';
import MediaHeroBackdrop from '../components/MediaHeroBackdrop.vue';
import ListeningAppearanceSettings from '../components/ListeningAppearanceSettings.vue';
import { resolveMediaUrl } from '../utils/media';
import ContentSkeleton from '../components/ContentSkeleton.vue';
import PlaybackSpeedControl from '../components/PlaybackSpeedControl.vue';
import { playbackSpeeds } from '../utils/playback';
import SleepTimerControl from '../components/SleepTimerControl.vue';
import SleepCountdown from '../components/SleepCountdown.vue';
import PictureInPictureSettings from '../components/PictureInPictureSettings.vue';
import VisualPreferencesSettings from '../components/VisualPreferencesSettings.vue';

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
const heroUploading = ref(false);
const profileHero = ref<HeroMedia>({ url: null, type: null });
const profileSaving = ref(false);
const passwordMessage = ref('');
const avatarFailed = ref(false);
watch(() => auth.profile?.avatarUrl, () => { avatarFailed.value = false; });
const isSettings = computed(() => route.path === '/settings' && route.query.section !== 'account');
const title = computed(() => route.path === '/settings' && route.query.section === 'account' ? '账号资料' : String(route.meta.title || '个人中心'));
const accountLinks = [{ title: '我的书架', subtitle: '管理收藏与订阅专辑', icon: 'Library', to: '/library' }, { title: '最近收听', subtitle: '从上次停下的位置继续', icon: 'History', to: '/history' }, { title: '我的订单', subtitle: '查看购买与订单记录', icon: 'BookOpen', to: '/orders' }, { title: '会员中心', subtitle: '使用余额开通或续费会员', icon: 'Headphones', to: '/membership' }, { title: '我的钱包', subtitle: '查看真实余额与消费流水', icon: 'User', to: '/wallet' }, { title: '设置', subtitle: '调整网页收听偏好', icon: 'Settings', to: '/settings' }];
accountLinks.splice(5, 0, { title: 'MCP API 密钥', subtitle: '管理外部 AI 工具的 Bearer 密钥与权限', icon: 'Key', to: '/mcp/connections' });

watch(() => auth.profile, (current) => {
  if (current) {
    profileHero.value = { url: current.heroBgUrl || null, type: current.heroBgType || null };
    profileForm.value = {
      nickname: current.nickname || '',
      avatarUrl: current.avatarUrl || '',
      intro: current.intro || '',
    };
  }
}, { immediate: true });

async function saveProfile() {
  if (profileSaving.value || avatarUploading.value || heroUploading.value) return;
  profileSaving.value = true;
  profileMessage.value = '';
  try {
    await auth.updateProfile({ ...profileForm.value, heroBgUrl: profileHero.value.url, heroBgType: profileHero.value.type });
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
  <div class="account-page">
  <section class="page-heading"><div><span class="eyebrow">MAKE ROOM FOR YOURSELF</span><h1>{{ title }}</h1><p>{{ isSettings ? '让声音，按照你喜欢的方式发生。' : '一段属于你的声音时光。' }}</p></div><span class="quiet-tag">{{ isDemoMode ? '离线体验' : (auth.isAuthenticated ? '已登录网页账号' : '未登录') }}</span></section>
  <div v-if="isSettings" class="settings-bento">
    <RouterLink class="mcp-shortcut" to="/mcp/connections"><span class="mcp-shortcut-icon"><AppIcon name="Key" :size="24" /></span><div><span class="eyebrow">连接你的工具</span><h2>AI 外部接入 · MCP API 密钥</h2><p>为 Magpie 等客户端分配权限，随时查看与撤销密钥。</p></div><AppIcon name="ArrowUpRight" :size="22" /></RouterLink>
    <ListeningAppearanceSettings class="settings-wide" />
    <PictureInPictureSettings />
    <VisualPreferencesSettings />
    <section class="settings-panel settings-wide"><h2>播放偏好</h2>
      <div class="setting-row"><div><strong>浏览器默认倍速</strong><p>仅此浏览器保存；专辑单独记忆的倍速优先。</p></div><select class="secondary-button" aria-label="浏览器默认播放倍速" :value="player.defaultSpeed" @change="player.setDefaultSpeed(Number(($event.target as HTMLSelectElement).value))"><option v-for="value in playbackSpeeds" :key="value" :value="value">{{ value }}×</option></select></div>
      <div v-if="player.album" class="setting-row"><div><strong>当前专辑倍速</strong><p>{{ player.album.title }} · {{ player.hasAlbumSpeed ? '使用专辑覆盖' : '跟随浏览器默认' }}</p></div><PlaybackSpeedControl /></div>
      <div class="setting-row"><div><strong>默认音量</strong><p>仅保存在当前浏览器。</p></div><input aria-label="设置音量" type="range" min="0" max="1" step="0.01" :value="player.volume" @input="player.setVolume(Number(($event.target as HTMLInputElement).value))" /></div>
      <div class="setting-row"><div><strong>智能回退</strong><p>仅恢复同一声音暂停时生效：暂停 30 秒～5 分钟回退 5 秒，5～30 分钟回退 10 秒，30 分钟及以上回退 30 秒；手动定位不叠加。仅此浏览器记忆。</p></div><button class="secondary-button" :aria-pressed="player.smartResumeEnabled" @click="player.setSmartResume(!player.smartResumeEnabled)">{{ player.smartResumeEnabled ? '已开启' : '已关闭' }}</button></div>
      <div class="setting-row"><div><strong>睡眠暂停</strong><p>自定义 1～180 分钟，或当前章节结束时暂停。</p><SleepCountdown /></div><SleepTimerControl /></div>
      <div class="setting-row"><div><strong>快速搜索</strong><p>在任何页面开始寻找好声音。</p></div><kbd>Ctrl / ⌘ + K</kbd></div>
    </section>
    <section class="settings-panel settings-wide"><h2>关于此版本</h2><p>恋上听书 Web · Vue 3 + TypeScript</p><p class="soft-note">界面沿用本项目的 Stitch 与 Figma 设计。离线内容不代表真实媒体；演示音源未配置时不提供演示播放。账号、会员与支付以实际服务端状态为准。</p></section>
  </div>
  <template v-else-if="route.path === '/settings' && route.query.section === 'account'">
    <CreatorCertificationPanel v-if="auth.isAuthenticated" />
    <section class="profile-banner">
      <MediaHeroBackdrop :url="auth.profile?.heroBgUrl" :type="auth.profile?.heroBgType" :cover="auth.profile?.avatarUrl" :album-id="auth.profile?.id" />
      <span class="avatar large"><img v-if="auth.profile?.avatarUrl && !avatarFailed" :src="resolveMediaUrl(auth.profile.avatarUrl)" alt="个人头像" width="88" height="88" decoding="async" @error="avatarFailed = true" /><AppIcon v-else name="User" :size="36" /></span>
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
        <template v-if="auth.isAuthenticated"></template>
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
        <HeroMediaPicker v-model="profileHero" :disabled="profileSaving || isDemoMode" :cover="profileForm.avatarUrl" :title="profileForm.nickname" @busy="heroUploading = $event" />
        <label class="auth-field"><span>个人简介</span><textarea v-model="profileForm.intro" rows="3" maxlength="200" placeholder="介绍一下你喜欢听的题材…"></textarea></label>
        <p v-if="profileMessage" class="error-panel">{{ profileMessage }}</p>
        <button class="primary-button" type="submit" :disabled="auth.loading || profileSaving || avatarUploading || heroUploading">{{ profileSaving ? '正在保存…' : '保存资料' }}</button>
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
    <section v-if="auth.isAuthenticated" class="danger-zone-card"><strong>账户操作</strong><p>退出当前账号后，本机仍保留的游客偏好不会被删除。</p><button class="btn-danger-ghost" type="button" @click="handleLogout"><AppIcon name="LogOut" :size="15" />退出登录</button></section>
    <div class="account-link-grid"><RouterLink v-for="item in accountLinks" :key="item.to" :to="item.to"><AppIcon :name="item.icon" :size="25" /><div><h3>{{ item.title }}</h3><p>{{ item.subtitle }}</p></div><AppIcon name="ChevronRight" :size="17" /></RouterLink></div>
  </template>
  <template v-else-if="route.path === '/membership'">
    <section class="membership-banner"><span class="eyebrow">MORE ROOM FOR GOOD STORIES</span><h2>{{ vipActive ? '继续你的会员时光' : '让每一段好声音，都值得期待。' }}</h2><p v-if="vipActive">会员有效期至 {{ auth.profile?.vipExpireTime }}</p><p>使用账户余额开通或续费。会员免费内容可直接收听，普通付费内容仍需单独购买。</p><p v-if="isDemoMode">当前为离线展示，不能购买。</p><RouterLink v-else-if="!auth.isAuthenticated" class="primary-button" to="/login?redirect=/membership">登录后查看会员方案</RouterLink></section>
    <p v-if="status" class="error-panel" role="alert">{{ status }}</p><ContentSkeleton v-if="loading" variant="cards" :count="3" label="正在读取会员方案" /><div v-else-if="plans.length" class="membership-plans"><article v-for="plan in plans" :key="plan.id"><h3>{{ plan.name }}</h3><strong>¥{{ money(plan.discountPrice) }}</strong><p>{{ plan.serviceMonth }} 个月 · {{ plan.intro }}</p><RouterLink class="secondary-button" :to="{ path: '/checkout', query: { itemType: '1003', itemId: plan.id } }">{{ vipActive ? '余额续费' : '余额开通' }}</RouterLink></article></div>
  </template>
  <template v-else>
    <p v-if="status" class="error-panel" role="alert">{{ status }}</p><ContentSkeleton v-if="loading" variant="rows" label="正在读取账户记录" />
    <section v-if="isDemoMode || !auth.isAuthenticated" class="empty-state"><AppIcon name="Lock" :size="36" /><h2>{{ isDemoMode ? '离线展示不读取账户数据' : '请先登录账号' }}</h2><p>余额、订单与消费流水均从当前登录账号读取。</p><RouterLink v-if="!isDemoMode" class="primary-button" to="/login">账号登录</RouterLink></section>
    <template v-else>
      <section v-if="wallet" class="settings-panel"><span class="eyebrow">AVAILABLE BALANCE</span><h2>{{ wallet.unlimited ? '超管测试额度 · 不限额' : `¥${money(wallet.availableAmount)}` }}</h2><p v-if="wallet.unlimited">实际余额 ¥{{ money(wallet.availableAmount) }}；使用测试额度购买时仍记录真实金额消费流水。</p><p class="soft-note">本版本不提供外部充值。消费明细保留订单号，可与订单核对。</p></section>
      <section class="settings-panel"><h2>{{ route.path === '/wallet' ? '消费明细' : '我的订单' }}</h2>
        <template v-if="route.path === '/wallet'"><article v-for="item in consumes" :key="item.id" class="setting-row commerce-row"><div><strong>{{ item.title }}</strong><p>{{ item.createTime }} <RouterLink v-if="item.orderNo" class="text-link" :to="`/orders/${encodeURIComponent(item.orderNo)}`">查看订单</RouterLink></p></div><strong>−¥{{ money(item.amount) }}</strong></article><p v-if="!loading && !consumes.length">暂无消费流水。</p></template>
        <template v-else><article v-for="item in orders" :key="item.id" class="setting-row commerce-row"><div><RouterLink class="text-link" :to="`/orders/${encodeURIComponent(item.orderNo)}`">{{ item.orderTitle }}</RouterLink><p>{{ item.createTime }} · {{ item.orderStatusName }} · {{ item.payWayName }}</p><p>订单号：{{ item.orderNo }}</p></div><strong>¥{{ money(item.orderAmount) }}</strong></article><p v-if="!loading && !orders.length">暂无订单记录。</p></template>
        <div v-if="pages > 1" class="profile-actions"><button class="secondary-button" :disabled="loading || page <= 1" @click="changePage(page - 1)">上一页</button><span>{{ page }} / {{ pages }}</span><button class="secondary-button" :disabled="loading || page >= pages" @click="changePage(page + 1)">下一页</button></div>
      </section>
    </template>
  </template>
  </div>
</template>

<style scoped>
.account-page .settings-panel{max-width:none;width:100%;box-sizing:border-box}
.settings-bento{display:grid;grid-template-columns:minmax(0,1fr);gap:20px;align-items:start;min-width:0}
.mcp-shortcut{display:flex;align-items:center;gap:18px;min-width:0;padding:24px 26px;border:1px solid var(--border-subtle);border-radius:var(--radius-panel);background:var(--surface-elevated);color:var(--text)}
.mcp-shortcut:hover{background:var(--surface-hover)}.mcp-shortcut>div{flex:1;min-width:0}.mcp-shortcut h2{font-size:20px;letter-spacing:-.03em;margin:5px 0}.mcp-shortcut p{font-size:12px;color:var(--muted);line-height:1.7}.mcp-shortcut-icon{display:grid;place-items:center;width:46px;height:46px;flex-shrink:0;border-radius:12px;background:var(--surface-base);color:var(--primary)}
.account-page .profile-banner{position:relative;isolation:isolate;overflow:hidden}.account-page .profile-banner>:not(.media-hero-backdrop){position:relative;z-index:1}
.account-page{display:grid;gap:26px;min-width:0;font-variant-numeric:tabular-nums}.account-page .page-heading{margin:0;flex-wrap:wrap;gap:16px}.account-page .page-heading h1{font-size:clamp(28px,3.5vw,42px);letter-spacing:-.04em}.account-page .settings-panel{margin:0;padding:26px;border:1px solid var(--border-subtle);border-radius:var(--radius-panel);background:var(--surface-elevated);min-width:0}.account-page .settings-panel h2{font-size:22px;margin-bottom:20px}.account-page .setting-row{display:flex;align-items:center;justify-content:space-between;gap:20px;padding:18px 0;border-color:var(--border-subtle);min-width:0}.account-page .setting-row>div{min-width:0}.account-page .setting-row p{font-size:12px;color:var(--muted);line-height:1.8;overflow-wrap:anywhere}.account-page .setting-row>input[type=range]{max-width:160px;accent-color:var(--primary)}
.account-page .profile-banner,.account-page .membership-banner{display:flex;align-items:center;gap:24px;padding:32px;border:0;border-radius:var(--radius-panel);background:radial-gradient(ellipse at 85% 0,var(--surface-hover),transparent 70%),var(--input-bg);color:var(--text)}.account-page .profile-banner>div{min-width:0}.account-page .profile-banner h2,.account-page .membership-banner h2{font-size:clamp(25px,3vw,36px);letter-spacing:-.03em;margin:12px 0;overflow-wrap:anywhere}.account-page .profile-banner p,.account-page .membership-banner p{color:var(--muted);font-size:12px;line-height:1.9;overflow-wrap:anywhere}.account-page .avatar.large{display:grid;place-items:center;width:88px;height:88px;aspect-ratio:1;flex-shrink:0;border-radius:50%;background:var(--surface-elevated);overflow:hidden}.account-page .avatar img{width:100%;height:100%;object-fit:cover}.account-page .profile-actions{display:flex;align-items:center;flex-wrap:wrap;gap:12px}.account-page .profile-forms-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:24px}.account-page .auth-inline-panel{display:grid;align-content:start;gap:18px}.account-page .auth-inline-panel h2{margin:0}.account-page .auth-field{display:grid;gap:9px;font-size:12px;color:var(--muted)}.account-page .auth-field input,.account-page .auth-field textarea{width:100%;min-width:0;padding:12px 14px;background:var(--input-bg);border:1px solid var(--border-default);border-radius:var(--radius-control);color:var(--text);font:inherit;transition:background-color var(--motion-hover)}.account-page .auth-field textarea{resize:vertical}.account-page .auth-field :is(input,textarea):focus{border-color:var(--primary);box-shadow:0 0 0 3px var(--accent-soft)}
.account-page .membership-banner{display:grid;gap:12px}.account-page .membership-banner>h2,.account-page .membership-banner>p{margin:0}.account-page .membership-banner>a{justify-self:start}.account-page .membership-plans{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:20px}.account-page .membership-plans article{min-width:0;padding:26px;border:1px solid var(--border-default);border-radius:var(--radius-panel);background:var(--surface-elevated);color:var(--text)}.account-page .membership-plans article>strong{display:block;font-size:30px;margin:18px 0;color:var(--text)}.account-page .membership-plans p{font-size:12px;color:var(--muted);line-height:1.8;overflow-wrap:anywhere}.account-page .membership-plans .secondary-button{display:inline-flex;margin-top:18px}
.account-page .account-link-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:14px}.account-page .account-link-grid>a{display:flex;align-items:center;gap:12px;min-width:0;padding:22px;border-radius:var(--radius-panel);background:var(--surface-elevated);transition:background-color var(--motion-hover)}.account-page .account-link-grid>a:hover{background:var(--surface-hover)}.account-page .account-link-grid>a>div{flex:1;min-width:0}.account-page .account-link-grid svg{flex-shrink:0;color:var(--muted)}.account-page .account-link-grid h3{font-size:14px}.account-page .account-link-grid p{font-size:11px;color:var(--muted);line-height:1.8;margin-top:6px}.commerce-row>strong{white-space:nowrap;flex-shrink:0}.account-page :is(button,a,input,textarea):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}
@media(max-width:1000px){.account-page .account-link-grid{grid-template-columns:repeat(2,minmax(0,1fr))}.account-page .profile-forms-grid{grid-template-columns:1fr}.account-page .membership-plans{grid-template-columns:repeat(2,minmax(0,1fr))}}@media(max-width:720px){.account-page{gap:22px}.account-page .settings-panel{padding:22px 18px}.account-page .profile-banner{flex-wrap:wrap;padding:24px 18px}.account-page .membership-banner{padding:24px 18px}.account-page .profile-actions{width:100%}.account-page .membership-plans,.account-page .account-link-grid{grid-template-columns:1fr}.account-page .setting-row{flex-wrap:wrap}.commerce-row>strong{margin-left:auto}.account-page .auth-field input,.account-page .auth-field textarea{font-size:16px}}
@media(prefers-reduced-motion:reduce){.account-page .account-link-grid>a,.account-page .auth-field :is(input,textarea){transition:none}}
.account-page button[type=submit]{scroll-margin-bottom:calc(var(--player) + 100px)}
@media(min-width:721px){.account-link-grid strong,.setting-row strong{font-size:13.5px}.account-link-grid p,.setting-row p{font-size:12px;line-height:var(--body-leading,1.65)}}
@container main-canvas (min-width:920px){.settings-bento{grid-template-columns:repeat(2,minmax(0,1fr))}.settings-wide,.mcp-shortcut{grid-column:1/-1}}
@container main-canvas (max-width:1000px){.account-page .profile-forms-grid{grid-template-columns:1fr}.account-page .account-link-grid,.account-page .membership-plans{grid-template-columns:repeat(2,minmax(0,1fr))}}
@container main-canvas (max-width:620px){.account-page .account-link-grid,.account-page .membership-plans{grid-template-columns:1fr}.account-page .setting-row{flex-wrap:wrap}.mcp-shortcut{padding:20px;gap:12px}.mcp-shortcut h2{font-size:17px}}
</style>
