import type { ListeningAlbum, ListeningChapter } from '../data/catalog';

export interface PlaybackQueueEntry {
  entryId: string;
  chapter: ListeningChapter;
  album?: ListeningAlbum;
  origin: 'selection' | 'page' | 'manual';
  page?: number;
}
