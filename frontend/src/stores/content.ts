import { defineStore } from 'pinia';
import { ref } from 'vue';
import { courseService, search } from '../api';
import type { GoodsInterface, CategoryTreeInterface } from '../api/category/interfaces';
import type { SearchItemInterface } from '../api/search/interfaces';
import type { ListeningAlbum } from '../data/catalog';
import { demoAlbums, categories } from '../data/catalog';
import { isDemoMode } from '../config';
import { searchHighlight } from '../utils/searchHighlight';

function plainSearchTitle(value: string) {
  return value.replace(/<font style=['"]color:red['"]>|<\/font>|<mark>|<\/mark>/gi, '');
}

export function toListeningAlbum(item: GoodsInterface | SearchItemInterface): ListeningAlbum {
  const rawTitle = item.albumTitle ?? '';
  const title = plainSearchTitle(rawTitle);
  const highlighted = rawTitle !== title && searchHighlight(title, rawTitle).some(part => part.highlighted);
  return { id: item.id, title, ...(highlighted ? { titleHighlight: rawTitle } : {}), creator: item.announcerName, category: '', cover: item.coverUrl, description: item.albumIntro, count: item.includeTrackCount, demo: false, payType: item.payType };
}

export const useContentStore = defineStore('content', () => {
  const albums = ref<ListeningAlbum[]>(isDemoMode ? demoAlbums : []);
  const categoryOptions = ref<{ id: number | string; name: string }[]>(isDemoMode ? categories.slice(1).map(name => ({ id: name, name })) : []);
  const loading = ref(false);
  const error = ref('');
  let initialized = false;
  let initialization: Promise<void> | undefined;
  let loadVersion = 0;
  let categoryVersion = 0;
  let discoveryVersion = 0;

  async function loadCategory(categoryId?: number | string, options: { userInitiated?: boolean } = {}) {
    if (isDemoMode) return;
    if (options.userInitiated) discoveryVersion++;
    const version = ++loadVersion;
    loading.value = true;
    error.value = '';
    try {
      const response = await search.getSearchAlbumInfo({ keyword: '', pageNo: 1, pageSize: 20,
        ...(categoryId !== undefined ? { category1Id: Number(categoryId) } : {}) });
      if (version !== loadVersion) return;
      albums.value = response.data.list.map(toListeningAlbum);
    } catch (failure) { if (version === loadVersion) error.value = failure instanceof Error ? failure.message : '内容暂时无法加载'; }
    finally { if (version === loadVersion) loading.value = false; }
  }

  async function loadCategories() {
    if (isDemoMode) return;
    const version = ++categoryVersion;
    const response = await courseService.getAllCategory();
    if (version !== categoryVersion) return;
    const tree = response.data as unknown as CategoryTreeInterface[];
    categoryOptions.value = tree.map(item => ({ id: item.categoryId, name: item.categoryName }));
  }

  function initialize(): Promise<void> {
    if (initialization) return initialization;
    if (initialized || isDemoMode) return Promise.resolve();
    initialization = initializeDiscovery().finally(() => { initialization = undefined; });
    return initialization;
  }

  async function initializeDiscovery() {
    const version = ++discoveryVersion;
    loading.value = true;
    try {
      const [categoriesResult] = await Promise.allSettled([loadCategories(), loadCategory()]);
      if (version !== discoveryVersion) return;
      if (categoriesResult.status === 'rejected' && !error.value) {
        error.value = '分类暂时无法加载，仍可浏览已返回的内容。';
      }
      if (version === discoveryVersion) initialized = !error.value;
    } catch (failure) { if (version === discoveryVersion) error.value = failure instanceof Error ? failure.message : '分类暂时无法加载'; }
    finally { if (version === discoveryVersion) loading.value = false; }
  }

  return { albums, categoryOptions, loading, error, initialize, loadCategories, loadCategory };
});
