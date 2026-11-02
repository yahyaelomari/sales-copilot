import { TestBed } from '@angular/core/testing';
import { Api } from '../core/api';
import { Drafts, questionLines } from './drafts';

function setup(respond: (path: string, body: unknown) => unknown) {
  const calls: { path: string; body: unknown }[] = [];
  TestBed.configureTestingModule({
    imports: [Drafts],
    providers: [{ provide: Api, useValue: { post: async (path: string, body: unknown) => { calls.push({ path, body }); return respond(path, body); } } }],
  });
  const fixture = TestBed.createComponent(Drafts);
  return { fixture, calls, page: fixture.nativeElement as HTMLElement };
}

async function draft(fixture: ReturnType<typeof setup>['fixture'], page: HTMLElement, kindIndex: number, text: string) {
  (page.querySelectorAll('input[type=radio]')[kindIndex] as HTMLInputElement).click();
  await fixture.whenStable();
  const box = page.querySelector('#input') as HTMLTextAreaElement;
  box.value = text;
  box.dispatchEvent(new Event('input'));
  await fixture.whenStable();
  (page.querySelector('button[type=submit]') as HTMLButtonElement).click();
  await fixture.whenStable();
}

describe('Drafts', () => {
  it('sends each kind to its endpoint and offers a clean copy', async () => {
    const { fixture, page, calls } = setup(() => ({ status: 'VERIFIED', text: 'Subject: Hello\n\nIt scans apps [S1].', clean: 'Subject: Hello\n\nIt scans apps.', sources: [], problems: [] }));
    await fixture.whenStable();

    await draft(fixture, page, 2, 'After a first call');

    expect(calls[0].path).toBe('/api/generate/email');
    expect(page.textContent).toContain('Copy without citations');
    expect(page.textContent).toContain('It scans apps');
  });

  it('splits a questionnaire into one question per line and shows refusals', async () => {
    const { fixture, page, calls } = setup(() => [
      { question: 'Q1?', answer: { status: 'VERIFIED', answer: 'Yes [S1].', sources: [], problems: [] } },
      { question: 'Q2?', answer: { status: 'NOT_FOUND', answer: 'Not found in the sources.', sources: [], problems: [] } },
    ]);
    await fixture.whenStable();

    await draft(fixture, page, 3, 'Q1?\n\n  Q2?  ');

    expect(calls[0].body).toEqual({ questions: ['Q1?', 'Q2?'] });
    expect(page.textContent).toContain('a questionnaire is a written promise');
  });

  it('warns when the citations do not check out', async () => {
    const { fixture, page } = setup(() => ({ status: 'UNVERIFIED', text: 'Claim [S9].', clean: 'Claim.', sources: [], problems: ['never sent: S9'] }));
    await fixture.whenStable();

    await draft(fixture, page, 0, 'A bank');

    expect(page.querySelector('.status.bad')?.textContent).toContain('Do not trust');
  });

  it('ignores blank questionnaire lines', () => {
    expect(questionLines(' a \n\n b\n')).toEqual(['a', 'b']);
  });
});
