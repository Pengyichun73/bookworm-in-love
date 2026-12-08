import { computed, nextTick, onScopeDispose, ref, shallowRef, watch } from 'vue';
import { isComposingKey } from '../utils/keyboard';

interface OverlayOptions {
  open: () => boolean;
  close: () => void;
  panel: () => HTMLElement | undefined | null;
  trigger?: () => HTMLElement | undefined | null;
  initialFocus?: () => HTMLElement | undefined | null;
  extraRoots?: () => (HTMLElement | null | undefined)[];
  modal?: boolean | 'mobile';
  autoFocus?: boolean | (() => boolean);
  dismissOutside?: boolean;
}
interface OverlayEntry {
  id: symbol;
  parent?: symbol;
  options: OverlayOptions;
  returnTo: HTMLElement | null;
}
const stack = shallowRef<OverlayEntry[]>([]);
const mobile = ref(false);
let revision = 0;
let listening = false;
let locked = false;
let previousOverflow = '';
let lockedPanel: HTMLElement | null = null;
let previousPanelOverflow = '';
let mediaQuery: MediaQueryList | undefined;
const focusSelector = 'button:not(:disabled), a[href], input:not(:disabled):not([type="hidden"]), textarea:not(:disabled), select:not(:disabled), summary, [tabindex]:not([tabindex="-1"]), [contenteditable="true"]';
function isModal(entry: OverlayEntry) { return entry.options.modal === true || entry.options.modal === 'mobile' && mobile.value; }
function roots(entry: OverlayEntry) {
  return [entry.options.panel(), ...(entry.options.extraRoots?.() || []), ...(isModal(entry) ? [document.querySelector<HTMLElement>('.toast-message')] : [])]
    .filter((root): root is HTMLElement => Boolean(root?.isConnected));
}
function descendant(entry: OverlayEntry, parent: OverlayEntry): boolean {
  let ancestor = entry.parent;
  while (ancestor) {
    if (ancestor === parent.id) return true;
    ancestor = stack.value.find(item => item.id === ancestor)?.parent;
  }
  return false;
}
function family(entry: OverlayEntry) { return stack.value.filter(item => item === entry || descendant(item, entry)); }
function contains(entry: OverlayEntry, target: Node) { return family(entry).some(item => roots(item).some(root => root.contains(target))); }
function modalEntry() { return [...stack.value].reverse().find(isModal); }
function focusable(elements: HTMLElement[]) {
  return [...new Set(elements.flatMap(root => [root, ...root.querySelectorAll<HTMLElement>(focusSelector)]))]
    .filter(element => element.tabIndex >= 0 && !element.closest('[inert], [hidden], [aria-hidden="true"]') && !element.matches(':disabled')
      && element.getClientRects().length > 0 && getComputedStyle(element).visibility !== 'hidden');
}
function focusEntry(entry: OverlayEntry) {
  const requested = entry.options.initialFocus?.();
  const target = requested?.isConnected && requested.getClientRects().length && !requested.matches(':disabled')
    ? requested : focusable(roots(entry))[0] || entry.options.panel();
  if (!target?.isConnected) return;
  if (!target.matches(focusSelector) && !target.hasAttribute('tabindex')) target.tabIndex = -1;
  target.focus({ preventScroll: true });
}
function remove(entry: OverlayEntry, restore: boolean) {
  if (!stack.value.includes(entry)) return;
  const wasTop = stack.value.at(-1) === entry;
  stack.value = stack.value.filter(item => item !== entry);
  const operation = ++revision;
  if (!restore || !wasTop) return;
  void nextTick(() => {
    if (operation !== revision) return;
    const target = entry.options.trigger?.() || entry.returnTo;
    const modal = modalEntry();
    if (target?.isConnected && !target.matches(':disabled') && !target.closest('[inert], [hidden], [aria-hidden="true"]') && target.getClientRects().length
      && (!modal || contains(modal, target))) target.focus({ preventScroll: true });
    else {
      const fallback = modal ? family(modal).at(-1) : stack.value.at(-1);
      if (fallback) focusEntry(fallback);
    }
  });
}
function dismiss(entry: OverlayEntry, restore = true) {
  if (!stack.value.includes(entry)) return;
  for (const child of [...family(entry)].reverse()) {
    if (child !== entry) { remove(child, false); child.options.close(); }
  }
  remove(entry, restore);
  entry.options.close();
}
function promote(entry: OverlayEntry) {
  if (stack.value.at(-1) === entry) return;
  const lineage = new Set<symbol>([entry.id]);
  let ancestor = entry.parent;
  while (ancestor) { lineage.add(ancestor); ancestor = stack.value.find(item => item.id === ancestor)?.parent; }
  const branch = stack.value.filter(item => lineage.has(item.id) || descendant(item, entry));
  stack.value = [...stack.value.filter(item => !branch.includes(item)), ...branch];
  revision++;
}
function keyboard(event: KeyboardEvent) {
  if (event.defaultPrevented || isComposingKey(event)) return;
  const top = stack.value.at(-1);
  if (!top) return;
  if (event.key === 'Escape') {
    event.preventDefault();
    event.stopImmediatePropagation();
    if (!event.repeat) dismiss(top);
    return;
  }
  const modal = modalEntry();
  if (event.key !== 'Tab' || !modal) return;
  const controls = focusable(family(modal).flatMap(roots));
  const first = controls[0];
  const last = controls.at(-1);
  if (!first) { event.preventDefault(); focusEntry(modal); return; }
  if (event.shiftKey && (document.activeElement === first || !controls.includes(document.activeElement as HTMLElement))) { event.preventDefault(); last?.focus(); }
  else if (!event.shiftKey && (document.activeElement === last || !controls.includes(document.activeElement as HTMLElement))) { event.preventDefault(); first.focus(); }
}
function pointer(event: PointerEvent) {
  if (!(event.target instanceof Node)) return;
  const target = event.target;
  const modal = modalEntry();
  if (modal && !contains(modal, target) && !modal.options.trigger?.()?.contains(target)) {
    event.preventDefault(); event.stopImmediatePropagation();
    for (const child of [...family(modal)].reverse()) if (child !== modal && child.options.dismissOutside) dismiss(child, false);
    if (modal.options.dismissOutside) dismiss(modal);
    return;
  }
  for (const entry of [...stack.value].reverse()) {
    if (entry.options.dismissOutside && !contains(entry, target) && !entry.options.trigger?.()?.contains(target)) dismiss(entry, false);
  }
  const owner = [...stack.value].reverse().find(entry => roots(entry).some(root => root.contains(target)));
  if (owner) promote(owner);
}
function focused(event: FocusEvent) {
  if (!(event.target instanceof Node)) return;
  const modal = modalEntry();
  if (modal && !contains(modal, event.target)) { focusEntry(family(modal).at(-1) || modal); return; }
  const owner = [...stack.value].reverse().find(entry => roots(entry).some(root => root.contains(event.target as Node)));
  if (owner) promote(owner);
}
function mediaChanged(event: MediaQueryListEvent) {
  mobile.value = event.matches;
  if (event.matches) void nextTick(() => {
    const modal = modalEntry();
    if (modal && document.activeElement instanceof Node && !contains(modal, document.activeElement)) focusEntry(family(modal).at(-1) || modal);
  });
}
function synchronize() {
  if (stack.value.length && !listening) {
    listening = true;
    document.addEventListener('keydown', keyboard, true);
    document.addEventListener('pointerdown', pointer, true);
    document.addEventListener('focusin', focused, true);
    mediaQuery = window.matchMedia('(max-width: 720px)');
    mediaQuery.addEventListener('change', mediaChanged);
    mobile.value = mediaQuery.matches;
  } else if (!stack.value.length && listening) {
    listening = false;
    document.removeEventListener('keydown', keyboard, true);
    document.removeEventListener('pointerdown', pointer, true);
    document.removeEventListener('focusin', focused, true);
    mediaQuery?.removeEventListener('change', mediaChanged);
  }
  const shouldLock = stack.value.some(isModal);
  if (shouldLock && !locked) {
    previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    lockedPanel = document.getElementById('main-content');
    if (lockedPanel) { previousPanelOverflow = lockedPanel.style.overflow; lockedPanel.style.overflow = 'hidden'; }
    locked = true;
  } else if (!shouldLock && locked) {
    document.body.style.overflow = previousOverflow;
    if (lockedPanel) lockedPanel.style.overflow = previousPanelOverflow;
    lockedPanel = null;
    locked = false;
  }
}
watch([stack, mobile], synchronize, { flush: 'sync' });

export function useOverlay(options: OverlayOptions) {
  let entry: OverlayEntry | undefined;
  const layer = ref(600);
  const top = computed(() => { const entries = stack.value; return Boolean(entry && entries.at(-1) === entry); });
  const active = computed(() => { const entries = stack.value; return Boolean(entry && entries.includes(entry)); });
  const modal = computed(() => options.modal === true || options.modal === 'mobile' && mobile.value);
  const blocking = computed(() => { const current = modalEntry(); return Boolean(entry && current === entry); });
  const style = computed(() => ({ zIndex: layer.value, pointerEvents: active.value ? 'auto' as const : 'none' as const }));
  watch(stack, entries => {
    const index = entry ? entries.indexOf(entry) : -1;
    if (index >= 0) layer.value = 600 + index * 20;
  }, { flush: 'sync' });
  watch(options.open, visible => {
    if (!visible) {
      if (entry) {
        for (const child of [...family(entry)].reverse()) if (child !== entry) dismiss(child, false);
        remove(entry, true);
        entry = undefined;
      }
      return;
    }
    if (entry) return;
    const trigger = options.trigger?.() || (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    const parent = (trigger && [...stack.value].reverse().find(item => roots(item).some(root => root.contains(trigger)))) || modalEntry();
    if (parent) promote(parent);
    entry = { id: Symbol('overlay'), options, returnTo: trigger, parent: parent?.id };
    stack.value = [...stack.value, entry];
    const current = entry;
    revision++;
    void nextTick(() => {
      const autoFocus = typeof options.autoFocus === 'function' ? options.autoFocus() : options.autoFocus !== false;
      if (entry === current && top.value && autoFocus) focusEntry(current);
    });
  }, { immediate: true, flush: 'sync' });
  onScopeDispose(() => {
    if (!entry) return;
    for (const child of [...family(entry)].reverse()) if (child !== entry) dismiss(child, false);
    remove(entry, false);
    entry = undefined;
  });
  return { style, layer, top, modal, blocking, active,
    contains: (target: EventTarget | null) => Boolean(entry && target instanceof Node && contains(entry, target)),
    close: (restore = true) => { if (entry) dismiss(entry, restore); else options.close(); } };
}

export function hasActiveOverlay() { return stack.value.length > 0; }
export function hasModalOverlay() { return stack.value.some(isModal); }

export function useOverlayNoticeStyle() {
  return computed(() => stack.value.length ? { zIndex: 601 + stack.value.length * 20 } : undefined);
}

export function useOverlayHostStyle(host: () => HTMLElement | undefined, lift = true) {
  return computed(() => {
    const root = host();
    let highest = 0;
    if (root) stack.value.forEach((entry, index) => {
      if (roots(entry).some(panel => panel === root || root.contains(panel))) highest = Math.max(highest, 601 + index * 20);
    });
    return highest ? lift ? { zIndex: highest } : { isolation: 'auto' as const } : undefined;
  });
}
