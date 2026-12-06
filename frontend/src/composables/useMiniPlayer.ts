import { onScopeDispose, ref, shallowRef } from 'vue';

interface PipApi { requestWindow(options: { width: number; height: number }): Promise<Window> }

export function useMiniPlayer() {
  const open = ref(false);
  const target = shallowRef<HTMLElement>();
  let pip: Window | undefined;
  let opening = false;
  let disposed = false;
  let generation = 0;
  let detach: (() => void) | undefined;
  function close() {
    generation++;
    detach?.(); detach = undefined;
    const child = pip;
    pip = undefined; target.value = undefined; open.value = false;
    child?.close();
  }
  async function show() {
    if (opening) return;
    if (open.value) { close(); return; }
    opening = true;
    const request = ++generation;
    try {
      const api = (window as Window & { documentPictureInPicture?: PipApi }).documentPictureInPicture;
      if (api && matchMedia('(min-width: 721px)').matches) {
        const child = await api.requestWindow({ width: 340, height: 210 });
        if (disposed || request !== generation) { child.close(); return; }
        pip = child;
        const base = child.document.createElement('base');
        base.href = document.baseURI;
        child.document.head.append(base);
        const copies = new Map<Element, Node>();
        const syncStyles = () => {
          const sources = [...document.querySelectorAll('link[rel="stylesheet"], style')];
          for (const [source, copy] of copies) {
            if (!sources.includes(source)) { copy.parentNode?.removeChild(copy); copies.delete(source); }
          }
          for (const source of sources) {
            const previous = copies.get(source);
            const copy = source.cloneNode(true);
            if (previous && previous.isEqualNode(copy)) continue;
            if (previous) previous.parentNode?.replaceChild(copy, previous);
            else child.document.head.append(copy);
            copies.set(source, copy);
          }
        };
        const syncTheme = () => {
          const root = child.document.documentElement;
          root.className = document.documentElement.className;
          root.style.cssText = document.documentElement.style.cssText;
          const theme = getComputedStyle(document.documentElement);
          for (const name of theme) if (name.startsWith('--')) root.style.setProperty(name, theme.getPropertyValue(name));
          root.style.minWidth = '0';
          root.style.overflow = 'hidden';
        };
        syncStyles(); syncTheme();
        const themeObserver = new MutationObserver(syncTheme);
        themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'style', 'data-theme'] });
        const styleObserver = new MutationObserver(syncStyles);
        styleObserver.observe(document.head, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ['href', 'media', 'disabled'] });
        window.addEventListener('resize', syncTheme);
        child.document.title = '恋上听书 · 迷你播放器';
        child.document.body.style.cssText = 'margin:0;overflow:hidden;min-width:0';
        target.value = child.document.body;
        const hidden = () => { if (pip === child) close(); };
        child.addEventListener('pagehide', hidden, { once: true });
        detach = () => {
          themeObserver.disconnect(); styleObserver.disconnect();
          window.removeEventListener('resize', syncTheme);
          child.removeEventListener('pagehide', hidden);
        };
      }
      open.value = true;
    } catch {
      const stillRequested = request === generation;
      close();
      if (!disposed && stillRequested) open.value = true;
    }
    finally { opening = false; }
  }
  onScopeDispose(() => { disposed = true; close(); });
  return { open, target, show, close };
}
