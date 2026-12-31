<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { order } from '../api';
import type { BalanceSummary, OrderInterface } from '../api/order/interfaces';
import { isDemoMode } from '../config';
import { useAuthStore } from '../stores/auth';
import AppIcon from '../components/AppIcon.vue';
import ContentSkeleton from '../components/ContentSkeleton.vue';

import { onReconnect } from '../composables/useConnectivity';

const route = useRoute();
const router = useRouter();
const auth = useAuthStore();
const quote = ref<OrderInterface | null>(null);
const balance = ref<BalanceSummary | null>(null);
const busy = ref(false);
const error = ref('');
const orderNo = ref('');
const fulfillment = ref('');
let generation = 0;
const pending = ref('');
const journal = computed(() => 'bookworm.balance.v1.' + [auth.profile?.id, route.query.itemType, Number(route.query.itemId)].join('.'));
function clearTrade(key: string, trade: string) {
  try { if (localStorage.getItem(key) === trade) localStorage.removeItem(key); } catch { /* 下次仍可查原订单 */ }
  if (key === journal.value && pending.value === trade) pending.value = '';
}
async function reconcile() {
  if (busy.value || !pending.value || !auth.isAuthenticated || !navigator.onLine || localStorage.getItem('token') !== auth.token) return;
  const version = generation, key = journal.value, trade = pending.value;
  busy.value = true; error.value = '';
  try {
    const { data } = await order.balanceResult(trade);
    if (generation !== version) return;
    if (data.status !== 'found' || !data.orderNo) {
      error.value = '尚未查到关联订单。即使报价已过期，也请先核对订单和余额流水，勿重复付款。';
      return;
    }
    orderNo.value = String(data.orderNo);
    await router.replace('/orders/' + encodeURIComponent(orderNo.value));
    clearTrade(key, trade);
  } catch { if (version === generation) error.value = '暂时无法核对结果，请稍后重查或查看我的订单。'; }
  finally { if (generation === version) busy.value = false; }
}
onReconnect(() => { if (pending.value) void reconcile(); });
const insufficient = computed(() => balance.value && quote.value && !balance.value.unlimited && Number(balance.value.availableAmount) < Number(quote.value.orderAmount));
const money = (value: number | string) => Number(value).toFixed(2);
const returnAlbum = computed(() => /^\d+$/.test(String(route.query.albumId || '')) ? `/album/${route.query.albumId}` : '/membership');

async function load() {
  const current = ++generation;
  busy.value = false;
  pending.value = '';
  quote.value = null; balance.value = null; error.value = ''; orderNo.value = ''; fulfillment.value = '';
  if (isDemoMode || !auth.isAuthenticated) return;
  const itemType = String(route.query.itemType || '');
  const itemId = Number(route.query.itemId);
  if (!['1001', '1002', '1003'].includes(itemType) || !Number.isSafeInteger(itemId) || itemId <= 0) { error.value = '购买项目无效，请从专辑或会员中心重新进入。'; return; }
  try {
    pending.value = localStorage.getItem(journal.value) || '';
    if (pending.value) { await reconcile(); return; }
  } catch { error.value = '无法读取本机交易记录，请先核对我的订单。'; return; }
  busy.value = true;
  try {
    const [checkout, account] = await Promise.all([
      order.getSubmitOrderInfo({ itemType, itemId, ...(itemType === '1002' ? { trackCount: 0 } : {}) }),
      order.getBalanceSummary(),
    ]);
    if (generation !== current) return;
    quote.value = checkout.data; balance.value = account.data;
  } catch (failure) { if (generation === current) error.value = failure instanceof Error ? failure.message : '结算读取失败'; }
  finally { if (generation === current) busy.value = false; }
}

async function pay() {
  const version = generation;
  if (!navigator.locks) return submitPayment();
  await navigator.locks.request(journal.value, { ifAvailable: true }, async lock => {
    if (version !== generation) return;
    if (!lock) { error.value = '另一个标签页正在处理这笔交易，请先查看我的订单。'; return; }
    await submitPayment();
  });
}

async function submitPayment() {
  if (!quote.value || busy.value || insufficient.value || orderNo.value) return;
  if (!navigator.onLine || !auth.isAuthenticated || pending.value) return;
  if (localStorage.getItem('token') !== auth.token) { error.value = '账号已变化，请重新核对身份。'; return; }
  const current = generation, key = journal.value, trade = quote.value.tradeNo;
  if (!trade || !/^[a-zA-Z0-9_-]{1,64}$/.test(trade)) { error.value = '交易编号无效，请刷新报价。'; return; }
  try {
    const previous = localStorage.getItem(key);
    if (previous) { pending.value = previous; await reconcile(); return; }
    localStorage.setItem(key, trade);
    pending.value = trade;
  } catch { error.value = '无法保留交易编号，尚未发起付款。'; return; }
  busy.value = true; error.value = '';
  try {
    const response = await order.submitOrder({ ...quote.value, payWay: '1103' });
    if (current !== generation) return;
    if (!response.data?.orderNo) throw new Error('未收到订单号，请先核对原交易。');
    orderNo.value = String(response.data.orderNo);
    fulfillment.value = response.data.fulfillmentStatus || 'pending';
    await router.replace('/orders/' + encodeURIComponent(orderNo.value));
    clearTrade(key, trade);
  } catch (failure) { if (current === generation) error.value = failure instanceof Error ? failure.message : '支付结果待核对，可到我的订单查看'; }
  finally { if (current === generation) busy.value = false; }
}
watch([() => route.fullPath, () => auth.isAuthenticated, () => auth.profile?.id], () => void load(), { immediate: true, flush: 'sync' });
onBeforeUnmount(() => { generation++; });
</script>

<template>
  <div class="checkout-page">
  <section class="page-heading"><div><span class="eyebrow">BALANCE CHECKOUT</span><h1>账户余额结算</h1><p>核对商品与金额，再确认支付。</p></div><RouterLink class="text-link" to="/orders">我的订单<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  <section v-if="isDemoMode || !auth.isAuthenticated" class="empty-state"><AppIcon name="Lock" :size="36" /><h2>{{ isDemoMode ? '离线展示不支持付款' : '请先登录账号' }}</h2><p>购买、余额与权益均以服务端记录为准。</p><RouterLink v-if="!isDemoMode" class="primary-button" :to="{ path: '/login', query: { redirect: route.fullPath } }">账号登录</RouterLink></section>
  <p v-if="error" class="error-panel" role="alert">{{ error }}</p>
  <section v-if="pending && auth.isAuthenticated" class="checkout-card" aria-live="polite">
    <h2>{{ busy ? '正在处理原交易' : '付款结果待核对' }}</h2>
    <p>交易编号 {{ pending }}</p>
    <p>这里只查询原交易，不会再次付款。</p>
    <button type="button" class="secondary-button" :disabled="busy" @click="reconcile">核对付款结果</button>
    <RouterLink class="text-link" to="/orders">查看我的订单</RouterLink>
  </section>
  <ContentSkeleton v-else-if="busy && !quote" variant="rows" label="正在读取结算单与账户余额" />
  <div v-if="!pending && quote && balance" class="checkout-grid">
    <section class="checkout-card"><span class="eyebrow">01 / ORDER SUMMARY</span><h2>订单明细</h2><span class="quiet-tag">{{ route.query.itemType === '1001' ? '整专辑购买' : route.query.itemType === '1002' ? '单曲购买' : '会员方案' }}</span><article v-for="item in quote.orderDetailVoList" :key="item.itemId" class="checkout-line"><strong>{{ item.itemName }}</strong><span>¥{{ money(item.itemPrice) }}</span></article><div class="checkout-line"><span>原价</span><span>¥{{ money(quote.originalAmount) }}</span></div><div class="checkout-line"><span>优惠</span><span>−¥{{ money(quote.derateAmount) }}</span></div><div class="checkout-line checkout-total"><strong>实付金额</strong><strong class="checkout-amount">¥{{ money(quote.orderAmount) }}</strong></div></section>
    <section class="checkout-card checkout-payment" :aria-busy="busy"><span class="eyebrow">02 / ACCOUNT BALANCE</span><h2>账户余额</h2><strong class="checkout-amount">{{ balance.unlimited ? '超管测试额度 · 不限额' : `¥${money(balance.availableAmount)}` }}</strong><p class="soft-note">{{ balance.unlimited ? '每笔订单按实际金额记录消费流水，真实账户余额保持不变。' : '支付后从账户余额扣减。本版本未开放外部充值。' }}</p><p v-if="insufficient && !orderNo" class="error-panel">余额不足，无法完成本次支付。</p><button v-if="!orderNo" class="primary-button" :disabled="busy || Boolean(insufficient)" @click="pay"><AppIcon name="Lock" :size="16" />{{ busy ? '正在支付…' : `确认余额支付 ¥${money(quote.orderAmount)}` }}</button><template v-else><h3 role="status">{{ fulfillment === 'completed' ? '权益已到账' : '已支付 · 权益处理中' }}</h3><p class="soft-note">订单号：{{ orderNo }}</p><p v-if="fulfillment !== 'completed'">无需重复支付，后台会继续处理。</p><RouterLink v-else class="primary-button" :to="returnAlbum">{{ route.query.albumId ? '返回专辑收听' : '查看会员状态' }}</RouterLink></template>
    </section>
  </div>
  </div>
</template>

<style scoped>
.checkout-page{display:grid;gap:26px;min-width:0;font-variant-numeric:tabular-nums}.checkout-page .page-heading{margin:0;gap:16px;flex-wrap:wrap}.checkout-page .page-heading h1{font-size:clamp(28px,3.6vw,42px);letter-spacing:-.04em}.checkout-grid{display:grid;grid-template-columns:minmax(0,1.4fr) minmax(280px,1fr);gap:24px;align-items:start}.checkout-card{min-width:0;padding:28px;background:var(--surface-elevated);border:1px solid var(--border-subtle);border-radius:var(--radius-panel)}.checkout-card h2{font-size:23px;margin:12px 0 22px}.checkout-line{display:flex;align-items:flex-start;justify-content:space-between;gap:20px;padding:18px 0;border-bottom:1px solid var(--border-subtle);font-size:13px;line-height:1.8}.checkout-line>strong:first-child{min-width:0;overflow-wrap:anywhere}.checkout-line>span:last-child{white-space:nowrap;flex-shrink:0}.checkout-total{align-items:center;border:0;padding-bottom:0}.checkout-amount{display:block;font-size:clamp(22px,2.4vw,30px);font-weight:750;color:var(--text);overflow-wrap:anywhere}.checkout-payment{position:sticky;top:84px}.checkout-card .primary-button{margin-top:22px;width:100%;min-height:46px;border-radius:var(--radius-pill);white-space:normal;text-align:center}.checkout-card .soft-note{margin-top:18px;font-size:12px;line-height:1.9;overflow-wrap:anywhere;color:var(--muted)}.checkout-card h3{color:var(--primary);font-size:19px;margin-top:24px}.checkout-card>p{line-height:1.8;font-size:12px}.checkout-page :is(a,button):focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}@media(max-width:900px){.checkout-grid{grid-template-columns:1fr}.checkout-payment{position:static}}@media(max-width:720px){.checkout-card{padding:24px 18px}.checkout-line{gap:12px}.checkout-total{flex-wrap:wrap}.checkout-card .quiet-tag{white-space:normal}}
.checkout-payment .primary-button{scroll-margin-bottom:calc(var(--player) + 100px)}
</style>
