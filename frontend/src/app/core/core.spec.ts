import { parseSse } from './api';
import { pageLabel, safeUrl, segments } from './citations';

describe('parseSse', () => {
  it('splits complete events and keeps the unfinished part', () => {
    const { events, rest } = parseSse('event:sources\ndata:[1]\n\nevent:delta\ndata:{"text":"a"}\n\nevent:do');

    expect(events).toEqual([
      { event: 'sources', data: '[1]' },
      { event: 'delta', data: '{"text":"a"}' },
    ]);
    expect(rest).toBe('event:do');
  });

  it('joins several data lines', () => {
    expect(parseSse('event:x\ndata:a\ndata:b\n\n').events[0].data).toBe('a\nb');
  });
});

describe('segments', () => {
  it('cuts text and citations apart', () => {
    expect(segments('Store it [S1]. Keys too [S2][S3].')).toEqual([
      { text: 'Store it ' },
      { cite: 'S1' },
      { text: '. Keys too ' },
      { cite: 'S2' },
      { cite: 'S3' },
      { text: '.' },
    ]);
  });

  it('splits a comma list and leaves normal brackets alone', () => {
    expect(segments('A [S1, S2] and [1]')).toEqual([{ text: 'A ' }, { cite: 'S1' }, { cite: 'S2' }, { text: ' and [1]' }]);
  });
});

describe('safeUrl', () => {
  it('only allows web links', () => {
    expect(safeUrl('https://x.org/a')).toBe('https://x.org/a');
    expect(safeUrl('javascript:alert(1)')).toBeNull();
    expect(safeUrl('data:text/html,x')).toBeNull();
    expect(safeUrl(null)).toBeNull();
  });
});

describe('pageLabel', () => {
  it('says PDF page, because printed numbers can differ', () => {
    expect(pageLabel(23, 23)).toBe('PDF page 23');
    expect(pageLabel(23, 24)).toBe('PDF pages 23 to 24');
    expect(pageLabel(null, null)).toBeNull();
  });
});
