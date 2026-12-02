<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { order } from '../api';
import type { VipSettingInterface } from '../api/order/interfaces';
import { isDemoMode } from '../config';
import { useLibraryStore } from '../stores/library';
import { usePlayerStore } from '../stores/player';
import AppIcon from '../components/AppIcon.vue';

const route = useRoute();
const library = useLibraryStore();
const player = usePlayerStore();
const plans = ref<VipSettingInterface[]>([]);
const status = ref('');
const isSettings = computed(() => route.path === '/settings');
const title = computed(() => String(route.meta.title || '个人中心'));
const accountLinks = [{ title: '我的书架', subtitle: '在本地收藏喜欢的声音', icon: 'Library', to: '/library' }, { title: '最近收听', subtitle: '从上次停下的位置继续', icon: 'History', to: '/history' }, { title: '我的订单', subtitle: '账号服务接入后查看', icon: 'BookOpen', to: '/orders' }, { title: '会员中心', subtitle: '会员与支付能力尚未启用', icon: 'Headphones', to: '/membership' }, { title: '我的钱包', subtitle: '真实余额与充值待接入', icon: 'User', to: '/wallet' }, { title: '设置', subtitle: '调整网页收听偏好', icon: 'Settings', to: '/settings' }];

watch(() => route.path, async () => {
  plans.value = [];
  status.value = '';
  if (route.path === '/membership' && !isDemoMode) {
    try { plans.value = (await order.getVipSettingList()).data; }
    catch (failure) { status.value = failure instanceof Error ? failure.message : '会员方案暂时无法加载'; }
  }
}, { immediate: true });
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">MAKE ROOM FOR YOURSELF</span><h1>{{ title }}</h1><p>{{ isSettings ? '让声音，按照你喜欢的方式发生。' : '一段属于你的声音时光。' }}</p></div><span class="quiet-tag">{{ isDemoMode ? '离线体验' : '账号功能待接入' }}</span></section>
  <template v-if="isSettings"><section class="settings-panel"><h2>播放偏好</h2><div class="setting-row"><div><strong>播放倍速</strong><p>适合自己的速度，听得更自在。</p></div><button class="secondary-button" @click="player.cycleSpeed()">{{ player.speed }}×<AppIcon name="ChevronDown" :size="15" /></button></div><div class="setting-row"><div><strong>默认音量</strong><p>仅保存在当前浏览器。</p></div><input aria-label="设置音量" type="range" min="0" max="1" step="0.01" :value="player.volume" @input="player.setVolume(Number(($event.target as HTMLInputElement).value))" /></div><div class="setting-row"><div><strong>定时暂停</strong><p>让好声音陪你入眠。</p></div><button class="secondary-button" @click="player.cycleTimer()">{{ player.timerMinutes ? `${player.timerMinutes} 分钟` : '已关闭' }}</button></div><div class="setting-row"><div><strong>快速搜索</strong><p>在任何页面开始寻找好声音。</p></div><kbd>Ctrl / ⌘ + K</kbd></div></section><section class="settings-panel"><h2>关于此版本</h2><p>恋上听书 Web · Vue 3 + TypeScript</p><p class="soft-note">界面由本项目的 Stitch 设计与 Figma 草稿实现。示例封面用于展示，公共器乐示例仅供播放器体验。账号、会员、支付与真实内容服务的完成状态以实际接入为准。</p></section></template>
  <template v-else-if="route.path === '/profile'"><section class="profile-banner"><span class="avatar large"><AppIcon name="User" :size="36" /></span><div><span class="eyebrow">HELLO, LISTENER</span><h2>欢迎，听书人</h2><p>你的本地书架，已经准备好了。</p></div><button class="primary-button" @click="library.loginOpen = true">账号服务<AppIcon name="ArrowRight" :size="16" /></button></section><div class="account-link-grid"><RouterLink v-for="item in accountLinks" :key="item.to" :to="item.to"><AppIcon :name="item.icon" :size="25" /><div><h3>{{ item.title }}</h3><p>{{ item.subtitle }}</p></div><AppIcon name="ChevronRight" :size="17" /></RouterLink></div></template>
  <template v-else-if="route.path === '/membership'"><section class="membership-banner"><span class="eyebrow">MORE ROOM FOR GOOD STORIES</span><h2>让每一段好声音，<br />都值得期待。</h2><p>会员方案将在内容服务接通后展示。当前不会生成付款二维码或发起真实支付。</p><button class="primary-button" @click="library.notify('支付流程已保留，商户与网页支付尚未配置。')">了解当前支付状态<AppIcon name="ArrowRight" :size="17" /></button></section><p v-if="status" class="error-panel">{{ status }}</p><div v-if="plans.length" class="membership-plans"><article v-for="plan in plans" :key="plan.id"><h3>{{ plan.name }}</h3><strong>¥{{ plan.discountPrice }}</strong><p>{{ plan.intro }}</p><button class="secondary-button" @click="library.notify('当前尚未启用真实支付。')">支付暂未开放</button></article></div></template>
  <section v-else class="empty-state account-empty"><AppIcon :name="route.path === '/live' ? 'Radio' : route.path === '/wallet' ? 'User' : 'BookOpen'" :size="44" /><h2>{{ route.path === '/orders' ? '你的每一次选择，都值得被认真记录' : route.path === '/wallet' ? '钱包服务尚未连接' : '直播电台正在准备中' }}</h2><p>{{ route.path === '/orders' ? '连接真实账号服务后，这里会显示你的订单，不会使用演示订单代替。' : route.path === '/wallet' ? '当前不显示虚构余额，也不会发起充值。' : '当前工作区尚未提供完整直播服务，页面不模拟开播或实时在线人数。' }}</p><RouterLink class="primary-button" to="/">先去听听好声音<AppIcon name="ArrowRight" :size="17" /></RouterLink></section>
</template>
