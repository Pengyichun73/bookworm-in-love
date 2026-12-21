import { onScopeDispose, ref, watch, type Ref } from 'vue';

export function useDeferredImage(target: Ref<HTMLElement | undefined>, priority: () => boolean = () => false) {
  const requested = ref(false);
  let observer: IntersectionObserver | undefined;

  watch([target, priority], ([element, eager]) => {
    observer?.disconnect();
    if (requested.value) return;
    if (eager) {
      requested.value = true;
      return;
    }
    if (!element) return;
    if (!('IntersectionObserver' in window)) {
      requested.value = true;
      return;
    }
    observer = new IntersectionObserver(entries => {
      if (!entries.some(entry => entry.isIntersecting)) return;
      requested.value = true;
      observer?.disconnect();
    }, { rootMargin: '160px' });
    observer.observe(element);
  }, { immediate: true, flush: 'post' });

  onScopeDispose(() => observer?.disconnect());
  return { requested };
}
