import { computed, onBeforeUnmount, reactive, ref, useId } from 'vue';

const activePanel = ref<string | null>(null);
export const assistantOwnsSidebar = ref(false);
export const assistantOpen = ref(false);
export const transcriptSidebarTab = ref<'listening' | 'manage'>('listening');
export const transcriptPublicationVersion = reactive<Record<number, number>>({});
export function hasTranscriptSidebar() { return activePanel.value !== null; }
export function closeTranscriptSidebar() {
  activePanel.value = null;
  document.documentElement.classList.remove('transcript-sidebar-open');
}

export function notifyTranscriptPublished(trackId: number) {
  transcriptPublicationVersion[trackId] = (transcriptPublicationVersion[trackId] || 0) + 1;
}

export function useTranscriptSidebar() {
  const id = useId();
  function close() {
    if (activePanel.value !== id) return;
    activePanel.value = null;
    document.documentElement.classList.remove('transcript-sidebar-open');
  }
  const open = computed({
    get: () => activePanel.value === id,
    set: visible => {
      if (!visible) close();
      else { activePanel.value = id; document.documentElement.classList.add('transcript-sidebar-open'); }
    },
  });
  onBeforeUnmount(close);
  return { id: `transcript-${id}`, open };
}
