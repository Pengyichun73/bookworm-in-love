import type { ContentVisualFields } from '../api/albums/interfaces';

export function contentVisual(value: ContentVisualFields): ContentVisualFields {
  return {
    themeColor: value.themeColor ?? null,
    stickyColor: value.stickyColor ?? null,
    canvasUrl: value.canvasUrl ?? null,
    canvasType: value.canvasType ?? 'none',
    canvasPosterUrl: value.canvasPosterUrl ?? null,
    canvasLoopMode: value.canvasLoopMode ?? null,
  };
}
