import { onScopeDispose, ref } from 'vue';

export function useSleepTimer(onExpire: () => void) {
  const minutes = ref(0);
  const endsAt = ref(0);
  const expired = ref(false);
  const chapterId = ref<string | null>(null);
  let timeout: ReturnType<typeof setTimeout> | undefined;
  let generation = 0;

  function cancelTimeout() { clearTimeout(timeout); generation++; }

  function checkDeadline() {
    if (!endsAt.value || Date.now() < endsAt.value) return false;
    cancelTimeout();
    minutes.value = 0;
    endsAt.value = 0;
    expired.value = true;
    onExpire();
    return true;
  }

  function arm() {
    cancelTimeout();
    if (!endsAt.value) return;
    const version = generation;
    timeout = setTimeout(() => {
      if (version !== generation) return;
      if (!checkDeadline()) arm();
    }, Math.max(0, endsAt.value - Date.now()));
  }

  function reconcile() { if (!checkDeadline()) arm(); }

  function setMinutes(value: number) {
    if (!Number.isInteger(value) || value < 0 || value > 180) return false;
    cancelTimeout();
    chapterId.value = null;
    minutes.value = value;
    endsAt.value = value ? Date.now() + value * 60000 : 0;
    arm();
    return true;
  }

  function acknowledgeExpiration() { expired.value = false; }

  function setChapter(id: string) {
    cancelTimeout();
    minutes.value = 0;
    endsAt.value = 0;
    chapterId.value = id;
  }

  function checkChapterEnd(id: string) {
    if (chapterId.value !== id) return false;
    cancelTimeout();
    chapterId.value = null;
    expired.value = true;
    onExpire();
    return true;
  }

  function cancelChapter() { chapterId.value = null; }

  function reset() {
    cancelTimeout();
    minutes.value = 0; endsAt.value = 0; expired.value = false; chapterId.value = null;
  }

  document.addEventListener('visibilitychange', reconcile);
  window.addEventListener('pageshow', reconcile);
  window.addEventListener('focus', reconcile);
  onScopeDispose(() => {
    reset();
    document.removeEventListener('visibilitychange', reconcile);
    window.removeEventListener('pageshow', reconcile);
    window.removeEventListener('focus', reconcile);
  });
  return { minutes, endsAt, expired, chapterId, setMinutes, setChapter, checkChapterEnd, cancelChapter, checkDeadline, acknowledgeExpiration, reset };
}
