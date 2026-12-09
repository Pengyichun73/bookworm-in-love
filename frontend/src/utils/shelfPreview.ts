import { albumsService } from '../api';
import type { PlaylistItem } from '../stores/playlists';
import type { PreviewEntry } from '../stores/previewReel';
import type { ListeningAlbum } from '../data/catalog';
import { resolveMediaUrl } from './media';

async function shelfPage(item: PlaylistItem, page: number, signal: AbortSignal): Promise<{ entries: PreviewEntry[]; more: boolean }> {
  const album: ListeningAlbum = { id: item.albumId, title: item.kind === 'album' ? item.title : '所属专辑', creator: item.creator, cover: resolveMediaUrl(item.cover), description: '', category: '', count: 0, demo: item.albumId.startsWith('demo-') };
  if (album.demo) return { entries: [{ album, chapter: { id: item.id, title: item.title, duration: 0 } }], more: false };
  if (item.kind === 'track') {
    const detail = (await albumsService.getTrackDetail(Number(item.id), { signal })).data;
    return { entries: [{ album: { ...album, id: detail.albumId, title: detail.albumTitle, cover: detail.coverUrl || detail.albumCoverUrl || album.cover }, chapter: { id: detail.trackId, title: detail.trackTitle, duration: detail.mediaDuration || 0, locked: !detail.playable, accessLabel: detail.accessLabel, previewStartSec: detail.previewStartSec, previewEndSec: detail.previewEndSec, previewSource: detail.previewSource }, intro: detail.trackIntro || '' }], more: false };
  }
  const data = (await albumsService.getAlbumTrackList({ albumId: Number(item.albumId), page, limit: 20 }, signal)).data;
  return { more: page * 20 < Number(data.total), entries: data.records.map(track => ({ album, chapter: { id: track.trackId, title: track.trackTitle, duration: track.mediaDuration, locked: track.playable === undefined ? track.isShowPaidMark : !track.playable, previewStartSec: track.previewStartSec, previewEndSec: track.previewEndSec, previewSource: track.previewSource } })) };
}

export async function shelfEntries(item: PlaylistItem, signal: AbortSignal) {
  return (await shelfPage(item, 1, signal)).entries;
}

export function shelfReader(items: PlaylistItem[]) {
  const snapshot = [...items];
  const seen = new Set<string>();
  let index = 0;
  let page = 1;
  return async (signal: AbortSignal) => {
    while (index < snapshot.length) {
      const batch = await shelfPage(snapshot[index]!, page, signal);
      signal.throwIfAborted();
      if (batch.more) page++;
      else { index++; page = 1; }
      const entries = batch.entries.filter(({ chapter }) => {
        const key = String(chapter.id);
        if (chapter.locked || seen.has(key)) return false;
        seen.add(key);
        return true;
      });
      if (entries.length) return { entries, more: index < snapshot.length };
    }
    return { entries: [], more: false };
  };
}
