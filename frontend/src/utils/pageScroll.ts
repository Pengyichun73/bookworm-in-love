export interface PageScrollPosition { top: number; left: number }

export function pageScrollRoot(): HTMLElement | null {
  const element = document.getElementById('main-content');
  return element && (element.closest('.app-shell') && matchMedia('(min-width:721px)').matches || /(auto|scroll)/.test(getComputedStyle(element).overflowY)) ? element : null;
}

export function readPageScroll(): PageScrollPosition {
  const root = pageScrollRoot();
  return root ? { top: root.scrollTop, left: root.scrollLeft } : { top: window.scrollY, left: window.scrollX };
}

export function scrollPageTo(position: PageScrollPosition) {
  const root = pageScrollRoot();
  if (root) root.scrollTo({ ...position, behavior: 'auto' });
  else window.scrollTo({ ...position, behavior: 'auto' });
}

export function restorePageScroll(position: PageScrollPosition): () => void {
  const root = pageScrollRoot();
  if (!root) { scrollPageTo(position); return () => {}; }
  let observer: ResizeObserver | undefined;
  let timeout: ReturnType<typeof setTimeout> | undefined;
  let stopped = false;
  function stop() {
    stopped = true;
    observer?.disconnect();
    clearTimeout(timeout);
    window.removeEventListener('wheel', stop);
    window.removeEventListener('touchmove', stop);
    window.removeEventListener('pointerdown', stop);
    window.removeEventListener('keydown', key);
  }
  function key(event: KeyboardEvent) { if (['ArrowUp', 'ArrowDown', 'PageUp', 'PageDown', 'Home', 'End', ' '].includes(event.key)) stop(); }
  function apply() {
    if (stopped || !root?.isConnected) { stop(); return; }
    root.scrollTo({ ...position, behavior: 'auto' });
    if (root.scrollHeight - root.clientHeight >= position.top - 1) stop();
  }
  window.addEventListener('wheel', stop, { passive: true });
  window.addEventListener('touchmove', stop, { passive: true });
  window.addEventListener('pointerdown', stop, { passive: true });
  window.addEventListener('keydown', key);
  const content = root.querySelector<HTMLElement>(':scope > .route-surface:last-child');
  if (content && typeof ResizeObserver !== 'undefined') { observer = new ResizeObserver(apply); observer.observe(content); }
  timeout = setTimeout(stop, 5000);
  apply();
  return stop;
}
