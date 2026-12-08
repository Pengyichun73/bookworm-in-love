import { computed, onMounted, onScopeDispose, ref, type Ref } from 'vue';
import { readLocal, saveLocal } from '../utils/storage';

export function useAiPanelResize(panel: Ref<HTMLElement | undefined>) {
  const raw = readLocal<unknown>('bookworm.ai-panel-size.v1', {});
  const saved = raw && typeof raw === 'object' ? raw as { width?: number; height?: number } : {};
  const width = ref(Number.isFinite(saved.width) ? saved.width! : 560);
  const height = ref(Number.isFinite(saved.height) ? saved.height! : 620);
  const desktop = ref(matchMedia('(min-width:721px)').matches);
  const dragging = ref(false);
  let stop: (() => void) | undefined;
  let observer: MutationObserver | undefined;
  function bounds() {
    const style = getComputedStyle(document.documentElement);
    const offset = innerWidth >= 1200 && (document.documentElement.classList.contains('transcript-sidebar-open') || document.documentElement.classList.contains('queue-panel-open')) ? (parseFloat(style.getPropertyValue('--now-playing-width')) || 348) + 10 : 0;
    const player = parseFloat(style.getPropertyValue('--player')) || 88;
    return { width: Math.max(240, Math.min(920, innerWidth - 44 - offset)), height: Math.max(240, innerHeight - player - 140) };
  }
  function clamp() {
    desktop.value = matchMedia('(min-width:721px)').matches;
    if (!desktop.value) { stop?.(); return; }
    const max = bounds();
    width.value = Math.max(Math.min(380, max.width), Math.min(max.width, width.value));
    height.value = Math.max(Math.min(380, max.height), Math.min(max.height, height.value));
  }
  function persist() { saveLocal('bookworm.ai-panel-size.v1', { width: width.value, height: height.value }); }
  function preset(value: number) { width.value = value; clamp(); persist(); }
  function resize(event: PointerEvent, direction: 'left' | 'top' | 'corner') {
    if (!desktop.value || event.button !== 0 || !panel.value) return;
    event.preventDefault(); stop?.();
    const handle = event.currentTarget as HTMLElement;
    handle.setPointerCapture(event.pointerId);
    dragging.value = true;
    const initial = { width: width.value, height: height.value, x: event.clientX, y: event.clientY };
    let nextX = event.clientX; let nextY = event.clientY; let frame = 0;
    const paint = () => {
      frame = 0;
      if (direction !== 'top') width.value = initial.width + initial.x - nextX;
      if (direction !== 'left') height.value = initial.height + initial.y - nextY;
      clamp();
    };
    const move = (next: PointerEvent) => { if (next.pointerId !== event.pointerId) return; nextX = next.clientX; nextY = next.clientY; if (!frame) frame = requestAnimationFrame(paint); };
    const finish = (next?: PointerEvent) => {
      if (next && next.pointerId !== event.pointerId) return;
      if (next?.type === 'pointerup') { nextX = next.clientX; nextY = next.clientY; }
      stop = undefined; cancelAnimationFrame(frame); paint(); dragging.value = false;
      handle.removeEventListener('pointermove', move); handle.removeEventListener('pointerup', finish); handle.removeEventListener('pointercancel', finish); handle.removeEventListener('lostpointercapture', finish); window.removeEventListener('blur', blur);
      if (handle.hasPointerCapture(event.pointerId)) handle.releasePointerCapture(event.pointerId);
      persist();
    };
    const blur = () => finish(); stop = blur;
    handle.addEventListener('pointermove', move); handle.addEventListener('pointerup', finish); handle.addEventListener('pointercancel', finish); handle.addEventListener('lostpointercapture', finish); window.addEventListener('blur', blur);
  }
  function keyboard(event: KeyboardEvent, direction: 'left' | 'top' | 'corner') {
    if (!desktop.value || !['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home'].includes(event.key)) return;
    event.preventDefault();
    if (event.key === 'Home') { width.value = 560; height.value = 620; }
    else if (direction !== 'top' && ['ArrowLeft', 'ArrowRight'].includes(event.key)) width.value += event.key === 'ArrowLeft' ? 20 : -20;
    else if (direction !== 'left' && ['ArrowUp', 'ArrowDown'].includes(event.key)) height.value += event.key === 'ArrowUp' ? 20 : -20;
    clamp(); persist();
  }
  onMounted(() => { clamp(); window.addEventListener('resize', clamp); observer = new MutationObserver(clamp); observer.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'style'] }); });
  onScopeDispose(() => { stop?.(); observer?.disconnect(); window.removeEventListener('resize', clamp); });
  return { width, height, dragging, desktop, preset, resize, keyboard, style: computed(() => desktop.value ? { width: `${width.value}px`, height: `${height.value}px` } : {}) };
}
