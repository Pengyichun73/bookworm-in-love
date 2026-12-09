import Service from '../utils/request';
export interface PublicCreator {
  heroBgUrl?: string | null; heroBgType?: 'image' | 'video' | null;
  id: number; nickname: string; avatarUrl: string | null; intro: string | null;
  albumCount: number; trackCount: number; playCount: number;
}
export interface CreatorPage<T> { records: T[]; total: number; current: number; size: number; pages: number }
export interface CreatorAlbum { id: number; albumTitle: string; coverUrl: string; albumIntro: string; payType: string; priceType: string; includeTrackCount: number; createTime: string }
export interface CreatorTrack { trackId: number; trackTitle: string; mediaDuration: number; coverUrl: string; albumId: number; albumTitle: string; payType: string; priceType: string; playCount: number }
export type PublicTrackMatch = Omit<CreatorTrack, 'playCount' | 'mediaDuration' | 'coverUrl'> & {
  creator: string | null; mediaDuration: number | null; coverUrl: string | null; freePreview: number;
};
class CreatorsApi extends Service {
  searchTracks(q: string, page: number, size: number, signal: AbortSignal) {
    return this.get<{ records: PublicTrackMatch[]; hasMore: boolean }>({ url: '/api/user/creators/tracks/search', data: { q, page, size }, signal, loading: false });
  }
  search(q = '', page = 1, size = 20, signal?: AbortSignal) { return this.get<CreatorPage<PublicCreator>>({ url: '/api/user/creators', data: { q, page, size }, signal }); }
  profile(id: number, signal?: AbortSignal) { return this.get<PublicCreator>({ url: `/api/user/creators/${id}`, signal }); }
  albums(id: number, page = 1) { return this.get<CreatorPage<CreatorAlbum>>({ url: `/api/user/creators/${id}/albums`, data: { page, size: 12 } }); }
  tracks(id: number) { return this.get<CreatorTrack[]>({ url: `/api/user/creators/${id}/tracks` }); }
}
export const creatorsApi = new CreatorsApi();
