import { TestBed } from '@angular/core/testing';
import { Answer, Api, Source, StreamHandlers } from '../core/api';
import { Ask } from './ask';

const SOURCE: Source = {
  id: 'S1', text: 'The app securely stores sensitive data.', collection: 'domain', source: 'OWASP MASVS', title: 'MASVS-STORAGE-1',
  section: null, itemId: 'MASVS-STORAGE-1', url: 'https://github.com/OWASP/masvs', page: null, pageEnd: null, score: 0.8, cited: true, foundBy: ['meaning'],
};

function setup(run: (h: StreamHandlers) => void | Promise<void>) {
  const calls: { question: string; collections: string[] }[] = [];
  const api = {
    ask: async (question: string, collections: string[], handlers: StreamHandlers) => {
      calls.push({ question, collections });
      await run(handlers);
    },
  };
  TestBed.configureTestingModule({ imports: [Ask], providers: [{ provide: Api, useValue: api }] });
  const fixture = TestBed.createComponent(Ask);
  return { fixture, calls, page: fixture.nativeElement as HTMLElement };
}

async function ask(fixture: ReturnType<typeof setup>['fixture'], page: HTMLElement, question: string) {
  const box = page.querySelector('textarea') as HTMLTextAreaElement;
  box.value = question;
  box.dispatchEvent(new Event('input'));
  await fixture.whenStable();
  (page.querySelector('button[type=submit]') as HTMLButtonElement).click();
  await fixture.whenStable();
}

describe('Ask', () => {
  const verified: Answer = { status: 'VERIFIED', answer: 'Store it securely [S1].', sources: [SOURCE], problems: [] };

  it('does not allow an empty question', async () => {
    const { fixture, page } = setup(() => {});
    await fixture.whenStable();

    expect((page.querySelector('button[type=submit]') as HTMLButtonElement).disabled).toBe(true);
  });

  it('shows the answer, a citation button and the source', async () => {
    const { fixture, page, calls } = setup((h) => {
      h.sources([SOURCE]);
      h.delta('Store it ');
      h.done(verified);
    });
    await fixture.whenStable();

    await ask(fixture, page, 'How to store data?');

    expect(calls[0].question).toBe('How to store data?');
    expect(page.textContent).toContain('Store it securely');
    expect(page.querySelector('button.cite')?.getAttribute('aria-label')).toBe('Show source S1');
    expect(page.textContent).toContain('OWASP MASVS');
    expect(page.textContent).toContain('Every sentence cites');
  });

  it('sends the chosen collections', async () => {
    const { fixture, page, calls } = setup((h) => h.done(verified));
    await fixture.whenStable();

    (page.querySelector('input[type=checkbox]') as HTMLInputElement).click();
    await ask(fixture, page, 'q');

    expect(calls[0].collections).toEqual(['product']);
  });

  it('warns clearly on an unverified answer and lists the problems', async () => {
    const { fixture, page } = setup((h) => h.done({ status: 'UNVERIFIED', answer: 'Claim [S9].', sources: [SOURCE], problems: ['Cites a source that was never sent: S9'] }));
    await fixture.whenStable();

    await ask(fixture, page, 'q');

    expect(page.querySelector('.status.bad')?.textContent).toContain('Do not trust');
    expect(page.textContent).toContain('never sent: S9');
  });

  it('never renders answer or source text as HTML', async () => {
    const hostile = '<img src=x onerror=alert(1)><b>bold</b>';
    const { fixture, page } = setup((h) => h.done({ status: 'VERIFIED', answer: hostile + ' [S1]', sources: [{ ...SOURCE, text: hostile }], problems: [] }));
    await fixture.whenStable();

    await ask(fixture, page, 'q');

    expect(page.querySelector('img')).toBeNull();
    expect(page.querySelector('.answer b')).toBeNull();
    expect(page.textContent).toContain('<img src=x');
  });

  it('never makes an unsafe stored link clickable', async () => {
    const { fixture, page } = setup((h) => h.done({ ...verified, sources: [{ ...SOURCE, url: 'javascript:alert(1)' }] }));
    await fixture.whenStable();

    await ask(fixture, page, 'q');

    expect(page.querySelector('a[href^="javascript"]')).toBeNull();
  });

  it('says so when the backend cannot be reached', async () => {
    const { fixture, page } = setup(() => {
      throw new Error('The server answered 500');
    });
    await fixture.whenStable();

    await ask(fixture, page, 'q');

    expect(page.querySelector('[role=alert]')?.textContent).toContain('Is the backend running');
  });
});
