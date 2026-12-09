import type { MediaCard, MediaPatch } from './interfaces';

function record(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function identity(value: Record<string, unknown>): value is Record<string, unknown> & Pick<MediaPatch, 'kind' | 'id'> {
  return (value.kind === 'album' || value.kind === 'track')
    && typeof value.id === 'number' && Number.isSafeInteger(value.id) && value.id > 0;
}

export function safeMediaCoverUrl(value: unknown): string | null {
  if (typeof value !== 'string' || value.length > 2048) return null;
  if (/^\/media\/tingshu\/(?:[\w-]+\/)*[\w-]+\.(?:png|jpe?g|gif|webp)$/i.test(value)) return value;
  try {
    const url = new URL(value);
    return url.origin === 'https://imagev2.xmcdn.com' && !url.username && !url.password && !url.search && !url.hash ? url.href : null;
  } catch { return null; }
}

export function readPatches(input: unknown): MediaPatch[] {
  if (!Array.isArray(input)) return [];
  const patches: MediaPatch[] = [];
  for (const value of input.slice(0, 50)) {
    if (!record(value) || !identity(value) || !['ready', 'fallback'].includes(String(value.coverStatus))) continue;
    const url = value.coverStatus === 'ready' ? safeMediaCoverUrl(value.coverUrl) : null;
    patches.push({ kind: value.kind, id: value.id, coverUrl: url, coverStatus: url ? 'ready' : 'fallback' });
  }
  return patches;
}

export function readCards(input: unknown, pending = false): MediaCard[] {
  if (!Array.isArray(input)) return [];
  const cards: MediaCard[] = [];
  const seen = new Set<string>();
  for (const value of input.slice(0, 50)) {
    if (!record(value) || !identity(value) || typeof value.title !== 'string' || !value.title.trim()) continue;
    const path = `/${value.kind}/${value.id}`;
    if (value.path !== path || seen.has(path)) continue;
    seen.add(path);
    const url = value.coverStatus !== 'fallback' ? safeMediaCoverUrl(value.coverUrl) : null;
    cards.push({ kind: value.kind, id: value.id, path, title: value.title,
      creator: typeof value.creator === 'string' ? value.creator : null,
      meta: typeof value.meta === 'string' ? value.meta : null, coverUrl: url,
      coverStatus: url ? 'ready' : pending && value.coverStatus === 'loading' ? 'loading' : 'fallback' });
  }
  return cards;
}

export function patchCards(cards: MediaCard[], patches: MediaPatch[]): MediaCard[] {
  const byIdentity = new Map(patches.map(patch => [`${patch.kind}:${patch.id}`, patch]));
  for (const card of cards) {
    const patch = byIdentity.get(`${card.kind}:${card.id}`);
    if (patch) { card.coverUrl = patch.coverUrl; card.coverStatus = patch.coverStatus; }
  }
  return cards;
}
