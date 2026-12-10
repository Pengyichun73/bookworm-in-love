<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import AppIcon from './AppIcon.vue';
import { pageScrollRoot } from '../utils/pageScroll';
import { isThemeColor } from '../utils/coverTheme';
const props = defineProps<{ title: string; playing: boolean; disabled?: boolean; target?: HTMLElement | null; to?: string; actionLabel?: string; icon?: string; accentColor?: string; stickyColor?: string }>();
const stickyStyle = computed(() => ({
  '--sticky-accent': isThemeColor(props.accentColor) ? props.accentColor : undefined,
  '--sticky-background': isThemeColor(props.stickyColor) ? props.stickyColor : undefined,
}));
defineEmits<{ play: [] }>();
const sentinel = ref<HTMLElement>();
const visible = ref(false);
let observer: IntersectionObserver | undefined;
const desktop = matchMedia('(min-width:721px)');
function observe() {
  observer?.disconnect();
  visible.value = false;
  const target = props.target || sentinel.value;
  if (!target || typeof IntersectionObserver === 'undefined') return;
  let root = pageScrollRoot();
  if (!root?.contains(target)) {
    root = target.parentElement;
    while (root && !/(auto|scroll)/.test(getComputedStyle(root).overflowY)) root = root.parentElement;
  }
  observer = new IntersectionObserver(([entry]) => { visible.value = !!entry && !entry.isIntersecting && entry.boundingClientRect.bottom <= (entry.rootBounds?.top ?? 64); }, { root, rootMargin: root ? '0px' : '-64px 0px 0px 0px' });
  observer.observe(target);
}
watch(() => props.target, observe, { flush: 'post' });
onMounted(() => { observe(); desktop.addEventListener('change', observe); });
onBeforeUnmount(() => { observer?.disconnect(); desktop.removeEventListener('change', observe); });
</script>

<template><div ref="sentinel" class="detail-sentinel" aria-hidden="true"></div><div class="detail-sticky" :class="{ visible, 'is-locked': icon === 'Lock' && !playing }" :style="stickyStyle" :aria-hidden="!visible" :inert="!visible"><RouterLink v-if="to && !disabled" :to="to" :aria-label="actionLabel || '查看声音'" class="sticky-action"><AppIcon name="Play" :size="18" /></RouterLink><button v-else class="sticky-action" :disabled="disabled" :aria-label="actionLabel || (playing ? '暂停收听' : '开始收听')" @click="$emit('play')"><AppIcon :name="playing ? 'Pause' : icon || 'Play'" :size="18" /></button><strong>{{ title }}</strong></div></template>

<style scoped>
.detail-sentinel{height:1px;pointer-events:none}.detail-sticky{position:sticky;top:0;z-index:20;display:flex;align-items:center;gap:16px;height:56px;margin-bottom:-56px;padding:10px 16px;background:var(--surface-base);border-bottom:1px solid var(--line);opacity:0;visibility:hidden;pointer-events:none;transform:translateY(4px);transition:opacity 240ms var(--ease-spotify),transform 240ms var(--ease-spotify),visibility 240ms}.detail-sticky.visible{opacity:1;visibility:visible;pointer-events:auto;transform:none}.detail-sticky strong{flex:1;min-width:0;font-size:16px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.sticky-action{display:grid;place-items:center;width:36px;height:36px;flex-shrink:0;border-radius:50%;background:var(--primary);color:var(--on-primary)}.sticky-action:hover:not(:disabled){transform:scale(1.04)}.sticky-action:disabled{opacity:.4}.sticky-action:focus-visible{outline:2px solid #fff;outline-offset:2px}@media(max-width:720px){.detail-sticky{top:64px}}@media(prefers-reduced-motion:reduce){.detail-sticky{transition:none;transform:none}}
.is-locked .sticky-action{background:var(--surface-elevated);color:var(--text)}
.detail-sticky{background-color:var(--sticky-background,var(--surface-base));transition:opacity 240ms var(--ease-spotify),transform 240ms var(--ease-spotify),visibility 240ms,background-color 750ms cubic-bezier(.3,0,.2,1)}
@media(min-width:721px){.detail-sticky{z-index:40;margin-inline:calc(-1 * var(--main-padding));padding-inline:var(--main-padding);background-color:var(--sticky-background,color-mix(in srgb,var(--sticky-accent,var(--surface-base)) 28%,var(--surface-base)))}}
@media(prefers-reduced-motion:reduce){.detail-sticky{transition:none}}
</style>
