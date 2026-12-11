import { search } from '../api';
import { creatorsApi } from '../api/creators';

export interface ContentSuggestion {
  key: string; title: string; path: string; creator: boolean; type: 'album' | 'track' | 'creator';
  cover?: string | null; subtitle?: string | null; highlight?: string | null;
}
export async function getContentSuggestions(keyword: string, signal?: AbortSignal): Promise<ContentSuggestion[]> {
  const [albumResult, creatorResult, artworkResult] = await Promise.allSettled([
    search.getSearchSuggestions(keyword, signal), creatorsApi.search(keyword, 1, 4, signal),
    search.getSearchAlbumInfo({ keyword, pageNo: 1, pageSize: 6 }, signal),
  ]);
  if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
  if (albumResult.status === 'rejected' && creatorResult.status === 'rejected' && artworkResult.status === 'rejected') throw new Error('搜索建议暂不可用，可继续搜索完整结果。');
  const suggestions = albumResult.status === 'fulfilled' && Array.isArray(albumResult.value.data) ? albumResult.value.data : [];
  const creators = creatorResult.status === 'fulfilled' && Array.isArray(creatorResult.value.data?.records) ? creatorResult.value.data.records : [];
  const metadata = artworkResult.status === 'fulfilled' && Array.isArray(artworkResult.value.data?.list) ? artworkResult.value.data.list : [];
  const plainTitle = (title: string) => title.replace(/<font style=['"]color:red['"]>|<\/font>/gi, '').trim();
  const covers = new Map(metadata.map(item => [plainTitle(item.albumTitle), item.coverUrl]));
  return [
    ...suggestions.filter(item => item.type === 'album').slice(0, 4).map(item => ({ key: `album-${item.id}`, title: item.title, path: `/album/${item.id}`, creator: false, type: 'album' as const, cover: item.coverUrl || covers.get(plainTitle(item.title)), subtitle: item.subtitle, highlight: item.highlight })),
    ...suggestions.filter(item => item.type === 'track').slice(0, 4).map(item => ({ key: `track-${item.id}`, title: item.title, path: `/track/${item.id}`, creator: false, type: 'track' as const, cover: item.coverUrl, subtitle: item.subtitle, highlight: item.highlight })),
    ...suggestions.filter(item => item.type === 'creator').slice(0, 3).map(item => ({ key: `es-creator-${item.id}`, title: item.title, path: `/creator/${item.id}`, creator: true, type: 'creator' as const, cover: item.coverUrl, subtitle: item.subtitle, highlight: item.highlight })),
    ...creators.slice(0, 3).filter(item => !suggestions.some(suggestion => suggestion.type === 'creator' && suggestion.id === item.id))
      .map(item => ({ key: `creator-${item.id}`, title: item.nickname, path: `/creator/${item.id}`, creator: true, type: 'creator' as const, cover: item.avatarUrl, subtitle: '创作者' })),
  ];
}
