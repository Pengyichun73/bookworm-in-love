export function isComposingKey(event: KeyboardEvent) {
  return event.isComposing || event.keyCode === 229;
}

export function isEditingTarget(target: EventTarget | null) {
  return target instanceof Element && Boolean(target.closest('input, textarea, select, [contenteditable]:not([contenteditable="false"]), [role="textbox"], [role="combobox"]'));
}

export function isPlaybackShortcutTarget(target: EventTarget | null) {
  return isEditingTarget(target) || target instanceof Element && Boolean(target.closest('button, a, summary, [role="slider"], [role="menu"], [role="separator"]'));
}
