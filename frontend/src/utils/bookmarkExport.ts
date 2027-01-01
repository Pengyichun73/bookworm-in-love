import type { ListeningBookmark } from '../stores/bookmarks';
import { formatTime } from './storage';

export interface BookmarkTitleLookup {
  albumTitles?: Record<string, string>;
  trackTitles?: Record<string, string>;
}

export function buildBookmarksMarkdown(
  records: readonly ListeningBookmark[],
  lookup: BookmarkTitleLookup = {},
): string {
  const sorted = [...records].sort(
    (a, b) =>
      String(a.albumId).localeCompare(String(b.albumId), 'zh-CN', { numeric: true })
      || String(a.trackId).localeCompare(String(b.trackId), 'zh-CN', { numeric: true })
      || a.positionSeconds - b.positionSeconds
      || a.createdAt - b.createdAt,
  );

  const lines: string[] = [
    '# 恋上听书 · 听书笔记与书签',
    '',
    `> 导出时间：${new Date().toLocaleString('zh-CN', { hour12: false })} · 共 ${sorted.length} 条`,
    '',
  ];

  const byAlbum = new Map<string, Map<string, ListeningBookmark[]>>();
  for (const item of sorted) {
    const albumKey = String(item.albumId);
    const trackKey = String(item.trackId);
    let tracks = byAlbum.get(albumKey);
    if (!tracks) {
      tracks = new Map();
      byAlbum.set(albumKey, tracks);
    }
    const list = tracks.get(trackKey) || [];
    list.push(item);
    tracks.set(trackKey, list);
  }

  for (const [albumKey, tracks] of byAlbum) {
    const albumTitle = lookup.albumTitles?.[albumKey] || `专辑 #${albumKey}`;
    lines.push(`## ${albumTitle}`, '');
    for (const [trackKey, list] of tracks) {
      const trackTitle = lookup.trackTitles?.[trackKey] || `声音 #${trackKey}`;
      lines.push(`### ${trackTitle}`, '');
      for (const item of list) {
        const stamp = `[${formatTime(item.positionSeconds)}]`;
        const note = item.note.trim();
        if (!note) {
          lines.push(`- **${stamp}** （仅时间书签）`);
        } else if (note.includes('\n')) {
          const [first, ...rest] = note.split('\n');
          lines.push(`- **${stamp}** ${first}`);
          for (const extra of rest) lines.push(`  ${extra}`);
        } else {
          lines.push(`- **${stamp}** ${note}`);
        }
      }
      lines.push('');
    }
  }

  return lines.join('\n').trimEnd() + '\n';
}

export function downloadTextFile(content: string, filename: string, mime = 'text/markdown;charset=utf-8'): boolean {
  let url = '';
  try {
    url = URL.createObjectURL(new Blob([content], { type: mime }));
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = filename;
    document.body.appendChild(anchor);
    try {
      anchor.click();
    } finally {
      anchor.remove();
    }
    return true;
  } catch {
    return false;
  } finally {
    if (url) window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}
