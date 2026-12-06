import type { ListeningChapter } from '../data/catalog';

export interface PlaybackQueueEntry {
  entryId: string;
  chapter: ListeningChapter;
  origin: 'selection' | 'page' | 'manual';
  page?: number;
}
