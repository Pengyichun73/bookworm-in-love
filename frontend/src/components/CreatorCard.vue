<script setup lang="ts">
import type { PublicCreator } from '../api/creators';
import AppIcon from './AppIcon.vue';
import { useImageReveal } from '../composables/useImageReveal';
const props = defineProps<{ creator: PublicCreator }>();
const { image, ready, failed, reveal, fail } = useImageReveal(() => props.creator.avatarUrl);
</script>
<template><RouterLink class="creator-card" :to="`/creator/${creator.id}`"><div class="creator-avatar" :aria-busy="Boolean(creator.avatarUrl && !ready && !failed)"><img v-if="creator.avatarUrl && !failed" :key="creator.avatarUrl" ref="image" :src="creator.avatarUrl" :alt="creator.nickname" :class="{ 'is-ready': ready }" loading="lazy" decoding="async" width="320" height="320" @load="reveal" @error="fail" /><AppIcon v-else name="User" :size="42" /></div><strong>{{ creator.nickname || '未命名创作者' }}</strong><span>创作者 · {{ creator.albumCount }} 张公开专辑</span><small>{{ Number(creator.playCount).toLocaleString('zh-CN') }} 次累计播放</small></RouterLink></template>
<style scoped>
.creator-card{display:grid;align-content:start;gap:9px;padding:16px;min-width:0;border-radius:var(--radius-card);background:var(--surface-elevated);transition:background-color var(--motion-hover) var(--ease-standard)}.creator-card:hover,.creator-card:focus-visible{background:var(--surface-hover)}.creator-avatar{width:100%;height:auto;aspect-ratio:1;border:0;border-radius:var(--radius-round);background:var(--surface-base);display:grid;place-items:center;margin-bottom:10px;color:var(--muted);overflow:hidden}.creator-avatar img{width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity var(--motion-panel) var(--ease-standard),transform var(--motion-panel) var(--ease-out-expo)}.creator-avatar img.is-ready{opacity:1}.creator-card:hover .creator-avatar img,.creator-card:focus-visible .creator-avatar img{transform:scale(1.03)}.creator-card strong{overflow-wrap:anywhere;font-size:16px;color:var(--text)}.creator-card span,.creator-card small{color:var(--muted);font-size:11px;line-height:1.6}
</style>
