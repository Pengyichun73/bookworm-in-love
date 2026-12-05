export function installMotionVisibility() {
  const root = document.documentElement;
  function syncVisibility() { root.toggleAttribute('data-motion-paused', document.hidden); }
  syncVisibility();
  document.addEventListener('visibilitychange', syncVisibility);
  return () => {
    document.removeEventListener('visibilitychange', syncVisibility);
    root.removeAttribute('data-motion-paused');
  };
}
