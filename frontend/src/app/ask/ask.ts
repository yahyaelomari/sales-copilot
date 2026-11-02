import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { form, FormField, maxLength, required } from '@angular/forms/signals';
import { Answer, Api, Source } from '../core/api';
import { AnswerText } from '../core/answer-text';
import { SourceList } from '../core/source-list';

const COLLECTIONS = [
  { key: 'product', label: 'Ostorlab public pages' },
  { key: 'domain', label: 'OWASP and CWE' },
  { key: 'compliance', label: 'PCI DSS, laws, GDPR' },
  { key: 'competitors', label: 'Competitors' },
  { key: 'customers', label: 'Industry notes' },
  { key: 'playbook', label: 'Sales books' },
  { key: 'reference', label: 'Older reference books' },
];

const STATUS_TEXT: Record<Answer['status'], string> = {
  VERIFIED: 'Every sentence cites a passage that was really sent. Still read the source before you quote it.',
  UNVERIFIED: 'Do not trust this answer yet: a citation is missing or does not exist.',
  NOT_FOUND: 'The sources do not answer this. That is a valid result.',
  MODEL_UNAVAILABLE: 'The model could not be reached. The sources below are still valid.',
};

@Component({
  selector: 'app-ask',
  imports: [AnswerText, FormField, SourceList],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="columns">
      <section class="main" aria-labelledby="ask-title">
        <h1 id="ask-title">Ask the knowledge base</h1>

        <form (submit)="send($event)">
          <label for="question">Your question</label>
          <textarea id="question" rows="3" [formField]="questionForm.question"></textarea>

          <fieldset>
            <legend>Search in (none selected means everything)</legend>
            @for (collection of collections; track collection.key) {
              <label class="check">
                <input
                  type="checkbox"
                  [checked]="selectedCollections().includes(collection.key)"
                  (change)="toggle(collection.key)"
                />
                {{ collection.label }}
              </label>
            }
          </fieldset>

          <div class="actions">
            <button type="submit" class="primary" [disabled]="busy() || questionForm().invalid()">Ask</button>
            @if (busy()) {
              <button type="button" (click)="stop()">Stop</button>
            }
          </div>
        </form>

        <div class="answer" aria-live="polite" aria-atomic="false">
          @if (error(); as message) {
            <p class="status bad" role="alert">{{ message }}</p>
          }
          @if (busy() && !text()) {
            <p class="muted">{{ sources().length ? 'Sources found. Writing the answer.' : 'Searching.' }}</p>
          }
          @if (status(); as current) {
            <p class="status" [class.good]="current === 'VERIFIED'" [class.bad]="current === 'UNVERIFIED'">{{ statusText() }}</p>
          }
          @if (text(); as answer) {
            <app-answer-text class="text" [text]="answer" (selected)="selectedSource.set($event)" />
          }
          @if (problems().length > 0) {
            <details>
              <summary>What the citation check found ({{ problems().length }})</summary>
              <ul>
                @for (problem of problems(); track $index) {
                  <li>{{ problem }}</li>
                }
              </ul>
            </details>
          }
        </div>
      </section>

      <aside aria-label="Sources">
        <app-source-list [sources]="sources()" [selected]="selectedSource()" />
      </aside>
    </div>
  `,
  styleUrl: './ask.css',
})
export class Ask {
  private readonly api = inject(Api);

  protected readonly collections = COLLECTIONS;
  private readonly model = signal({ question: '' });
  protected readonly questionForm = form(this.model, (path) => {
    required(path.question);
    maxLength(path.question, 4000);
  });

  protected readonly selectedCollections = signal<string[]>([]);
  protected readonly busy = signal(false);
  protected readonly text = signal('');
  protected readonly sources = signal<Source[]>([]);
  protected readonly status = signal<Answer['status'] | null>(null);
  protected readonly problems = signal<string[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly selectedSource = signal<string | null>(null);
  protected readonly statusText = computed(() => {
    const status = this.status();
    return status ? STATUS_TEXT[status] : '';
  });

  private controller: AbortController | null = null;

  protected toggle(key: string): void {
    this.selectedCollections.update((current) =>
      current.includes(key) ? current.filter((k) => k !== key) : [...current, key],
    );
  }

  protected async send(event: Event): Promise<void> {
    event.preventDefault();
    const question = this.model().question.trim();
    if (!question || this.busy()) {
      return;
    }
    this.reset();
    this.busy.set(true);
    this.controller = new AbortController();
    try {
      await this.api.ask(
        question,
        this.selectedCollections(),
        {
          sources: (sources) => this.sources.set(sources),
          delta: (piece) => this.text.update((current) => current + piece),
          done: (answer) => {
            this.text.set(answer.answer ?? '');
            this.sources.set(answer.sources);
            this.status.set(answer.status);
            this.problems.set(answer.problems);
          },
        },
        this.controller.signal,
      );
    } catch (failure) {
      if ((failure as Error).name !== 'AbortError') {
        this.error.set(`Could not get an answer. Is the backend running? ${(failure as Error).message}`);
      }
    } finally {
      this.busy.set(false);
    }
  }

  protected stop(): void {
    this.controller?.abort();
  }

  private reset(): void {
    this.text.set('');
    this.sources.set([]);
    this.status.set(null);
    this.problems.set([]);
    this.error.set(null);
    this.selectedSource.set(null);
  }
}
