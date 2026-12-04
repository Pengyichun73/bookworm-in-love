<script setup lang="ts">
import { computed } from 'vue';
import { CheckCircle2, Crown, Eye, Headphones, Lock, PlayCircle } from 'lucide-vue-next';
const props = defineProps<{ state?: string; label?: string; payType?: string; priceType?: string }>();
const badge = computed(() => {
  const states = {
    FREE: { icon: Headphones, text: '免费', tone: 'free' },
    PREVIEW: { icon: PlayCircle, text: '免费试听', tone: 'preview' },
    VIP_FREE: { icon: Crown, text: 'VIP 免费', tone: 'vip' },
    VIP_REQUIRED: { icon: Crown, text: 'VIP 免费 · 可购买', tone: 'vip' },
    PURCHASE_REQUIRED: { icon: Lock, text: '需购买', tone: 'locked' },
    PURCHASED: { icon: CheckCircle2, text: '已购买', tone: 'purchased' },
    OWNER_PREVIEW: { icon: Eye, text: '管理预览', tone: 'preview' },
    UNAVAILABLE: { icon: Lock, text: '暂不可用', tone: 'locked' },
  };
  const fallback = props.payType === '0101' ? states.FREE : props.payType === '0102' ? states.VIP_FREE
    : { icon: Lock, text: props.priceType === '0201' ? '单曲付费' : '付费', tone: 'locked' };
  return states[props.state as keyof typeof states] || fallback;
});
</script>
<template><span class="access-badge" :class="`access-${badge.tone}`" :title="label || badge.text" :aria-label="label || badge.text"><component :is="badge.icon" :size="13" :stroke-width="1.8" aria-hidden="true" /><span>{{ badge.text }}</span></span></template>
<style scoped>
.access-badge{display:inline-flex;align-items:center;gap:5px;width:max-content;max-width:100%;padding:4px 7px;border:1px solid currentColor;border-radius:5px;font-size:10px;font-weight:600;line-height:1.2;vertical-align:middle;white-space:normal}.access-free{color:var(--muted)}.access-preview{color:#8edbd2;background:#8edbd20c}.access-vip{color:#e5c586;background:#e5c5860d}.access-locked{color:#c8c8c8;background:#ffffff06}.access-purchased{color:var(--primary);background:var(--accent-soft)}
</style>
