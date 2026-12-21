import { computed, onMounted, onScopeDispose, ref, watch, type Ref } from 'vue';
import { readLocal, saveLocal } from '../utils/storage';

export function useSidebarResize(collapsed: Ref<boolean>) {
  const legacy = readLocal<unknown>('bookworm.sidebar-width', null);
  const saved = readLocal<unknown>('bookworm.sidebar-width.v2', typeof legacy === 'number' ? legacy - 20 : 224);
  const width = ref(typeof saved === 'number' && Number.isFinite(saved) ? Math.max(196, Math.min(420, saved)) : 224);
  const originalWidth = document.documentElement.style.getPropertyValue('--sidebar');
  const desktop = matchMedia('(min-width:721px)');
  const maxWidth = ref(innerWidth <= 1100 ? 208 : 420);
  const currentWidth = computed(() => collapsed.value ? 88 : Math.min(width.value, maxWidth.value));
  let stop: (() => void) | undefined;
  function apply() {
    if (desktop.matches) document.documentElement.style.setProperty('--sidebar', `${currentWidth.value}px`);
    else document.documentElement.style.removeProperty('--sidebar');
  }
  function reset() { stop?.(); collapsed.value = false; width.value = 224; saveLocal('bookworm.sidebar-width.v2', width.value); apply(); }
  function resize(event: PointerEvent) {
    if (!desktop.matches || event.button !== 0) return;
    event.preventDefault();
    stop?.();
    document.documentElement.classList.add('sidebar-resizing');
    let frame = 0;
    let pendingX: number | undefined;
    const flush = () => {
      frame = 0;
      if (pendingX === undefined || !desktop.matches) return;
      collapsed.value = pendingX < 130;
      if (!collapsed.value) width.value = Math.max(196, Math.min(maxWidth.value, pendingX));
      pendingX = undefined;
      apply();
    };
    const move = (next: PointerEvent) => {
      if (next.pointerId !== event.pointerId || !desktop.matches) return;
      pendingX = next.clientX;
      if (!frame) frame = requestAnimationFrame(flush);
    };
    stop = () => {
      document.documentElement.classList.remove('sidebar-resizing');
      cancelAnimationFrame(frame);
      frame = 0;
      pendingX = undefined;
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', finish);
      window.removeEventListener('pointercancel', finish);
      window.removeEventListener('blur', finish);
    };
    const finish = (next: PointerEvent | Event) => {
      if (next instanceof PointerEvent) {
        if (next.pointerId !== event.pointerId) return;
        if (next.type === 'pointerup') pendingX = next.clientX;
      }
      cancelAnimationFrame(frame);
      flush();
      stop?.();
      saveLocal('bookworm.sidebar-width.v2', width.value);
    };
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', finish);
    window.addEventListener('pointercancel', finish);
    window.addEventListener('blur', finish);
  }
  function keyboard(event: KeyboardEvent) {
    if (!desktop.matches) return;
    if (event.key === 'Home') { event.preventDefault(); reset(); }
    if (!['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
    event.preventDefault();
    event.stopPropagation();
    if (event.key === 'ArrowLeft' && (collapsed.value || currentWidth.value <= 196)) collapsed.value = true;
    else { const base = collapsed.value ? 186 : currentWidth.value; collapsed.value = false; width.value = Math.max(196, Math.min(maxWidth.value, base + (event.key === 'ArrowRight' ? 10 : -10))); }
    saveLocal('bookworm.sidebar-width.v2', width.value);
    apply();
  }
  watch(collapsed, apply);
  function breakpointChanged() { stop?.(); maxWidth.value = innerWidth <= 1100 ? 208 : 420; apply(); }
  onMounted(() => { apply(); saveLocal('bookworm.sidebar-width.v2', width.value); desktop.addEventListener('change', breakpointChanged); window.addEventListener('resize', breakpointChanged); });
  onScopeDispose(() => {
    stop?.(); desktop.removeEventListener('change', breakpointChanged); window.removeEventListener('resize', breakpointChanged);
    if (originalWidth) document.documentElement.style.setProperty('--sidebar', originalWidth);
    else document.documentElement.style.removeProperty('--sidebar');
  });
  return { resize, reset, keyboard, currentWidth, maxWidth };
}
