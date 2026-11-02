import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { form, FormField, maxLength, required } from '@angular/forms/signals';
import { Api, Source } from '../core/api';
import { AnswerText } from '../core/answer-text';
import { SourceList } from '../core/source-list';

export interface FindingMapping {
  id: string;
  finding: string;
  masvs: string;
  cwe: string;
  top10: string[];
  pciDss: string[];
  law0908: string | null;
  gdpr: string | null;
  severity: string;
  businessImpact: string;
  fix: string;
}

export interface Explanation {
  status: 'VERIFIED' | 'UNVERIFIED' | 'UNMAPPED' | 'MODEL_UNAVAILABLE';
  mapping: FindingMapping | null;
  developer: string | null;
  ciso: string | null;
  business: string | null;
  sources: Source[];
  problems: string[];
}

export interface ScanFinding {
  title: string;
  severity: string;
}

export interface MappedGroup {
  mapping: FindingMapping;
  worstSeverity: string;
  titles: string[];
}

export interface Triage {
  total: number;
  mapped: number;
  groups: MappedGroup[];
  unmapped: ScanFinding[];
}

/** Accepts a plain list of findings, or an object with a "findings" list like the samples folder. */
export function readFindings(json: string): ScanFinding[] {
  const parsed = JSON.parse(json);
  const list = Array.isArray(parsed) ? parsed : parsed?.findings;
  if (!Array.isArray(list)) {
    throw new Error('Expected a list of findings');
  }
  return list.map((item) => ({ title: String(item.title ?? ''), severity: String(item.severity ?? '') })).filter((item) => item.title);
}

@Component({
  selector: 'app-explain',
  imports: [AnswerText, FormField, SourceList],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="columns">
      <section aria-labelledby="explain-title">
        <h1 id="explain-title">Explain a finding</h1>
        <form (submit)="explainForm($event)">
          <label for="finding">Finding, from a scan report</label>
          <input id="finding" [formField]="findingForm.finding" placeholder="For example: INSECURE_STORAGE, or Debug Enabled For App" />
          <label for="severity">Severity from the scanner (optional)</label>
          <select id="severity" [formField]="findingForm.severity">
            <option value="">Not given</option>
            <option>Critical</option>
            <option>High</option>
            <option>Medium</option>
            <option>Low</option>
          </select>
          <button type="submit" class="primary" [disabled]="busy() || findingForm().invalid()">Explain</button>
        </form>

        <details class="triage">
          <summary>Sort a whole scan report</summary>
          <label for="report">Paste the findings as JSON, a list of title and severity</label>
          <textarea id="report" rows="5" [formField]="findingForm.report"></textarea>
          <button type="button" (click)="sortReport()" [disabled]="!model().report.trim()">Sort</button>
          @if (triage(); as result) {
            <p>{{ result.total }} findings: {{ result.mapped }} map to the reviewed table, {{ result.unmapped.length }} do not.</p>
            <table>
              <caption>Mapped findings, worst first. Choose one to explain it.</caption>
              <thead>
                <tr><th scope="col">Severity</th><th scope="col">Finding</th><th scope="col">Times</th><th scope="col">Control</th><th scope="col">Action</th></tr>
              </thead>
              <tbody>
                @for (group of result.groups; track group.mapping.id) {
                  <tr>
                    <td>{{ group.worstSeverity }}</td>
                    <td>{{ group.mapping.finding }}</td>
                    <td>{{ group.titles.length }}</td>
                    <td>{{ group.mapping.masvs }}</td>
                    <td><button type="button" (click)="explainGroup(group)" [attr.aria-label]="'Explain ' + group.mapping.finding">Explain</button></td>
                  </tr>
                }
              </tbody>
            </table>
            @if (result.unmapped.length > 0) {
              <h2>Not in the table, so nothing is claimed about them</h2>
              <ul>
                @for (item of result.unmapped; track $index) {
                  <li>{{ item.severity }}: {{ item.title }}</li>
                }
              </ul>
            }
          }
        </details>

        <div aria-live="polite">
          @if (error(); as message) {
            <p class="status bad" role="alert">{{ message }}</p>
          }
          @if (busy()) {
            <p class="muted">Writing the three explanations. This takes about 10 seconds.</p>
          }
          @if (result(); as current) {
            @if (current.status === 'UNMAPPED') {
              <p class="status">This finding has no row in the reviewed table, so no control or regulation is claimed for it. You can still look it up on the Ask page.</p>
            } @else {
              <p class="status" [class.good]="current.status === 'VERIFIED'" [class.bad]="current.status !== 'VERIFIED'">{{ statusText() }}</p>
            }
            @if (current.mapping; as m) {
              <table class="chain">
                <caption>The chain, from the reviewed table</caption>
                <tbody>
                  <tr><th scope="row">Control</th><td>{{ m.masvs }}</td></tr>
                  <tr><th scope="row">Weakness</th><td>{{ m.cwe }}</td></tr>
                  <tr><th scope="row">OWASP Top 10</th><td>{{ m.top10.join(', ') }}</td></tr>
                  <tr><th scope="row">Severity</th><td>{{ severityUsed() }}</td></tr>
                  <tr><th scope="row">PCI DSS, if card data</th><td>{{ m.pciDss.join(', ') || 'None in the table' }}</td></tr>
                  <tr><th scope="row">Law 09-08, if personal data</th><td>{{ m.law0908 || 'None in the table' }}</td></tr>
                  <tr><th scope="row">GDPR, if EU personal data</th><td>{{ m.gdpr ? 'Article ' + m.gdpr : 'None in the table' }}</td></tr>
                </tbody>
              </table>
            }
            @for (voice of voices(); track voice.title) {
              <h2>{{ voice.title }}</h2>
              <app-answer-text class="voice" [text]="voice.text" (selected)="selectedSource.set($event)" />
            }
            @if (current.status !== 'UNMAPPED' && current.problems.length > 0) {
              <details>
                <summary>What the check found ({{ current.problems.length }})</summary>
                <ul>
                  @for (problem of current.problems; track $index) {
                    <li>{{ problem }}</li>
                  }
                </ul>
              </details>
            }
          }
        </div>
      </section>
      <aside aria-label="Sources">
        <app-source-list [sources]="result()?.sources ?? []" [selected]="selectedSource()" />
      </aside>
    </div>
  `,
  styleUrl: '../ask/ask.css',
  styles: `
    label {
      display: block;
      font-weight: 600;
      margin: 0.6rem 0 0.2rem;
    }
    input,
    select {
      width: 100%;
      box-sizing: border-box;
      font: inherit;
      padding: 0.45rem;
      border: 1px solid var(--line-strong);
      border-radius: 6px;
      margin-bottom: 0.5rem;
      background: var(--surface);
    }
    table {
      width: 100%;
      border-collapse: collapse;
      margin: 0.75rem 0;
      font-size: 0.92rem;
      background: var(--surface);
    }
    caption {
      text-align: left;
      font-weight: 600;
      padding-bottom: 0.25rem;
    }
    th,
    td {
      border: 1px solid var(--line);
      padding: 0.3rem 0.5rem;
      text-align: left;
      vertical-align: top;
    }
    h2 {
      font-size: 1.05rem;
      margin: 1rem 0 0.25rem;
    }
    .voice {
      display: block;
      line-height: 1.55;
    }
    .triage {
      margin: 0.75rem 0;
    }
  `,
})
export class Explain {
  private readonly api = inject(Api);

  protected readonly model = signal({ finding: '', severity: '', report: '' });
  protected readonly findingForm = form(this.model, (path) => {
    required(path.finding);
    maxLength(path.finding, 2000);
  });
  protected readonly busy = signal(false);
  protected readonly result = signal<Explanation | null>(null);
  protected readonly triage = signal<Triage | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly selectedSource = signal<string | null>(null);

  protected readonly voices = computed(() => {
    const r = this.result();
    if (!r) {
      return [];
    }
    return [
      { title: 'For the developer', text: r.developer },
      { title: 'For the CISO', text: r.ciso },
      { title: 'For the business owner', text: r.business },
    ].filter((voice): voice is { title: string; text: string } => !!voice.text);
  });

  protected readonly statusText = computed(() => {
    switch (this.result()?.status) {
      case 'VERIFIED':
        return 'Every sentence cites a passage that was really sent. Read the sources before you present this.';
      case 'MODEL_UNAVAILABLE':
        return 'The model could not be reached. The chain and the sources are still valid.';
      default:
        return 'Do not trust this yet: a citation or a section is missing.';
    }
  });

  protected readonly severityUsed = computed(() => {
    const given = this.usedSeverity();
    return given ? `${given}, from the scanner` : `${this.result()?.mapping?.severity}, table default, not a score for this app`;
  });

  private readonly usedSeverity = signal('');

  protected async explainForm(event: Event): Promise<void> {
    event.preventDefault();
    const { finding, severity } = this.model();
    await this.run(finding.trim(), severity);
  }

  protected async explainGroup(group: MappedGroup): Promise<void> {
    this.model.update((current) => ({ ...current, finding: group.titles[0], severity: group.worstSeverity }));
    await this.run(group.titles[0], group.worstSeverity);
  }

  protected async sortReport(): Promise<void> {
    this.error.set(null);
    try {
      this.triage.set(await this.api.post<Triage>('/api/explain/triage', readFindings(this.model().report)));
    } catch (failure) {
      this.triage.set(null);
      this.error.set(`Could not sort this report. ${(failure as Error).message}`);
    }
  }

  private async run(finding: string, severity: string): Promise<void> {
    if (!finding || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.result.set(null);
    this.error.set(null);
    this.selectedSource.set(null);
    this.usedSeverity.set(severity);
    try {
      this.result.set(await this.api.post<Explanation>('/api/explain', { finding, severity: severity || null }));
    } catch (failure) {
      this.error.set(`Could not explain this finding. Is the backend running? ${(failure as Error).message}`);
    } finally {
      this.busy.set(false);
    }
  }
}
