import type { TranscriptCue } from '../api/transcripts';

function clean(text: string) { return text.replace(/<[^>]*>/g, '').replace(/[\x00-\x09\x0B-\x1F\x7F-\x9F]/g, character => character === '\t' ? character : '').trim(); }

export function validateTranscript(cues: readonly TranscriptCue[], durationMs: number): string {
  if (!Number.isSafeInteger(durationMs) || durationMs <= 0) return '缺少有效的服务端音频时长，不能校验时间轴。';
  if (!cues.length || cues.length > 5000) return '字幕须包含 1～5000 个有效片段。';
  for (let index = 0; index < cues.length; index++) {
    const cue = cues[index]!;
    if (![cue.startMs, cue.endMs].every(Number.isSafeInteger) || cue.startMs < 0 || cue.endMs <= cue.startMs || cue.endMs > durationMs) return `第 ${index + 1} 条时间无效：须为整数毫秒，且 0 ≤ 开始 < 结束 ≤ 音频时长。`;
    if (typeof cue.text !== 'string' || !clean(cue.text) || clean(cue.text).length > 1000) return `第 ${index + 1} 条文字不能为空，清理标签后不能超过 1000 字。`;
  }
  return '';
}

export function timestampMs(value: string): number {
  const parts = value.replace(',', '.').split(':');
  const seconds = parts.at(-1)!.split('.');
  const minutes = Number(parts.at(-2));
  if (Number(seconds[0]) >= 60 || parts.length === 3 && minutes >= 60) throw new Error('字幕时间格式无效。');
  return (parts.length === 3 ? Number(parts[0]) * 3600000 : 0) + minutes * 60000 + Number(seconds[0]) * 1000 + Number((seconds[1] || '').padEnd(3, '0').slice(0, 3));
}

export function parseTranscript(raw: string, format: string, durationMs: number): TranscriptCue[] {
  if (!raw.trim() || raw.length > 500000 || raw.includes('\0')) throw new Error('字幕为空、超过 500000 字符或含空字符。');
  const text = raw.replace(/\uFEFF/g, '').replace(/\r\n?/g, '\n');
  let cues: TranscriptCue[] = [];
  if (format === 'lrc') {
    for (const line of text.split('\n')) {
      if (/\[offset:[^\]]+\]/i.test(line)) throw new Error('请先将 LRC offset 合并到逐句时间戳。');
      const matches = [...line.matchAll(/\[(\d{1,3}):(\d{2})(?:[.,](\d{1,3}))?\]/g)];
      const last = matches.at(-1);
      const words = clean(line.slice(last ? last.index! + last[0].length : 0));
      for (const match of matches) {
        if (Number(match[2]) >= 60) throw new Error('LRC 秒数无效。');
        if (words) cues.push({ startMs: Number(match[1]) * 60000 + Number(match[2]) * 1000 + Number((match[3] || '').padEnd(3, '0')), endMs: 0, text: words });
      }
      if (cues.length > 5000) throw new Error('字幕不能超过 5000 个片段。');
    }
    cues.sort((left, right) => left.startMs - right.startMs);
    let next = durationMs;
    for (let index = cues.length - 1; index >= 0; index--) {
      if (index + 1 < cues.length && cues[index + 1]!.startMs > cues[index]!.startMs) next = cues[index + 1]!.startMs;
      cues[index]!.endMs = next;
    }
  } else if (format === 'srt' || format === 'vtt') {
    const timing = /^(\d{1,3}:\d{2}:\d{2}[.,]\d{3}|\d{1,3}:\d{2}[.,]\d{3})[ \t]+-->[ \t]+(\d{1,3}:\d{2}:\d{2}[.,]\d{3}|\d{1,3}:\d{2}[.,]\d{3})(?:[ \t]+[^\n]*)?$/m;
    const blocks = text.split(/\n[ \t]*\n/);
    while (blocks.at(-1) === '') blocks.pop();
    for (const block of blocks) {
      const match = timing.exec(block);
      if (!match) {
        if (/^(WEBVTT|NOTE|STYLE|REGION)/s.test(block.trim())) continue;
        throw new Error('字幕时间轴格式无效。');
      }
      const words = clean(block.slice(match.index + match[0].length));
      if (words) cues.push({ startMs: timestampMs(match[1]!), endMs: timestampMs(match[2]!), text: words });
      if (cues.length > 5000) throw new Error('字幕不能超过 5000 个片段。');
    }
    cues.sort((left, right) => left.startMs - right.startMs);
  } else throw new Error('仅支持 UTF-8 LRC、SRT、VTT 字幕。');
  const error = validateTranscript(cues, durationMs);
  if (error) throw new Error(error);
  return cues;
}

export function formatSubtitleTime(ms: number): string {
  if (!Number.isSafeInteger(ms) || ms < 0) return '时间待修正';
  const seconds = Math.floor(ms / 1000);
  return `${String(Math.floor(seconds / 3600)).padStart(2, '0')}:${String(Math.floor(seconds / 60) % 60).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')},${String(ms % 1000).padStart(3, '0')}`;
}

export function transcriptFile(trackId: number, cues: readonly TranscriptCue[], durationMs: number): File {
  const error = validateTranscript(cues, durationMs);
  if (error) throw new Error(error);
  const normalized = cues.map(cue => ({ startMs: cue.startMs, endMs: cue.endMs, text: clean(cue.text) })).sort((left, right) => left.startMs - right.startMs);
  const raw = normalized.map((cue, index) => `${index + 1}\n${formatSubtitleTime(cue.startMs)} --> ${formatSubtitleTime(cue.endMs)}\n${cue.text}`).join('\n\n') + '\n';
  if (JSON.stringify(parseTranscript(raw, 'srt', durationMs)) !== JSON.stringify(normalized)) throw new Error('当前文字无法无损表示为 SRT，请检查字幕空行或时间轴标记。');
  const file = new File([raw], `track-${trackId}-subtitle-draft.srt`, { type: 'application/x-subrip' });
  if (file.size > 1024 * 1024) throw new Error('字幕文件不能超过 1 MB。');
  return file;
}
