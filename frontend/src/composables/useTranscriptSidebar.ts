import { computed, onBeforeUnmount, reactive, ref, useId, watch } from 'vue';

const activePanel = ref<string | null>(null);
export const detailsSuspended = ref(false);
export const assistantOpen = ref(false);
export const transcriptSidebarTab = ref<'listening' | 'manage'>('listening');
export const transcriptPublicationVersion = reactive<Record<number, number>>({});
export function hasTranscriptSidebar() { return activePanel.value !== null; }
// 详情的持有者保持挂载。临时工具只让它退出显示和焦点栈。
export function usePlaybackPanels(player: { queueOpen: boolean }, focus: { panelOpen: boolean; closePanel(): void },
  immersive: { open: boolean }) {
  watch(() => assistantOpen.value || focus.panelOpen || player.queueOpen || immersive.open,
    value => { detailsSuspended.value = value; }, { flush: 'sync', immediate: true });
  watch(assistantOpen, visible => {
    if (visible) { player.queueOpen = false; focus.closePanel(); }
  }, { flush: 'sync' });
  watch(() => player.queueOpen, visible => {
    if (visible) { assistantOpen.value = false; focus.closePanel(); }
  }, { flush: 'sync' });
  watch(() => focus.panelOpen, visible => {
    if (visible) { assistantOpen.value = false; player.queueOpen = false; }
  }, { flush: 'sync' });
  watch(() => immersive.open, visible => {
    if (visible) { assistantOpen.value = false; player.queueOpen = false; focus.closePanel(); }
  }, { flush: 'sync' });
  watch(() => hasTranscriptSidebar() && !detailsSuspended.value, visible => {
    document.documentElement.classList.toggle('transcript-sidebar-open', visible);
  }, { flush: 'sync', immediate: true });
  onBeforeUnmount(() => {
    detailsSuspended.value = false;
    document.documentElement.classList.remove('transcript-sidebar-open');
  });
}

export function notifyTranscriptPublished(trackId: number) {
  transcriptPublicationVersion[trackId] = (transcriptPublicationVersion[trackId] || 0) + 1;
}

export function useTranscriptSidebar() {
  const id = useId();
  function close() {
    if (activePanel.value !== id) return;
    activePanel.value = null;
  }
  const open = computed({
    get: () => activePanel.value === id,
    set: visible => {
      if (!visible) close();
      else activePanel.value = id;
    },
  });
  onBeforeUnmount(close);
  return { id: `transcript-${id}`, open };
}
