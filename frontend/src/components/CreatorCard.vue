<script setup lang="ts">
import type { PublicCreator } from '../api/creators';
import AppIcon from './AppIcon.vue';
import { useImageReveal } from '../composables/useImageReveal';
const props = defineProps<{ creator: PublicCreator }>();
const { image, ready, failed, reveal, fail } = useImageReveal(() => props.creator.avatarUrl);
</script>
<template><RouterLink class="creator-card" :to="`/creator/${creator.id}`"><div class="creator-avatar" :aria-busy="Boolean(creator.avatarUrl && !ready && !failed)"><AppIcon v-if="!creator.avatarUrl || !ready || failed" name="User" :size="42" /><img v-if="creator.avatarUrl && !failed" :key="creator.avatarUrl" ref="image" :src="creator.avatarUrl" :alt="creator.nickname" :class="{ 'is-ready': ready }" loading="lazy" decoding="async" width="320" height="320" @load="reveal" @error="fail" /></div><strong>{{ creator.nickname || '未命名创作者' }}</strong><span>创作者 · {{ creator.albumCount }} 张公开专辑</span><small>{{ Number(creator.playCount).toLocaleString('zh-CN') }} 次累计播放</small></RouterLink></template>
<style scoped>
.creator-avatar>:deep(svg),.creator-avatar>img{grid-area:1/1}
.creator-card{display:grid;align-content:start;gap:8px;padding:12px;min-width:0;border-radius:var(--radius-card);background:transparent;transition:background-color var(--dur-fast) var(--ease-spotify)}.creator-card:hover,.creator-card:focus-visible{background:var(--surface-elevated)}.creator-avatar{width:100%;height:auto;aspect-ratio:1;border:0;border-radius:var(--radius-round);background:var(--surface-elevated);display:grid;place-items:center;margin-bottom:8px;color:var(--muted);overflow:hidden}.creator-avatar img{width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity var(--dur-base) var(--ease-standard)}.creator-avatar img.is-ready{opacity:1}.creator-card strong{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:16px;font-weight:600;line-height:1.5;color:var(--text)}.creator-card span{color:var(--muted);font-size:14px;line-height:1.45}.creator-card small{color:var(--muted);font-size:12px;line-height:1.4;font-variant-numeric:tabular-nums}
@media(min-width:721px){.creator-card strong{font-weight:700;line-height:1.45}.creator-card span{font-size:13px}}
</style>
