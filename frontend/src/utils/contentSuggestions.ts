import { search } from '../api';
import { creatorsApi } from '../api/creators';

export interface ContentSuggestion { key: string; title: string; path: string; creator: boolean; cover?: string | null }
export async function getContentSuggestions(keyword: string, signal?: AbortSignal): Promise<ContentSuggestion[]> {
  const [albumResult, creatorResult, artworkResult] = await Promise.allSettled([
    search.getSearchSuggestions(keyword, signal), creatorsApi.search(keyword, 1, 4, signal),
    search.getSearchAlbumInfo({ keyword, pageNo: 1, pageSize: 6 }, signal),
  ]);
  if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
  if (albumResult.status === 'rejected' && creatorResult.status === 'rejected' && artworkResult.status === 'rejected') throw new Error('搜索建议暂不可用，可继续搜索完整结果。');
  const albums = albumResult.status === 'fulfilled' ? [...new Set((Array.isArray(albumResult.value.data) ? albumResult.value.data : [])
    .filter(item => typeof item === 'string' && item.trim()))].slice(0, 6) : [];
  const creators = creatorResult.status === 'fulfilled' && Array.isArray(creatorResult.value.data?.records) ? creatorResult.value.data.records : [];
  const metadata = artworkResult.status === 'fulfilled' && Array.isArray(artworkResult.value.data?.list) ? artworkResult.value.data.list : [];
  const plainTitle = (title: string) => title.replace(/<font style=['"]color:red['"]>|<\/font>/gi, '').trim();
  const covers = new Map(metadata.map(item => [plainTitle(item.albumTitle), item.coverUrl]));
  const titles = [...new Set([...albums, ...metadata.map(item => plainTitle(item.albumTitle))])].slice(0, 6);
  return [
    ...titles.map(title => ({ key: `album-${title}`, title, path: `/search?q=${encodeURIComponent(title)}`, creator: false, cover: covers.get(title) })),
    ...creators.slice(0, 4).map(item => ({ key: `creator-${item.id}`, title: item.nickname, path: `/creator/${item.id}`, creator: true, cover: item.avatarUrl })),
  ];
}
