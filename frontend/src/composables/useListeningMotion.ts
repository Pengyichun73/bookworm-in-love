import { computed, onMounted, onScopeDispose, ref } from 'vue';
import { useVisualPreferencesStore } from '../stores/visualPreferences';

export function useListeningMotion(active: () => boolean, enabled: () => boolean) {
  const visual = useVisualPreferencesStore();
  const hidden = ref(document.hidden);
  const preference = window.matchMedia('(prefers-reduced-motion: reduce)');
  const reduced = ref(preference.matches);
  const running = computed(() => active() && enabled() && !hidden.value && !reduced.value && !visual.effectiveReducedMotion);
  function visibility() { hidden.value = document.hidden; }
  function changed(event: MediaQueryListEvent) { reduced.value = event.matches; }
  onMounted(() => {
    visibility();
    reduced.value = preference.matches;
    document.addEventListener('visibilitychange', visibility);
    preference.addEventListener('change', changed);
  });
  onScopeDispose(() => {
    document.removeEventListener('visibilitychange', visibility);
    preference.removeEventListener('change', changed);
  });
  return { running, hidden, reduced };
}
