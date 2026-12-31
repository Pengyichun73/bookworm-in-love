import { computed, onBeforeUnmount, ref, watch, type Ref } from 'vue';

export interface SwipeDismissOptions {
  enabled: () => boolean;
  onDismiss: () => void;
  scrollEl?: () => HTMLElement | null | undefined;
  handleSelector?: string;
  thresholdPx?: number;
  velocityThreshold?: number;
  mobileMaxWidth?: number;
}

export function useSwipeDismiss(options: SwipeDismissOptions) {
  const offsetY = ref(0);
  const dragging = ref(false);

  const threshold = options.thresholdPx ?? 80;
  const velocityThreshold = options.velocityThreshold ?? 0.55;
  const mobileMaxWidth = options.mobileMaxWidth ?? 720;

  let pointerId: number | null = null;
  let startX = 0;
  let startY = 0;
  let startTime = 0;
  let startedOnHandle = false;
  let lockedVertical = false;
  let rejected = false;

  function isMobileViewport() {
    return typeof window !== 'undefined' && window.innerWidth <= mobileMaxWidth;
  }

  function canStartFromTarget(target: EventTarget | null) {
    if (!(target instanceof Element)) return false;
    if (target.closest('button, a, input, textarea, select, label, summary, [role="button"], [role="slider"], [contenteditable="true"], .player-slider')) return false;
    if (window.getSelection()?.isCollapsed === false) return false;
    if (options.handleSelector && target.closest(options.handleSelector)) {
      startedOnHandle = true;
      return true;
    }
    startedOnHandle = false;
    const scroller = options.scrollEl?.();
    if (scroller && scroller.scrollTop > 1) return false;
    return true;
  }

  function reset() {
    pointerId = null;
    dragging.value = false;
    offsetY.value = 0;
    lockedVertical = false;
    rejected = false;
    startedOnHandle = false;
  }

  function onPointerDown(event: PointerEvent) {
    if (!event.isPrimary || pointerId !== null || !options.enabled() || !isMobileViewport()) return;
    if (event.pointerType === 'mouse' && event.button !== 0) return;
    if (!canStartFromTarget(event.target)) return;
    if (startedOnHandle && event.pointerType === 'mouse' && event.cancelable) event.preventDefault();
    pointerId = event.pointerId;
    startX = event.clientX;
    startY = event.clientY;
    startTime = performance.now();
    lockedVertical = false;
    rejected = false;
  }

  function onPointerMove(event: PointerEvent) {
    if (pointerId === null || event.pointerId !== pointerId || rejected) return;
    if (!options.enabled() || !isMobileViewport() || window.getSelection()?.isCollapsed === false) { reset(); return; }
    const dx = event.clientX - startX;
    const dy = event.clientY - startY;

    if (!lockedVertical) {
      if (Math.abs(dx) < 6 && Math.abs(dy) < 6) return;
      if (dy <= 0 || Math.abs(dy) <= Math.abs(dx) * 1.5) {
        rejected = true;
        offsetY.value = 0;
        dragging.value = false;
        return;
      }
      if (!startedOnHandle) {
        const scroller = options.scrollEl?.();
        if (scroller && scroller.scrollTop > 1) {
          rejected = true;
          return;
        }
      }
      if (event.currentTarget instanceof Element && event.currentTarget.hasPointerCapture(event.pointerId) === false) {
        try { event.currentTarget.setPointerCapture(event.pointerId); } catch { reset(); return; }
      }
      lockedVertical = true;
      dragging.value = true;
    }

    const clamped = Math.max(0, dy);
    offsetY.value = clamped > 160 ? 160 + (clamped - 160) * 0.35 : clamped;
  }

  function onPointerEnd(event: PointerEvent) {
    if (pointerId === null || event.pointerId !== pointerId) return;
    const dy = Math.max(0, event.clientY - startY);
    const elapsed = Math.max(1, performance.now() - startTime);
    const velocity = dy / elapsed;
    const shouldDismiss = lockedVertical && !rejected && options.enabled() && isMobileViewport()
      && window.getSelection()?.isCollapsed !== false && dy > Math.abs(event.clientX - startX) * 1.5
      && (dy >= threshold || (dy >= 40 && velocity >= velocityThreshold));
    reset();
    if (shouldDismiss) options.onDismiss();
  }

  function onPointerCancel(event: PointerEvent) {
    // 触摸指针从子元素转交给面板时，子元素也会冒泡一次捕获丢失事件。
    if (event.type === 'lostpointercapture' && event.currentTarget instanceof Element
      && event.currentTarget.hasPointerCapture(event.pointerId)) return;
    if (pointerId !== null && event.pointerId === pointerId) reset();
  }

  watch(options.enabled, enabled => { if (!enabled) reset(); }, { flush: 'sync' });
  window.addEventListener('blur', reset);
  onBeforeUnmount(() => { reset(); window.removeEventListener('blur', reset); });

  const dragStyle = computed(() => {
    if (!dragging.value && offsetY.value === 0) return undefined;
    return {
      transform: `translate3d(0, ${Math.round(offsetY.value)}px, 0)`,
      transition: dragging.value ? 'none' : undefined,
    };
  });

  return {
    offsetY: offsetY as Ref<number>,
    dragging: dragging as Ref<boolean>,
    dragStyle,
    handlers: {
      pointerdown: onPointerDown,
      pointermove: onPointerMove,
      pointerup: onPointerEnd,
      pointercancel: onPointerCancel,
      lostpointercapture: onPointerCancel,
    },
  };
}
