<script setup lang="ts">
import AiPageHelpButton from '../components/ai/AiPageHelpButton.vue';
import { ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { order } from '../api';
import { useAuthStore } from '../stores/auth';

const auth = useAuthStore();
const route = useRoute();
const receipt = ref<Awaited<ReturnType<typeof order.queryOrderInfo>>['data']>();
const fulfillment = ref('');
const error = ref('');
const refresh = ref(0);

watch([() => route.params.orderNo, () => auth.profile?.id, () => auth.token, refresh], async ([number, owner, token], _, onCleanup) => {
  let active = true;
  let timer: ReturnType<typeof setTimeout>;
  onCleanup(() => { active = false; clearTimeout(timer); });
  receipt.value = undefined;
  fulfillment.value = error.value = '';
  if (!owner || !token) return;
  const orderNo = String(number);
  async function readStatus() {
    try {
      const result = await order.getBalanceStatus(orderNo);
      if (!active) return;
      fulfillment.value = result.data.fulfillmentStatus || '';
      if (fulfillment.value === 'pending') timer = setTimeout(readStatus, 4000);
      else if (fulfillment.value !== 'completed') error.value = '权益状态暂时无法核对，可稍后刷新订单。';
      if (fulfillment.value === 'completed' && receipt.value?.itemType === '1003') void auth.initialize();
    } catch { if (active) { fulfillment.value = ''; error.value = '权益状态暂时无法核对，可稍后刷新订单。'; } }
  }
  try {
    const result = await order.queryOrderInfo(orderNo);
    if (!active) return;
    receipt.value = result.data;
    if (result.data.payWay === '1103' && result.data.orderStatus === '0902') await readStatus();
  } catch (failure) { if (active) error.value = failure instanceof Error ? failure.message : '订单读取失败'; }
}, { immediate: true, flush: 'sync' });
</script>

<template>
  <section class="checkout-page">
    <header class="page-heading"><h1>订单详情</h1><RouterLink to="/orders" class="text-link">我的订单</RouterLink></header>
    <RouterLink v-if="!auth.isAuthenticated" :to="{path:'/login', query:{redirect:route.fullPath}}" class="primary-button">登录查看本人订单</RouterLink>
    <article v-else-if="receipt" class="settings-panel">
      <h2>{{ receipt.orderTitle }}</h2><p>订单号：{{ receipt.orderNo }}</p>
      <AiPageHelpButton label="解释订单与权益状态" :topic="{ kind: 'order', title: receipt.orderTitle, status: receipt.orderStatus, balance: receipt.payWay === '1103', fulfillment, unavailable: !!error, itemType: receipt.itemType, itemId: receipt.orderDetailList?.length === 1 ? receipt.orderDetailList[0]?.itemId : undefined }" />
      <p>{{ receipt.orderStatusName || ({'0901':'未支付','0902':'已支付','0903':'已取消'}[receipt.orderStatus]) }} · ¥{{ Number(receipt.orderAmount).toFixed(2) }}</p>
      <p v-if="fulfillment === 'completed' || fulfillment === 'pending'" role="status">{{ fulfillment === 'completed' ? '权益已到账' : '权益处理中，可稍后从我的订单回来查看。' }}</p>
      <div v-for="item in receipt.orderDetailList" :key="item.itemId" class="setting-row"><strong>{{ item.itemName }}</strong>
        <RouterLink v-if="fulfillment === 'completed' && ['1001','1002','1003'].includes(receipt.itemType)" class="text-link" :to="receipt.itemType === '1002' ? `/track/${item.itemId}` : receipt.itemType === '1001' ? `/album/${item.itemId}` : '/membership'">{{ receipt.itemType === '1003' ? '查看会员' : '前往收听' }}</RouterLink>
      </div>
    </article>
    <p v-else-if="!error" role="status">正在读取订单…</p>
    <p v-if="error" role="alert">{{ error }} <button class="text-link" @click="refresh++">重新查询</button></p>
  </section>
</template>
