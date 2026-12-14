export interface HighlightPart { text: string; highlighted: boolean }

export function searchHighlight(title: string, highlight?: string | null): HighlightPart[] {
  if (!highlight) return [{ text: title, highlighted: false }];
  const parts: HighlightPart[] = [];
  const tags = /<font style=['"]color:red['"]>|<mark>|<\/font>|<\/mark>/gi;
  let offset = 0;
  let highlighted = false;
  for (const match of highlight.matchAll(tags)) {
    const text = highlight.slice(offset, match.index);
    if (text) parts.push({ text, highlighted });
    const closing = match[0].startsWith('</');
    if (closing !== highlighted) return [{ text: title, highlighted: false }];
    highlighted = !closing;
    offset = match.index! + match[0].length;
  }
  if (highlighted) return [{ text: title, highlighted: false }];
  if (offset < highlight.length) parts.push({ text: highlight.slice(offset), highlighted: false });
  return parts.map(part => part.text).join('') === title ? parts : [{ text: title, highlighted: false }];
}
