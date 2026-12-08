import { computed, onMounted, onScopeDispose, ref } from 'vue';
import { readLocal, saveLocal } from '../utils/storage';

const legacy = readLocal<unknown>('bookworm.now-playing-width', null);
const previous = readLocal<unknown>('bookworm.now-playing-width.v2', typeof legacy === 'number' ? legacy + 20 : 348);
const saved = readLocal<unknown>('bookworm.now-playing-width.v3', typeof previous === 'number' ? previous + 20 : 368);
const width = ref(typeof saved === 'number' && Number.isFinite(saved) ? Math.max(290, Math.min(440, saved)) : 368);

export function useNowPlayingResize() {
  const breakpoint = matchMedia('(min-width:721px)');
  const desktop = ref(breakpoint.matches);
  let stop: (() => void) | undefined;
  let frame = 0;
  function apply() { document.documentElement.style.setProperty('--now-playing-width', `${width.value}px`); }
  function persist() { saveLocal('bookworm.now-playing-width.v3', width.value); }
  function resize(event: PointerEvent) {
    if (event.button !== 0 || !matchMedia('(min-width:1200px)').matches) return;
    event.preventDefault();
    stop?.();
    document.documentElement.classList.add('now-playing-resizing');
    let pendingWidth = width.value;
    const move = (next: PointerEvent) => {
      if (next.pointerId !== event.pointerId) return;
      pendingWidth = Math.max(290, Math.min(440, innerWidth - next.clientX - 8));
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(() => { width.value = pendingWidth; apply(); });
    };
    const finish = (next?: PointerEvent) => {
      if (next && next.pointerId !== event.pointerId) return;
      cancelAnimationFrame(frame);
      width.value = pendingWidth;
      apply();
      document.documentElement.classList.remove('now-playing-resizing');
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', finish);
      window.removeEventListener('pointercancel', finish);
      window.removeEventListener('blur', blur);
      persist();
      stop = undefined;
    };
    const blur = () => finish();
    stop = blur;
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', finish);
    window.addEventListener('pointercancel', finish);
    window.addEventListener('blur', blur);
  }
  function keyboard(event: KeyboardEvent) {
    if (!['ArrowLeft', 'ArrowRight', 'Home'].includes(event.key)) return;
    event.preventDefault();
    event.stopPropagation();
    width.value = event.key === 'Home' ? 368 : Math.max(290, Math.min(440, width.value + (event.key === 'ArrowLeft' ? 10 : -10)));
    apply(); persist();
  }
  function reset() { stop?.(); width.value = 368; apply(); persist(); }
  function cancel() { stop?.(); }
  function changed() { stop?.(); desktop.value = breakpoint.matches; }
  onMounted(() => { apply(); persist(); breakpoint.addEventListener('change', changed); window.addEventListener('resize', cancel); });
  onScopeDispose(() => { stop?.(); cancelAnimationFrame(frame); breakpoint.removeEventListener('change', changed); window.removeEventListener('resize', cancel); });
  return { width: computed(() => width.value), style: computed(() => desktop.value ? { width: `${width.value}px` } : {}), resize, keyboard, reset, cancel };
}
