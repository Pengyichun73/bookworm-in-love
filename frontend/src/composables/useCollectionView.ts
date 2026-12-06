import { ref, watch } from 'vue';
import { readLocal, saveLocal } from '../utils/storage';

export type CollectionView = 'grid' | 'list' | 'compact';
export type CollectionScope = 'saved' | 'history' | 'subscriptions' | 'purchases' | 'cloud-history' | 'cloud-collections';
const scopes: CollectionScope[] = ['saved', 'history', 'subscriptions', 'purchases', 'cloud-history', 'cloud-collections'];
function validView(value: unknown): value is CollectionView { return value === 'grid' || value === 'list' || value === 'compact'; }

export function useCollectionView(scope: () => CollectionScope) {
  const view = ref<CollectionView>('list');
  const storageError = ref(false);
  watch(scope, current => {
    const data = readLocal<unknown>('bookworm.collection-views.v1', null);
    const saved = data && typeof data === 'object' && !Array.isArray(data) ? (data as Record<string, unknown>)[current] : undefined;
    view.value = validView(saved) ? saved : current === 'saved' || current === 'subscriptions' ? 'grid' : 'list';
    storageError.value = false;
  }, { immediate: true, flush: 'sync' });
  function select(value: CollectionView) {
    if (!validView(value)) return;
    view.value = value;
    const stored = readLocal<unknown>('bookworm.collection-views.v1', null);
    const preferences: Partial<Record<CollectionScope, CollectionView>> = {};
    if (stored && typeof stored === 'object' && !Array.isArray(stored)) {
      for (const key of scopes) {
        const previous = (stored as Record<string, unknown>)[key];
        if (validView(previous)) preferences[key] = previous;
      }
    }
    preferences[scope()] = value;
    storageError.value = !saveLocal('bookworm.collection-views.v1', preferences);
  }
  return { view, storageError, select };
}
