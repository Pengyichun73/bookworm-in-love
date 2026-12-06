<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import AppIcon from './AppIcon.vue';
defineProps<{ title: string; playing: boolean; disabled?: boolean }>();
defineEmits<{ play: [] }>();
const sentinel = ref<HTMLElement>();
const visible = ref(false);
let observer: IntersectionObserver | undefined;
onMounted(() => {
  if (!sentinel.value || typeof IntersectionObserver === 'undefined') return;
  let root = sentinel.value.parentElement;
  while (root && !/(auto|scroll)/.test(getComputedStyle(root).overflowY)) root = root.parentElement;
  observer = new IntersectionObserver(([entry]) => { visible.value = !!entry && !entry.isIntersecting && entry.boundingClientRect.top < (entry.rootBounds?.top ?? 72); }, { root, rootMargin: '-72px 0px 0px 0px' });
  observer.observe(sentinel.value);
});
onBeforeUnmount(() => observer?.disconnect());
</script>

<template><div ref="sentinel" class="detail-sentinel" aria-hidden="true"></div><div v-if="visible" class="detail-sticky"><strong>{{ title }}</strong><button :disabled="disabled" :aria-label="playing ? '暂停收听' : '开始收听'" @click="$emit('play')"><AppIcon :name="playing ? 'Pause' : 'Play'" :size="18" /></button></div></template>

<style scoped>
.detail-sentinel{height:1px;pointer-events:none}.detail-sticky{position:fixed;top:64px;left:var(--sidebar);right:8px;z-index:65;display:flex;align-items:center;gap:16px;padding:10px 28px;background:var(--surface-overlay);border-bottom:1px solid var(--line);animation:sticky-reveal .15s ease-out}.detail-sticky strong{flex:1;min-width:0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.detail-sticky button{display:grid;place-items:center;width:36px;height:36px;border-radius:50%;background:var(--primary);color:var(--on-primary)}.detail-sticky button:disabled{opacity:.4}.detail-sticky button:focus-visible{outline:2px solid #fff;outline-offset:3px}@keyframes sticky-reveal{from{opacity:0;transform:translateY(-4px)}to{opacity:1;transform:translateY(0)}}@media(max-width:720px){.detail-sticky{left:8px;padding-inline:16px}}@media(prefers-reduced-motion:reduce){.detail-sticky{animation:none}}
</style>
