<script setup lang="ts">
import { onBeforeUnmount, onMounted, onUpdated, ref, useId } from 'vue';
import AppIcon from './AppIcon.vue';

defineProps<{ label: string }>();
const viewport = ref<HTMLElement>();
const viewportId = useId();
const dragging = ref(false);
const previous = ref(false);
const next = ref(false);
let gesture: { id: number; x: number; y: number; scroll: number } | undefined;
let suppressClick = false;
let resetClick: ReturnType<typeof setTimeout> | undefined;
let frame = 0;
let observer: ResizeObserver | undefined;

function update() {
  const element = viewport.value;
  if (!element) return;
  previous.value = element.scrollLeft > 2;
  next.value = element.scrollLeft < element.scrollWidth - element.clientWidth - 2;
}
function scroll() { cancelAnimationFrame(frame); frame = requestAnimationFrame(update); }
function page(direction: number) {
  viewport.value?.scrollBy({ left: direction * Math.max(200, viewport.value.clientWidth * .8), behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
}
function down(event: PointerEvent) {
  if (event.pointerType !== 'mouse' || event.button !== 0 || !viewport.value) return;
  const control = event.target instanceof Element ? event.target.closest('button,input,select,textarea') : null;
  if (control && !control.hasAttribute('data-rail-drag')) return;
  if (viewport.value.scrollWidth <= viewport.value.clientWidth + 2) return;
  clearTimeout(resetClick);
  suppressClick = false;
  gesture = { id: event.pointerId, x: event.clientX, y: event.clientY, scroll: viewport.value.scrollLeft };
}
function move(event: PointerEvent) {
  const element = viewport.value;
  if (!gesture || gesture.id !== event.pointerId || !element) return;
  const delta = event.clientX - gesture.x;
  if (!dragging.value && Math.abs(event.clientY - gesture.y) > Math.abs(delta) + 8) { gesture = undefined; return; }
  if (!dragging.value && Math.abs(delta) < 7) return;
  if (!dragging.value) {
    dragging.value = true;
    suppressClick = true;
    element.setPointerCapture(event.pointerId);
  }
  event.preventDefault();
  element.scrollLeft = gesture.scroll - delta;
}
function end(event?: PointerEvent) {
  if (event && gesture && event.pointerId !== gesture.id) return;
  const id = gesture?.id;
  gesture = undefined;
  dragging.value = false;
  if (id !== undefined && viewport.value?.hasPointerCapture(id)) viewport.value.releasePointerCapture(id);
  clearTimeout(resetClick);
  resetClick = setTimeout(() => { suppressClick = false; }, 0);
  update();
}
function click(event: MouseEvent) {
  if (!suppressClick) return;
  event.preventDefault();
  event.stopImmediatePropagation();
}
function key(event: KeyboardEvent) {
  if (event.target !== viewport.value || !['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;
  event.preventDefault();
  if (event.key.startsWith('Arrow')) page(event.key === 'ArrowLeft' ? -1 : 1);
  else viewport.value?.scrollTo({ left: event.key === 'Home' ? 0 : viewport.value.scrollWidth, behavior: 'auto' });
}
onMounted(() => {
  update();
  if (typeof ResizeObserver !== 'undefined' && viewport.value) { observer = new ResizeObserver(update); observer.observe(viewport.value); }
  window.addEventListener('pointerup', end);
  window.addEventListener('pointercancel', end);
  window.addEventListener('blur', blur);
});
function blur() { end(); }
onUpdated(update);
onBeforeUnmount(() => {
  end();
  clearTimeout(resetClick);
  cancelAnimationFrame(frame);
  observer?.disconnect();
  window.removeEventListener('pointerup', end);
  window.removeEventListener('pointercancel', end);
  window.removeEventListener('blur', blur);
});
</script>

<template>
  <div class="drag-rail" :class="{ 'is-dragging': dragging, 'has-previous': previous, 'has-next': next }">
    <div class="drag-rail-tools"><span>拖动浏览 · 也可使用方向键</span><div><button type="button" :disabled="!previous" :aria-controls="viewportId" :aria-label="`${label}：向前浏览`" @click="page(-1)"><AppIcon name="ChevronLeft" :size="18" /></button><button type="button" :disabled="!next" :aria-controls="viewportId" :aria-label="`${label}：向后浏览`" @click="page(1)"><AppIcon name="ChevronRight" :size="18" /></button></div></div>
    <div :id="viewportId" ref="viewport" class="drag-rail-viewport" role="region" :aria-label="label" tabindex="0" @pointerdown="down" @pointermove="move" @lostpointercapture="end" @click.capture="click" @dragstart.prevent @scroll.passive="scroll" @keydown="key"><slot /></div>
  </div>
</template>

<style scoped>
.drag-rail{position:relative;min-width:0}.drag-rail-tools{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-bottom:12px}.drag-rail-tools>span{color:var(--muted);font-size:11px}.drag-rail-tools>div{display:flex;gap:6px}.drag-rail-tools button{display:grid;place-items:center;width:34px;height:34px;border:1px solid var(--line);border-radius:50%;background:var(--surface-elevated);color:var(--text)}.drag-rail-tools button:hover:not(:disabled){background:var(--surface-hover)}.drag-rail-tools button:disabled{opacity:.3;cursor:default}
.drag-rail-viewport{display:flex;gap:16px;overflow-x:auto;overscroll-behavior-x:contain;scroll-snap-type:x proximity;scroll-padding-inline:4px;scrollbar-width:thin;scrollbar-color:var(--border-strong) transparent;padding:4px 4px 16px;cursor:grab;-webkit-overflow-scrolling:touch;outline-offset:3px}
.drag-rail-viewport :deep(> *){flex-shrink:0;scroll-snap-align:start}.is-dragging .drag-rail-viewport{scroll-snap-type:none;cursor:grabbing;user-select:none}.is-dragging :deep(a),.is-dragging :deep(img){cursor:grabbing}.drag-rail :is(button,[tabindex]):focus-visible{outline:2px solid var(--focus-ring);outline-offset:3px}
@media(pointer:coarse){.drag-rail-viewport{cursor:auto}.drag-rail-tools>span{font-size:0}.drag-rail-tools>span:after{content:'左右滑动浏览';font-size:11px}}
</style>
