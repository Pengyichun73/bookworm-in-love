<script setup lang="ts">
import { computed } from 'vue';
import AppIcon from './AppIcon.vue';
import { resolveMediaUrl } from '../utils/media';
import { useImageReveal } from '../composables/useImageReveal';

const props = defineProps<{ cover?: string | null; creator?: boolean; kind?: 'album' | 'track' | 'creator'; priority?: 'high' | 'low' }>();
const source = computed(() => props.cover ? resolveMediaUrl(props.cover) : '');
const { image, ready, failed, reveal, fail } = useImageReveal(() => source.value);
</script>

<template>
  <span class="suggestion-artwork" :class="{ 'is-creator': creator }" aria-hidden="true">
    <AppIcon :name="kind === 'creator' ? 'User' : kind === 'track' ? 'AudioLines' : 'BookOpen'" :size="17" />
    <img v-if="source && !failed" :key="source" ref="image" :src="source" alt="" width="38" height="38"
      :loading="priority === 'low' ? 'lazy' : 'eager'" :fetchpriority="priority" decoding="async" :class="{ ready }" @load="reveal" @error="fail" />
  </span>
</template>

<style scoped>
.suggestion-artwork{position:relative;display:inline-grid;place-items:center;flex:0 0 38px;width:38px;height:38px;overflow:hidden;border-radius:5px;background:var(--surface-hover);color:var(--muted)}.suggestion-artwork.is-creator{border-radius:50%}.suggestion-artwork img{position:absolute;inset:0;display:block;width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity 150ms ease}.suggestion-artwork img.ready{opacity:1}@media(prefers-reduced-motion:reduce){.suggestion-artwork img{transition:none}}
</style>
