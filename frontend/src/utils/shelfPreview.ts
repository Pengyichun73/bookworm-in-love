import { albumsService } from '../api';
import type { PlaylistItem } from '../stores/playlists';
import type { PreviewEntry } from '../stores/previewReel';
import type { ListeningAlbum } from '../data/catalog';
import { resolveMediaUrl } from './media';

export async function shelfEntries(item: PlaylistItem, signal: AbortSignal): Promise<PreviewEntry[]> {
  const album: ListeningAlbum = { id: item.albumId, title: item.kind === 'album' ? item.title : '所属专辑', creator: item.creator, cover: resolveMediaUrl(item.cover), description: '', category: '', count: 0, demo: item.albumId.startsWith('demo-') };
  if (album.demo) return [{ album, chapter: { id: item.id, title: item.title, duration: 0 } }];
  if (item.kind === 'track') {
    const detail = (await albumsService.getTrackDetail(Number(item.id), { signal })).data;
    return [{ album: { ...album, title: detail.albumTitle, cover: detail.coverUrl || detail.albumCoverUrl || album.cover }, chapter: { id: detail.trackId, title: detail.trackTitle, duration: detail.mediaDuration || 0, locked: !detail.playable, accessLabel: detail.accessLabel, previewStartSec: detail.previewStartSec, previewEndSec: detail.previewEndSec, previewSource: detail.previewSource }, intro: detail.trackIntro || '' }];
  }
  const data = (await albumsService.getAlbumTrackList({ albumId: Number(item.albumId), page: 1, limit: 20 }, signal)).data;
  return data.records.map(track => ({ album, chapter: { id: track.trackId, title: track.trackTitle, duration: track.mediaDuration, locked: track.playable === undefined ? track.isShowPaidMark : !track.playable, previewStartSec: track.previewStartSec, previewEndSec: track.previewEndSec, previewSource: track.previewSource } }));
}
