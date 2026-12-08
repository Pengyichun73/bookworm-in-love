import { nextTick, reactive, shallowRef } from 'vue';
import { closeTranscriptSidebar } from './useTranscriptSidebar';

const state = reactive({ open: false, trackKey: '', artistAvatarUrl: '', artistIntro: '', initialMode: 'cover' as 'cover' | 'artist' | 'lyrics' });
const trigger = shallowRef<HTMLElement | null>(null);
let generation = 0;
export function useImmersiveNowPlaying() {
  async function show(options: { trackKey: string; artistAvatarUrl?: string; artistIntro?: string; initialMode?: 'cover' | 'artist' | 'lyrics' }, returnTo?: HTMLElement | null) {
    const revision = ++generation;
    closeTranscriptSidebar();
    await nextTick();
    if (revision !== generation) return;
    trigger.value = returnTo || (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    Object.assign(state, { ...options, artistAvatarUrl: options.artistAvatarUrl || '', artistIntro: options.artistIntro || '', initialMode: options.initialMode || 'cover', open: true });
  }
  function close() { generation++; state.open = false; }
  return { state, trigger, show, close };
}
