<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { order } from '../api';
import type { BalanceSummary, OrderInterface } from '../api/order/interfaces';
import { isDemoMode } from '../config';
import { useAuthStore } from '../stores/auth';
import AppIcon from '../components/AppIcon.vue';

const route = useRoute();
const auth = useAuthStore();
const quote = ref<OrderInterface | null>(null);
const balance = ref<BalanceSummary | null>(null);
const busy = ref(false);
const error = ref('');
const orderNo = ref('');
const fulfillment = ref('');
let timer: ReturnType<typeof setTimeout> | undefined;
let generation = 0;
const insufficient = computed(() => balance.value && quote.value && !balance.value.unlimited && Number(balance.value.availableAmount) < Number(quote.value.orderAmount));
const money = (value: number | string) => Number(value).toFixed(2);
const returnAlbum = computed(() => /^\d+$/.test(String(route.query.albumId || '')) ? `/album/${route.query.albumId}` : '/membership');

async function load() {
  const current = ++generation;
  clearTimeout(timer);
  quote.value = null; balance.value = null; error.value = ''; orderNo.value = ''; fulfillment.value = '';
  if (isDemoMode || !auth.isAuthenticated) return;
  const itemType = String(route.query.itemType || '');
  const itemId = Number(route.query.itemId);
  if (!['1001', '1002', '1003'].includes(itemType) || !Number.isSafeInteger(itemId) || itemId <= 0) { error.value = '购买项目无效，请从专辑或会员中心重新进入。'; return; }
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

async function refreshStatus(current = generation) {
  try {
    const response = await order.getBalanceStatus(orderNo.value);
    if (current !== generation) return;
    fulfillment.value = response.data.fulfillmentStatus || 'pending';
    error.value = '';
    if (fulfillment.value === 'completed') { await auth.initialize(); return; }
  } catch { if (current === generation) error.value = '已提交支付，状态查询暂不可用。请勿重新购买，可到我的订单查看。'; }
  if (current === generation) timer = setTimeout(() => void refreshStatus(current), 4000);
}

async function pay() {
  if (!quote.value || busy.value || insufficient.value || orderNo.value) return;
  const current = generation;
  busy.value = true; error.value = '';
  try {
    const response = await order.submitOrder({ ...quote.value, payWay: '1103' });
    if (current !== generation) return;
    orderNo.value = String(response.data.orderNo);
    fulfillment.value = response.data.fulfillmentStatus || 'pending';
    try { balance.value = (await order.getBalanceSummary()).data; } catch { }
    if (current === generation) await refreshStatus(current);
  } catch (failure) { error.value = failure instanceof Error ? failure.message : '支付未完成，可使用同一结算单重试'; }
  finally { busy.value = false; }
}
watch([() => route.fullPath, () => auth.isAuthenticated], () => void load(), { immediate: true });
onBeforeUnmount(() => { generation++; clearTimeout(timer); });
</script>

<template>
  <section class="page-heading"><div><span class="eyebrow">BALANCE CHECKOUT</span><h1>账户余额结算</h1><p>核对商品与金额，再确认支付。</p></div><RouterLink class="text-link" to="/orders">我的订单<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
  <section v-if="isDemoMode || !auth.isAuthenticated" class="empty-state"><AppIcon name="Lock" :size="36" /><h2>{{ isDemoMode ? '离线展示不支持付款' : '请先登录账号' }}</h2><p>购买、余额与权益均以服务端记录为准。</p><RouterLink v-if="!isDemoMode" class="primary-button" :to="{ path: '/login', query: { redirect: route.fullPath } }">账号登录</RouterLink></section>
  <p v-if="error" class="error-panel" role="alert">{{ error }}</p>
  <p v-if="busy && !quote" class="loading-panel">正在读取结算单…</p>
  <div v-if="quote && balance" class="checkout-grid">
    <section class="settings-panel checkout-card"><span class="eyebrow">01 / ORDER SUMMARY</span><h2>订单明细</h2><article v-for="item in quote.orderDetailVoList" :key="item.itemId" class="setting-row"><strong>{{ item.itemName }}</strong><span>¥{{ money(item.itemPrice) }}</span></article><div class="setting-row"><span>原价</span><span>¥{{ money(quote.originalAmount) }}</span></div><div class="setting-row"><span>优惠</span><span>−¥{{ money(quote.derateAmount) }}</span></div><div class="setting-row"><strong>实付金额</strong><strong class="checkout-amount">¥{{ money(quote.orderAmount) }}</strong></div></section>
    <section class="settings-panel checkout-card"><span class="eyebrow">02 / ACCOUNT BALANCE</span><h2>账户余额</h2><strong class="checkout-amount">{{ balance.unlimited ? '超管测试额度 · 不限额' : `¥${money(balance.availableAmount)}` }}</strong><p class="soft-note">{{ balance.unlimited ? '每笔订单按实际金额记录消费流水，真实账户余额保持不变。' : '支付后从账户余额扣减。本版本未开放外部充值。' }}</p><p v-if="insufficient && !orderNo" class="error-panel">余额不足，无法完成本次支付。</p><button v-if="!orderNo" class="primary-button" :disabled="busy || Boolean(insufficient)" @click="pay">{{ busy ? '正在支付…' : `确认余额支付 ¥${money(quote.orderAmount)}` }}</button><template v-else><h3>{{ fulfillment === 'completed' ? '权益已到账' : '已支付 · 权益处理中' }}</h3><p class="soft-note">订单号：{{ orderNo }}</p><p v-if="fulfillment !== 'completed'">无需重复支付，后台会继续处理。</p><RouterLink v-else class="primary-button" :to="returnAlbum">{{ route.query.albumId ? '返回专辑收听' : '查看会员状态' }}</RouterLink></template>
    </section>
  </div>
</template>

<style scoped>
.checkout-grid{display:grid;grid-template-columns:minmax(0,1.5fr) minmax(300px,1fr);gap:24px;align-items:start}.checkout-card{margin:0;min-width:0}.checkout-card .primary-button{margin-top:20px;width:100%}.checkout-amount{font-size:25px;color:var(--text)}.checkout-card .soft-note{overflow-wrap:anywhere}.checkout-card h3{color:var(--primary)}@media(max-width:850px){.checkout-grid{grid-template-columns:1fr}}
</style>
