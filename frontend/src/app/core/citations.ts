export type Segment = { text: string } | { cite: string };

/** Cuts an answer into text and citations, so each citation can be a real button. */
export function segments(answer: string): Segment[] {
  const parts: Segment[] = [];
  const pattern = /\[(S\d+(?:\s*,\s*S\d+)*)\]/g;
  let cursor = 0;
  for (const match of answer.matchAll(pattern)) {
    if (match.index > cursor) {
      parts.push({ text: answer.slice(cursor, match.index) });
    }
    for (const id of match[1].split(',')) {
      parts.push({ cite: id.trim() });
    }
    cursor = match.index + match[0].length;
  }
  if (cursor < answer.length) {
    parts.push({ text: answer.slice(cursor) });
  }
  return parts;
}

/** Only web links open: a stored URL is untrusted, and a javascript: link must never run. */
export function safeUrl(url: string | null): string | null {
  return url && /^https?:\/\//i.test(url) ? url : null;
}

export function pageLabel(page: number | null, pageEnd: number | null): string | null {
  if (page === null) {
    return null;
  }
  return pageEnd !== null && pageEnd !== page ? `PDF pages ${page} to ${pageEnd}` : `PDF page ${page}`;
}
