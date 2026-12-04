<script setup lang="ts">
import { useRoute } from 'vue-router';
import CreatorSearchSection from '../components/CreatorSearchSection.vue';
const route = useRoute();
</script>
<template><header class="page-heading"><div><span class="eyebrow">THE PEOPLE BEHIND THE SOUND</span><h1>发现创作者</h1><p>从声音出发，认识作品背后的人。</p></div></header><CreatorSearchSection :keyword="String(route.query.q || '')" full /></template>
