import { onScopeDispose, ref, shallowRef } from 'vue';

interface PipApi { requestWindow(options: { width: number; height: number }): Promise<Window> }

export function useMiniPlayer(canAutoEnter: () => boolean = () => true) {
  const open = ref(false);
  const target = shallowRef<HTMLElement>();
  const error = ref('');
  const supported = window.isSecureContext && 'documentPictureInPicture' in window;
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
  function returnToTab() { window.focus(); close(); }
  async function show(automatic = false) {
    if (opening || disposed) return;
    if (automatic && (!document.hidden || !canAutoEnter())) return;
    if (open.value) {
      if (!automatic) { if (pip) pip.focus(); else close(); }
      return;
    }
    opening = true;
    error.value = '';
    const request = ++generation;
    try {
      const api = (window as Window & { documentPictureInPicture?: PipApi }).documentPictureInPicture;
      if (supported && api) {
        const child = await api.requestWindow({ width: 360, height: 496 });
        if (disposed || request !== generation || automatic && (!document.hidden || !canAutoEnter())) { child.close(); return; }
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
        child.document.documentElement.lang = 'zh-CN';
        child.document.title = '恋上听书 · 桌面画中画';
        child.document.body.style.cssText = 'margin:0;overflow:hidden;min-width:0;height:100dvh';
        target.value = child.document.body;
        const hidden = () => { if (pip === child) close(); };
        child.addEventListener('pagehide', hidden, { once: true });
        detach = () => {
          themeObserver.disconnect(); styleObserver.disconnect();
          window.removeEventListener('resize', syncTheme);
          child.removeEventListener('pagehide', hidden);
        };
      } else if (automatic) return;
      open.value = true;
    } catch (failure) {
      const stillRequested = request === generation;
      close();
      if (!disposed && stillRequested) {
        error.value = failure instanceof DOMException && failure.name === 'NotAllowedError'
          ? '浏览器未允许打开画中画。请点击画中画按钮，或检查地址栏中的网站权限。'
          : '画中画窗口未能打开，播放仍在原页面继续。请稍后重试。';
      }
    }
    finally { opening = false; }
  }
  function visibilityChanged() {
    if (!document.hidden && (open.value || opening)) close();
  }
  document.addEventListener('visibilitychange', visibilityChanged);
  onScopeDispose(() => { disposed = true; document.removeEventListener('visibilitychange', visibilityChanged); close(); });
  return { open, target, show, close, returnToTab, error, supported };
}
