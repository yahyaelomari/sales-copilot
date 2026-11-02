import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { form, FormField, maxLength, required } from '@angular/forms/signals';
import { Answer, Api, Source } from '../core/api';
import { AnswerText } from '../core/answer-text';
import { SourceList } from '../core/source-list';

interface Generated {
  status: 'VERIFIED' | 'UNVERIFIED' | 'NOT_FOUND' | 'MODEL_UNAVAILABLE';
  text: string | null;
  clean: string | null;
  sources: Source[];
  problems: string[];
}

interface QuestionnaireAnswer {
  question: string;
  answer: Answer;
}

const KINDS = {
  discovery: { label: 'Discovery questions', prompt: 'Describe the prospect', example: 'A Moroccan bank launching a mobile wallet' },
  objection: { label: 'Objection answer', prompt: 'What did the prospect say?', example: 'We already use NowSecure, why would we switch?' },
  email: { label: 'Customer email', prompt: 'Describe the situation', example: 'Follow up with a CISO after a first call about testing between yearly pentests' },
  questionnaire: { label: 'Security questionnaire', prompt: 'One question per line', example: 'Do you support on-premises deployment?\nDo you hold SOC 2?' },
} as const;

type Kind = keyof typeof KINDS;

export function questionLines(text: string): string[] {
  return text.split('\n').map((line) => line.trim()).filter(Boolean);
}

@Component({
  selector: 'app-drafts',
  imports: [AnswerText, FormField, SourceList],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="columns">
      <section aria-labelledby="drafts-title">
        <h1 id="drafts-title">Draft from the sources</h1>
        <p class="muted">These are drafts. Read each one, check the sources, and make it yours before you send it.</p>
        <form (submit)="generate($event)">
          <fieldset>
            <legend>What do you need?</legend>
            @for (entry of kindList; track entry.key) {
              <label class="check">
                <input type="radio" name="kind" [value]="entry.key" [checked]="kind() === entry.key" (change)="kind.set(entry.key)" />
                {{ entry.label }}
              </label>
            }
          </fieldset>
          <label class="field" for="input">{{ current().prompt }}</label>
          <textarea id="input" rows="4" [placeholder]="current().example" [formField]="draftForm.text"></textarea>
          <button type="submit" class="primary" [disabled]="busy() || draftForm().invalid()">Draft</button>
        </form>

        <div class="answer" aria-live="polite">
          @if (error(); as message) {
            <p class="status bad" role="alert">{{ message }}</p>
          }
          @if (busy()) {
            <p class="muted">Searching the sources and writing. This can take up to a minute.</p>
          }
          @if (generated(); as result) {
            <p class="status" [class.good]="result.status === 'VERIFIED'" [class.bad]="result.status === 'UNVERIFIED'">{{ statusText(result.status) }}</p>
            @if (result.text; as text) {
              <app-answer-text class="text" [text]="text" (selected)="selectedPlain.set($event)" />
            }
            @if (result.clean) {
              <p><button type="button" (click)="copy(result.clean!)">Copy without citations</button> <span role="status">{{ copied() ? 'Copied' : '' }}</span></p>
            }
            @if (result.problems.length > 0) {
              <details>
                <summary>What the check found ({{ result.problems.length }})</summary>
                <ul>
                  @for (problem of result.problems; track $index) {
                    <li>{{ problem }}</li>
                  }
                </ul>
              </details>
            }
          }
          @for (item of answers(); track $index) {
            <h2>{{ item.question }}</h2>
            <p class="status" [class.good]="item.answer.status === 'VERIFIED'" [class.bad]="item.answer.status === 'UNVERIFIED'">{{ statusText(item.answer.status) }}</p>
            <app-answer-text class="text" [text]="item.answer.answer ?? ''" (selected)="showQuestionSource(item.answer.sources, $event)" />
          }
        </div>
      </section>
      <aside aria-label="Sources">
        <app-source-list [sources]="shownSources()" [selected]="selectedPlain()" />
      </aside>
    </div>
  `,
  styleUrl: '../ask/ask.css',
  styles: `
    .field {
      display: block;
      font-weight: 600;
      margin-bottom: 0.25rem;
    }
    button.primary {
      margin-top: 0.5rem;
    }
    h2 {
      font-size: 1rem;
      margin: 1rem 0 0.25rem;
    }
  `,
})
export class Drafts {
  private readonly api = inject(Api);

  protected readonly kindList = (Object.keys(KINDS) as Kind[]).map((key) => ({ key, label: KINDS[key].label }));
  protected readonly kind = signal<Kind>('discovery');
  protected readonly current = computed(() => KINDS[this.kind()]);
  private readonly model = signal({ text: '' });
  protected readonly draftForm = form(this.model, (path) => {
    required(path.text);
    maxLength(path.text, 4000);
  });
  protected readonly busy = signal(false);
  protected readonly generated = signal<Generated | null>(null);
  protected readonly answers = signal<QuestionnaireAnswer[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly selectedPlain = signal<string | null>(null);
  protected readonly questionSources = signal<Source[]>([]);
  protected readonly copied = signal(false);

  protected readonly shownSources = computed(() => this.generated()?.sources ?? this.questionSources());

  protected statusText(status: string): string {
    switch (status) {
      case 'VERIFIED':
        return 'The citations check out. Read the sources before you send this.';
      case 'NOT_FOUND':
        return 'Not found in the sources. Check it yourself rather than guess: a questionnaire is a written promise.';
      case 'MODEL_UNAVAILABLE':
        return 'The model could not be reached.';
      default:
        return 'Do not trust this yet: a citation is missing or does not exist.';
    }
  }

  protected async generate(event: Event): Promise<void> {
    event.preventDefault();
    const text = this.model().text.trim();
    if (!text || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.generated.set(null);
    this.answers.set([]);
    this.error.set(null);
    this.selectedPlain.set(null);
    this.questionSources.set([]);
    this.copied.set(false);
    try {
      if (this.kind() === 'questionnaire') {
        this.answers.set(await this.api.post<QuestionnaireAnswer[]>('/api/generate/questionnaire', { questions: questionLines(text) }));
      } else {
        this.generated.set(await this.api.post<Generated>(`/api/generate/${this.kind()}`, { text }));
      }
    } catch (failure) {
      this.error.set(`Could not draft this. Is the backend running? ${(failure as Error).message}`);
    } finally {
      this.busy.set(false);
    }
  }

  protected showQuestionSource(sources: Source[], id: string): void {
    this.questionSources.set(sources);
    this.selectedPlain.set(id);
  }

  protected async copy(text: string): Promise<void> {
    await navigator.clipboard.writeText(text);
    this.copied.set(true);
  }
}
