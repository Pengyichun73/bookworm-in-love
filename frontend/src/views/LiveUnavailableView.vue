<script setup lang="ts">
import AppIcon from '../components/AppIcon.vue';
</script>
<template>
  <section class="live-unavailable" aria-labelledby="live-unavailable-title"><span class="live-unavailable-icon"><AppIcon name="Radio" :size="36" /></span><span class="eyebrow">LISTENING CONTINUES</span><h1 id="live-unavailable-title">直播功能已停用</h1><p>本项目不再继续实现直播，欢迎收听已发布的音频内容。</p><RouterLink class="primary-button" to="/">返回发现<AppIcon name="ArrowRight" :size="16" /></RouterLink></section>
</template>
<style scoped>
.live-unavailable{display:flex;flex-direction:column;align-items:center;justify-content:center;gap:22px;min-height:400px;max-width:760px;margin:40px auto;padding:48px 32px;border:1px solid var(--border-subtle);border-radius:var(--radius-panel);background:radial-gradient(ellipse at top,var(--surface-hover),transparent 65%),var(--surface-elevated);text-align:center}.live-unavailable-icon{display:grid;place-items:center;width:80px;aspect-ratio:1;border-radius:50%;background:var(--input-bg);color:var(--muted)}.live-unavailable h1{font-size:clamp(28px,3.4vw,40px);letter-spacing:-.04em}.live-unavailable p{font-size:13px;line-height:1.9;color:var(--muted);max-width:480px}.live-unavailable a:focus-visible{outline:2px solid var(--focus-ring);outline-offset:4px}@media(max-width:720px){.live-unavailable{margin:16px 0;padding:36px 20px;min-height:360px}}
</style>
