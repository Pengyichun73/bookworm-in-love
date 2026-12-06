import { search } from '../api';
import { creatorsApi } from '../api/creators';

export interface ContentSuggestion { key: string; title: string; path: string; creator: boolean }
export async function getContentSuggestions(keyword: string, signal?: AbortSignal): Promise<ContentSuggestion[]> {
  const [albumResult, creatorResult] = await Promise.allSettled([
    search.getSearchSuggestions(keyword, signal), creatorsApi.search(keyword, 1, 4, signal),
  ]);
  if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
  if (albumResult.status === 'rejected' && creatorResult.status === 'rejected') throw new Error('搜索建议暂不可用，可继续搜索完整结果。');
  const albums = albumResult.status === 'fulfilled' ? [...new Set((Array.isArray(albumResult.value.data) ? albumResult.value.data : [])
    .filter(item => typeof item === 'string' && item.trim()))].slice(0, 6) : [];
  const creators = creatorResult.status === 'fulfilled' && Array.isArray(creatorResult.value.data?.records) ? creatorResult.value.data.records : [];
  return [
    ...albums.map(title => ({ key: `album-${title}`, title, path: `/search?q=${encodeURIComponent(title)}`, creator: false })),
    ...creators.slice(0, 4).map(item => ({ key: `creator-${item.id}`, title: item.nickname, path: `/creator/${item.id}`, creator: true })),
  ];
}
