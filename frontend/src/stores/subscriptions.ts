import { defineStore } from 'pinia';
import { reactive, ref, watch } from 'vue';
import { albumsService } from '../api';
import { useAuthStore } from './auth';
import { runOptimistic } from '../utils/optimistic';

export const useSubscriptionsStore = defineStore('subscriptions', () => {
  const auth = useAuthStore();
  const values = reactive<Record<string, boolean | undefined>>({});
  const pending = reactive<Record<string, boolean>>({});
  const revision = ref(0);
  let generation = 0;
  const requests = new Map<string, Promise<void>>();
  watch([() => auth.token, () => auth.profile?.id, () => auth.sessionRevision], () => {
    generation++;
    for (const key of Object.keys(values)) delete values[key];
    for (const key of Object.keys(pending)) delete pending[key];
    requests.clear();
    revision.value++;
  }, { flush: 'sync' });
  function load(id: number): Promise<void> {
    const key = String(id);
    if (!auth.isAuthenticated || pending[key] || values[key] !== undefined) return Promise.resolve();
    if (requests.has(key)) return requests.get(key)!;
    const version = generation;
    const request = albumsService.isSubscribeAlbum(id).then(response => { if (version === generation && !pending[key]) values[key] = Boolean(response.data); }).finally(() => { if (requests.get(key) === request) requests.delete(key); });
    requests.set(key, request);
    return request;
  }
  async function toggle(id: number) {
    const key = String(id);
    if (!auth.isAuthenticated || pending[key]) return;
    const token = auth.token;
    const version = generation;
    await load(id);
    if (!auth.isAuthenticated || auth.token !== token || version !== generation || pending[key]) return;
    const previous = values[key];
    pending[key] = true;
    try {
      await runOptimistic(() => { values[key] = !previous; }, async () => {
        const response = await albumsService.setSubscribeAlbum(id, !previous);
        if (version === generation) { values[key] = Boolean(response.data); revision.value++; }
      }, () => { if (version === generation) values[key] = previous; });
    } finally { if (version === generation) pending[key] = false; }
  }
  return { values, pending, revision, load, toggle };
});
