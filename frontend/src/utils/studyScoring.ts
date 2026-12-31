import type { Counts } from '../api/study';

// 与 StudyScoring v1 同步。只对宽度变体做兼容归一，保留其他符号和组合字符。
function normalize(text: string) {
  return Array.from(text.replace(/[\uFF01-\uFFEF]+/gu, part => part.normalize('NFKC'))
    .replace(/[A-Z]/g, letter => letter.toLowerCase()).replace(/[\p{White_Space}\p{P}]/gu, ''));
}
export interface Comparison { counts: Counts; differences: string[]; accuracy: number }
export function compare(reference: string, input: string, answerRevealed: boolean): Comparison {
  const a = normalize(reference), b = normalize(input);
  if (!a.length || !b.length) throw new Error('原文和答案都需要可计分的文字。');
  // 保存方向供界面回溯。长输入不创建无界的二维对象数组。
  if (a.length * b.length > 16000000) throw new Error('内容过长，无法在本机对照，请仅输入当前句。');
  const path = new Uint8Array(a.length * b.length);
  const row = Uint32Array.from({ length: b.length + 1 }, (_, i) => i);
  for (let i = 1; i <= a.length; i++) {
    let previous = row[0];
    row[0] = i;
    for (let j = 1; j <= b.length; j++) {
      const sub = previous + Number(a[i - 1] !== b[j - 1]);
      previous = row[j];
      const del = row[j] + 1, ins = row[j - 1] + 1;
      const cost = Math.min(sub, del, ins);
      row[j] = cost;
      path[(i - 1) * b.length + j - 1] = cost === sub ? 0 : cost === del ? 1 : 2;
    }
  }
  const counts: Counts = { scoringVersion: 1, referenceLength: a.length, substitutions: 0, deletions: 0, insertions: 0, answerRevealed };
  const differences: string[] = [];
  let i = a.length, j = b.length;
  while (i || j) {
    const step = !i ? 2 : !j ? 1 : path[(i - 1) * b.length + j - 1];
    if (step === 1) { counts.deletions++; differences.push('漏写「' + a[--i] + '」'); }
    else if (step === 2) { counts.insertions++; differences.push('多写「' + b[--j] + '」'); }
    else if (a[--i] !== b[--j]) { counts.substitutions++; differences.push('「' + b[j] + '」应为「' + a[i] + '」'); }
  }
  return { counts, differences: differences.reverse(), accuracy: Math.max(0, a.length - row[b.length]) * 100 / a.length };
}
