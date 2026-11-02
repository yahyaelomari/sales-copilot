import { TestBed } from '@angular/core/testing';
import { Api } from '../core/api';
import { Explain, Explanation, FindingMapping, readFindings, Triage } from './explain';

const MAPPING: FindingMapping = {
  id: 'debuggable-app', finding: 'Debugging is enabled in the released app', masvs: 'MASVS-RESILIENCE-4', cwe: 'CWE-489', top10: ['M7'], pciDss: ['6.2.4'],
  law0908: null, gdpr: null, severity: 'Medium', businessImpact: 'x', fix: 'y',
};

function setup(respond: (path: string, body: unknown) => unknown) {
  const calls: { path: string; body: unknown }[] = [];
  const api = {
    post: async (path: string, body: unknown) => {
      calls.push({ path, body });
      return respond(path, body);
    },
  };
  TestBed.configureTestingModule({ imports: [Explain], providers: [{ provide: Api, useValue: api }] });
  const fixture = TestBed.createComponent(Explain);
  return { fixture, calls, page: fixture.nativeElement as HTMLElement };
}

async function explain(fixture: ReturnType<typeof setup>['fixture'], page: HTMLElement, finding: string) {
  const box = page.querySelector('#finding') as HTMLInputElement;
  box.value = finding;
  box.dispatchEvent(new Event('input'));
  await fixture.whenStable();
  (page.querySelector('form button[type=submit]') as HTMLButtonElement).click();
  await fixture.whenStable();
}

describe('Explain', () => {
  const verified: Explanation = {
    status: 'VERIFIED', mapping: MAPPING, developer: 'Turn debug off [S1].', ciso: 'Control failed [S2].', business: 'People can look inside [S1].', sources: [], problems: [],
  };

  it('shows the three voices and the chain from the table', async () => {
    const { fixture, page, calls } = setup(() => verified);
    await fixture.whenStable();

    await explain(fixture, page, 'Debug Enabled');

    expect(calls[0].path).toBe('/api/explain');
    const text = page.textContent ?? '';
    expect(text).toContain('For the developer');
    expect(text).toContain('For the CISO');
    expect(text).toContain('For the business owner');
    expect(text).toContain('MASVS-RESILIENCE-4');
    expect(text).toContain('table default, not a score for this app');
    expect(text).toContain('None in the table');
  });

  it('claims nothing for an unmapped finding', async () => {
    const { fixture, page } = setup(() => ({ ...verified, status: 'UNMAPPED', mapping: null, developer: null, ciso: null, business: null, problems: ['x'] }));
    await fixture.whenStable();

    await explain(fixture, page, 'Quantum sprocket');

    expect(page.textContent).toContain('no control or regulation is claimed');
    expect(page.textContent).not.toContain('For the CISO');
  });

  it('sorts a report and explains a chosen group with the scanner severity', async () => {
    const triage: Triage = { total: 2, mapped: 1, groups: [{ mapping: MAPPING, worstSeverity: 'High', titles: ['Debug Enabled For App'] }], unmapped: [{ title: 'StrandHogg', severity: 'High' }] };
    const { fixture, page, calls } = setup((path) => (path.endsWith('triage') ? triage : verified));
    await fixture.whenStable();

    const report = page.querySelector('#report') as HTMLTextAreaElement;
    report.value = JSON.stringify({ findings: [{ title: 'Debug Enabled For App', severity: 'High' }, { title: 'StrandHogg', severity: 'High' }] });
    report.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    (page.querySelector('.triage > button') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(page.textContent).toContain('2 findings: 1 map to the reviewed table, 1 do not');
    expect(page.textContent).toContain('High: StrandHogg');

    (page.querySelector('table button') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(calls[1].body).toEqual({ finding: 'Debug Enabled For App', severity: 'High' });
    expect(page.textContent).toContain('High, from the scanner');
  });

  it('reports bad JSON instead of breaking', async () => {
    const { fixture, page } = setup(() => verified);
    await fixture.whenStable();

    const report = page.querySelector('#report') as HTMLTextAreaElement;
    report.value = 'not json';
    report.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    (page.querySelector('.triage > button') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')?.textContent).toContain('Could not sort');
  });

  it('reads both report shapes', () => {
    expect(readFindings('[{"title":"A","severity":"High"}]')).toEqual([{ title: 'A', severity: 'High' }]);
    expect(readFindings('{"findings":[{"title":"B"},{"severity":"Low"}]}')).toEqual([{ title: 'B', severity: '' }]);
    expect(() => readFindings('{"x":1}')).toThrow();
  });
});
