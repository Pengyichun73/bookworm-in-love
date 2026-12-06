import type { TranscriptCue } from '../api/transcripts';
import { formatTime } from './storage';

export interface LyricsPosterSource {
  trackId: number;
  revisionId: number;
  title: string;
  albumTitle?: string;
  sourceName?: string;
  cover?: string;
}
export const posterCueLimit = 6;
export const posterCharacterLimit = 240;
export function posterSelectionError(cues: TranscriptCue[]) {
  if (!cues.length || cues.length > posterCueLimit) return `请选择 1～${posterCueLimit} 条字幕。`;
  if (cues.some(cue => typeof cue.text !== 'string' || !cue.text.trim() || !Number.isFinite(cue.startMs) || !Number.isFinite(cue.endMs) || cue.startMs < 0 || cue.endMs <= cue.startMs)) return '所选字幕的文本或时间格式不可用。';
  if (cues.reduce((count, cue) => count + Array.from(cue.text).length, 0) > posterCharacterLimit) return `所选片段超过 ${posterCharacterLimit} 字符，请减少条目；不会自动截断字幕。`;
  return '';
}
function ensureActive(signal: AbortSignal) { if (signal.aborted) throw new DOMException('已取消', 'AbortError'); }
function lines(context: CanvasRenderingContext2D, text: string, width: number) {
  const result: string[] = [];
  for (const paragraph of text.replace(/\r\n?/g, '\n').split('\n')) {
    let line = '';
    for (const character of Array.from(paragraph)) {
      if (line && context.measureText(line + character).width > width) { result.push(line); line = ''; }
      line += character;
    }
    result.push(line);
  }
  return result;
}
function metadataLines(context: CanvasRenderingContext2D, text: string, width: number, maximum: number) {
  const wrapped = lines(context, Array.from(text).slice(0, 240).join(''), width);
  const result = wrapped.slice(0, maximum);
  if (wrapped.length > maximum && result.length) {
    let tail = result[result.length - 1]!;
    while (tail && context.measureText(tail + '…').width > width) tail = Array.from(tail).slice(0, -1).join('');
    result[result.length - 1] = tail + '…';
  }
  return result;
}
function loadCover(cover: string, signal: AbortSignal): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    ensureActive(signal);
    const url = new URL(cover, location.href);
    if (!['http:', 'https:'].includes(url.protocol)) { reject(new Error('封面地址不可绘制')); return; }
    const image = new Image();
    image.crossOrigin = 'anonymous';
    image.referrerPolicy = 'no-referrer';
    const finish = (error?: Error) => {
      clearTimeout(timeout);
      signal.removeEventListener('abort', abort);
      image.onload = null;
      image.onerror = null;
      if (error) { image.removeAttribute('src'); reject(error); }
      else resolve(image);
    };
    const abort = () => finish(new DOMException('已取消', 'AbortError'));
    const timeout = setTimeout(() => finish(new Error('封面读取超时')), 6000);
    signal.addEventListener('abort', abort, { once: true });
    image.onload = () => image.naturalWidth && image.naturalHeight ? finish() : finish(new Error('封面尺寸无效'));
    image.onerror = () => finish(new Error('封面读取失败'));
    image.src = url.href;
  });
}
function render(source: LyricsPosterSource, cues: TranscriptCue[], image: HTMLImageElement | null) {
  const canvas = document.createElement('canvas');
  canvas.width = 1080;
  canvas.height = 1350;
  const context = canvas.getContext('2d');
  if (!context) throw new Error('当前浏览器无法绘制海报。');
  const font = 'system-ui, "Microsoft YaHei", sans-serif';
  context.fillStyle = '#171b19'; context.fillRect(0, 0, 1080, 1350);
  context.fillStyle = '#1ed760'; context.fillRect(80, 64, 54, 6);
  context.fillStyle = '#b3b3b3'; context.font = `24px ${font}`; context.fillText('恋上听书 · 字幕片段', 80, 115);
  const titleX = image ? 272 : 80;
  if (image) {
    const size = Math.min(image.naturalWidth, image.naturalHeight);
    context.drawImage(image, (image.naturalWidth - size) / 2, (image.naturalHeight - size) / 2, size, size, 80, 160, 148, 148);
  }
  context.fillStyle = '#ffffff'; context.font = `700 44px ${font}`;
  metadataLines(context, source.title, 1000 - titleX, 2).forEach((line, index) => context.fillText(line, titleX, 196 + index * 54));
  context.fillStyle = '#b3b3b3'; context.font = `24px ${font}`;
  metadataLines(context, source.albumTitle || '', 1000 - titleX, 1).forEach(line => context.fillText(line, titleX, 296));
  let fontSize = 56;
  let wrapped: string[][] = [];
  for (; fontSize >= 30; fontSize -= 2) {
    context.font = `700 ${fontSize}px ${font}`;
    wrapped = cues.map(cue => lines(context, cue.text, 920));
    if (wrapped.reduce((height, group) => height + group.length * fontSize * 1.45 + 20, 0) <= 780) break;
  }
  if (fontSize < 30) throw new Error('当前片段无法完整排入海报，请减少字幕条目；未截断原文。');
  context.fillStyle = '#ffffff';
  let top = 400;
  for (const group of wrapped) {
    for (const line of group) { context.fillText(line, 80, top); top += fontSize * 1.45; }
    top += 20;
  }
  context.strokeStyle = '#3a423d'; context.beginPath(); context.moveTo(80, 1200); context.lineTo(1000, 1200); context.stroke();
  context.fillStyle = '#b3b3b3'; context.font = `22px ${font}`;
  const start = Math.min(...cues.map(cue => cue.startMs));
  const end = Math.max(...cues.map(cue => cue.endMs));
  context.fillText(`手选 ${cues.length} 条 · 时间范围 ${formatTime(start / 1000)} — ${formatTime(end / 1000)}`, 80, 1244);
  metadataLines(context, source.sourceName ? `字幕来源：${source.sourceName}` : '仅使用所选字幕原文', 920, 1).forEach(line => context.fillText(line, 80, 1284));
  return canvas;
}
function blob(canvas: HTMLCanvasElement) {
  return new Promise<Blob>((resolve, reject) => {
    try { canvas.toBlob(value => value ? resolve(value) : reject(new Error('海报编码失败，请重试。')), 'image/png'); }
    catch (failure) { reject(failure); }
  });
}
export async function createLyricsPoster(source: LyricsPosterSource, cues: TranscriptCue[], includeCover: boolean, signal: AbortSignal) {
  const error = posterSelectionError(cues);
  if (error) throw new Error(error);
  ensureActive(signal);
  let image: HTMLImageElement | null = null;
  let warning = '';
  if (includeCover && source.cover) {
    try { image = await loadCover(source.cover, signal); }
    catch { ensureActive(signal); warning = '封面加载或跨域权限不可用，已生成无封面版。'; }
  }
  ensureActive(signal);
  let result: Blob;
  try { result = await blob(render(source, cues, image)); }
  catch (failure) {
    if (!image) throw failure;
    ensureActive(signal);
    image = null;
    warning = '封面无法安全导出，已用全新画布生成无封面版。';
    result = await blob(render(source, cues, null));
  }
  ensureActive(signal);
  return { blob: result, coverIncluded: Boolean(image), warning };
}
