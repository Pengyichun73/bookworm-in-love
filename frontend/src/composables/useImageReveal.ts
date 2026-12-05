import { nextTick, onScopeDispose, ref, watch } from 'vue';

export function useImageReveal(source: () => string | null | undefined) {
  const image = ref<HTMLImageElement>();
  const ready = ref(false);
  const failed = ref(false);
  let generation = 0;

  async function reveal() {
    const element = image.value;
    const request = generation;
    if (!element?.complete || !element.naturalWidth) return;
    try { await element.decode(); } catch { if (!element.naturalWidth) return; }
    if (request === generation && element === image.value) ready.value = true;
  }

  function fail(event: Event) {
    if (event.target !== image.value) return;
    ready.value = false;
    failed.value = true;
  }

  watch(source, () => {
    generation++;
    ready.value = false;
    failed.value = false;
    void nextTick(reveal);
  }, { immediate: true });
  onScopeDispose(() => { generation++; });
  return { image, ready, failed, reveal, fail };
}
