<script setup lang="ts">
import { useRoute } from 'vue-router';
import CreatorSearchSection from '../components/CreatorSearchSection.vue';
const route = useRoute();
</script>
<template><div class="creators-page"><header class="creators-heading"><span class="eyebrow">THE PEOPLE BEHIND THE SOUND</span><h1>发现创作者</h1><p>从声音出发，认识作品背后的人。</p></header><CreatorSearchSection :keyword="String(route.query.q || '')" full /></div></template>
<style scoped>
.creators-page{display:grid;gap:28px;min-width:0}.creators-heading{padding:30px;border-radius:var(--radius-panel);background:radial-gradient(ellipse at top right,var(--surface-hover),transparent 70%),var(--input-bg)}.creators-heading h1{margin:14px 0;font-size:clamp(28px,3.8vw,44px);letter-spacing:-.04em}.creators-heading p{color:var(--muted);font-size:13px;line-height:1.8}@media(max-width:720px){.creators-heading{padding:24px 18px}}
</style>
