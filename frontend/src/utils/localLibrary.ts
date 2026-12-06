import type { ListeningAlbum } from '../data/catalog';
import type { ListeningHistory } from '../stores/library';

export type LocalLibraryKind = 'saved' | 'history';
export interface LocalLibrarySelection { key: string; fingerprint: string }
export interface LocalLibraryChoice extends LocalLibrarySelection { title: string }

function validId(value: unknown) {
  return typeof value === 'number' ? Number.isSafeInteger(value) && value > 0 : typeof value === 'string' && value.trim().length > 0;
}
function validAlbum(value: unknown): value is ListeningAlbum {
  if (!value || typeof value !== 'object') return false;
  const item = value as Record<string, unknown>;
  return validId(item.id) && ['title', 'creator', 'category', 'cover', 'description'].every(field => typeof item[field] === 'string')
    && typeof item.count === 'number' && Number.isFinite(item.count) && item.count >= 0 && typeof item.demo === 'boolean';
}
function validHistory(value: unknown): value is ListeningHistory {
  if (!value || typeof value !== 'object') return false;
  const item = value as Record<string, unknown>;
  const chapter = item.chapter as Record<string, unknown> | undefined;
  return validAlbum(item.album) && Boolean(chapter && validId(chapter.id) && typeof chapter.title === 'string'
    && typeof chapter.duration === 'number' && Number.isFinite(chapter.duration) && chapter.duration >= 0)
    && typeof item.position === 'number' && Number.isFinite(item.position) && item.position >= 0
    && typeof item.updatedAt === 'number' && Number.isSafeInteger(item.updatedAt) && item.updatedAt > 0;
}
export function localLibraryKey(kind: LocalLibraryKind, item: ListeningAlbum | ListeningHistory) {
  const album = kind === 'saved' ? item as ListeningAlbum : (item as ListeningHistory).album;
  return JSON.stringify([typeof album.id, album.id]);
}
export function localLibraryChoice(kind: LocalLibraryKind, item: ListeningAlbum | ListeningHistory): LocalLibraryChoice {
  return { key: localLibraryKey(kind, item), fingerprint: JSON.stringify(item), title: kind === 'saved' ? (item as ListeningAlbum).title : (item as ListeningHistory).chapter.title };
}
export function readLocalLibrary(kind: 'saved'): ListeningAlbum[];
export function readLocalLibrary(kind: 'history'): ListeningHistory[];
export function readLocalLibrary(kind: LocalLibraryKind): (ListeningAlbum | ListeningHistory)[];
export function readLocalLibrary(kind: LocalLibraryKind): (ListeningAlbum | ListeningHistory)[] {
  const raw = localStorage.getItem(`bookworm.${kind}`);
  if (raw === null) return [];
  const records: unknown = JSON.parse(raw);
  if (!Array.isArray(records) || !records.every(kind === 'saved' ? validAlbum : validHistory)
    || new Set(records.map(item => localLibraryKey(kind, item))).size !== records.length) throw new Error('本地记录格式不可用');
  return records;
}
function albumSummary(album: ListeningAlbum) {
  return { id: album.id, title: album.title, creator: album.creator, category: album.category, count: album.count, demo: album.demo };
}
export function downloadLocalLibrary(kind: LocalLibraryKind, collection: string, records: readonly (ListeningAlbum | ListeningHistory)[]) {
  if (!records.length) return false;
  let url = '';
  try {
    const items = kind === 'saved' ? (records as ListeningAlbum[]).map(albumSummary) : (records as ListeningHistory[]).map(item => ({
      album: albumSummary(item.album), chapter: { id: item.chapter.id, title: item.chapter.title, duration: item.chapter.duration }, position: item.position, updatedAt: item.updatedAt,
    }));
    url = URL.createObjectURL(new Blob([JSON.stringify({ schemaVersion: 1, exportedAt: new Date().toISOString(), scope: 'browser-shared-local', kind, collection, items }, null, 2)], { type: 'application/json' }));
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = `bookworm-local-${kind}-${new Date().toISOString().slice(0, 10)}.json`;
    document.body.appendChild(anchor);
    try { anchor.click(); } finally { anchor.remove(); }
    return true;
  } catch { return false; }
  finally { if (url) window.setTimeout(() => URL.revokeObjectURL(url), 1000); }
}
