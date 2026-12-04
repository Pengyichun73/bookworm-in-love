import { onBeforeUnmount, ref, toValue, watch, type MaybeRefOrGetter } from 'vue';
import { transcriptsService, type Transcript } from '../api/transcripts';
import { transcriptPublicationVersion } from './useTranscriptSidebar';

export function usePublishedTranscript(trackId: MaybeRefOrGetter<number>, identity: MaybeRefOrGetter<string>) {
  const transcript = ref<Transcript | null>(null);
  const loading = ref(false);
  const error = ref('');
  let version = 0;

  async function reload() {
    const request = ++version;
    const id = toValue(trackId);
    transcript.value = null;
    error.value = '';
    loading.value = id > 0;
    if (!id) return;
    try {
      const response = await transcriptsService.published(id);
      if (request === version) transcript.value = response.data;
    } catch (failure) {
      if (request === version) error.value = failure instanceof Error ? failure.message : '字幕暂时无法读取';
    } finally { if (request === version) loading.value = false; }
  }

  watch([() => toValue(trackId), () => toValue(identity), () => transcriptPublicationVersion[toValue(trackId)]], () => { void reload(); }, { immediate: true });
  onBeforeUnmount(() => { version++; });
  return { transcript, loading, error, reload };
}
