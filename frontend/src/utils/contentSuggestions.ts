import { search } from '../api';
import { creatorsApi } from '../api/creators';

export interface ContentSuggestion {
  key: string; title: string; path: string; creator: boolean; type: 'album' | 'track' | 'creator';
  cover?: string | null; subtitle?: string | null; highlight?: string | null;
}
export async function getContentSuggestions(keyword: string, signal?: AbortSignal): Promise<ContentSuggestion[]> {
  try {
    const response = await search.getSearchSuggestions(keyword, signal);
    if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
    if (!Array.isArray(response.data)) throw new Error('搜索建议返回格式异常');
    return ['album', 'track', 'creator'].flatMap(type => response.data
      .filter(item => item.type === type).slice(0, type === 'creator' ? 3 : 4)
      .map(item => ({ key: `${item.type}-${item.id}`, title: item.title, path: `/${item.type}/${item.id}`,
        creator: item.type === 'creator', type: item.type, cover: item.coverUrl, subtitle: item.subtitle, highlight: item.highlight })));
  } catch (failure) {
    if (signal?.aborted || failure instanceof DOMException && failure.name === 'AbortError') throw failure;
  }
  const [creatorResult, artworkResult] = await Promise.allSettled([
    creatorsApi.search(keyword, 1, 4, signal),
    search.getSearchAlbumInfo({ keyword, pageNo: 1, pageSize: 6 }, signal),
  ]);
  if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
  if (creatorResult.status === 'rejected' && artworkResult.status === 'rejected') throw new Error('搜索建议暂不可用，可继续搜索完整结果。');
  const creators = creatorResult.status === 'fulfilled' && Array.isArray(creatorResult.value.data?.records) ? creatorResult.value.data.records : [];
  const metadata = artworkResult.status === 'fulfilled' && Array.isArray(artworkResult.value.data?.list) ? artworkResult.value.data.list : [];
  const plainTitle = (title: string) => title.replace(/<font style=['"]color:red['"]>|<\/font>/gi, '').trim();
  return [
    ...metadata.slice(0, 4).map(item => ({ key: `album-${item.id}`, title: plainTitle(item.albumTitle), path: `/album/${item.id}`, creator: false, type: 'album' as const, cover: item.coverUrl, subtitle: item.announcerName, highlight: item.albumTitle })),
    ...creators.slice(0, 3)
      .map(item => ({ key: `creator-${item.id}`, title: item.nickname, path: `/creator/${item.id}`, creator: true, type: 'creator' as const, cover: item.avatarUrl, subtitle: '创作者' })),
  ];
}
