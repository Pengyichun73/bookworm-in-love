<script setup lang="ts">
import { ref, watch } from 'vue';
import type { PublicCreator } from '../api/creators';
import AppIcon from './AppIcon.vue';
const props = defineProps<{ creator: PublicCreator }>();
const failed = ref(false);
watch(() => props.creator.avatarUrl, () => { failed.value = false; });
</script>
<template><RouterLink class="creator-card" :to="`/creator/${creator.id}`"><div class="creator-avatar"><img v-if="creator.avatarUrl && !failed" :src="creator.avatarUrl" :alt="creator.nickname" loading="lazy" @error="failed = true" /><AppIcon v-else name="User" :size="42" /></div><strong>{{ creator.nickname || '未命名创作者' }}</strong><span>创作者 · {{ creator.albumCount }} 张公开专辑</span><small>{{ Number(creator.playCount).toLocaleString('zh-CN') }} 次累计播放</small></RouterLink></template>
<style scoped>
.creator-card{display:grid;align-content:start;gap:9px;padding:16px;min-width:0;border-radius:10px;transition:background .18s}.creator-card:hover{background:var(--surface)}.creator-avatar{width:100%;height:auto;aspect-ratio:1;border:0;border-radius:50%;background:var(--raised);display:grid;place-items:center;margin-bottom:10px;color:var(--muted);overflow:hidden}.creator-avatar img{width:100%;height:100%;object-fit:cover}.creator-card strong{overflow-wrap:anywhere;font-size:16px;color:var(--text)}.creator-card span,.creator-card small{color:var(--muted);font-size:11px;line-height:1.6}
</style>
