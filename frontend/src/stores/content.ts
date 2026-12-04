import { defineStore } from 'pinia';
import { ref } from 'vue';
import { courseService, search } from '../api';
import type { GoodsInterface, CategoryTreeInterface } from '../api/category/interfaces';
import type { SearchItemInterface } from '../api/search/interfaces';
import type { ListeningAlbum } from '../data/catalog';
import { demoAlbums, categories } from '../data/catalog';
import { isDemoMode } from '../config';

export function toListeningAlbum(item: GoodsInterface | SearchItemInterface): ListeningAlbum {
  return { id: item.id, title: item.albumTitle.replace(/<font style=['"]color:red['"]>|<\/font>/gi, ''), creator: item.announcerName, category: '', cover: item.coverUrl, description: item.albumIntro, count: item.includeTrackCount, demo: false, payType: item.payType };
}

export const useContentStore = defineStore('content', () => {
  const albums = ref<ListeningAlbum[]>(isDemoMode ? demoAlbums : []);
  const categoryOptions = ref<{ id: number | string; name: string }[]>(isDemoMode ? categories.slice(1).map(name => ({ id: name, name })) : []);
  const loading = ref(false);
  const error = ref('');
  let initialized = false;
  let loadVersion = 0;

  async function loadCategory(categoryId?: number | string) {
    if (isDemoMode) return;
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

  async function initialize() {
    if (initialized || isDemoMode) return;
    initialized = true;
    loading.value = true;
    try {
      const response = await courseService.getAllCategory();
      const tree = response.data as unknown as CategoryTreeInterface[];
      categoryOptions.value = tree.map(item => ({ id: item.categoryId, name: item.categoryName }));
      await loadCategory(categoryOptions.value[0]?.id);
    } catch (failure) { error.value = failure instanceof Error ? failure.message : '分类暂时无法加载'; }
    finally { loading.value = false; }
  }

  return { albums, categoryOptions, loading, error, initialize, loadCategory };
});
