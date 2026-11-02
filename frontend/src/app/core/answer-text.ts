import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { segments } from './citations';

/** Answer text with its citations as buttons. Text stays text: nothing is ever rendered as HTML. */
@Component({
  selector: 'app-answer-text',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (part of parts(); track $index) {
      @if ('cite' in part) {
        <button type="button" class="cite" (click)="selected.emit(part.cite)" [attr.aria-label]="'Show source ' + part.cite">
          {{ part.cite }}
        </button>
      } @else {
        <span>{{ part.text }}</span>
      }
    }
  `,
  styles: `
    :host {
      white-space: pre-wrap;
    }
    .cite {
      font: inherit;
      font-size: 0.8em;
      padding: 0 0.3em;
      margin: 0 0.1em;
      border: 1px solid var(--accent);
      border-radius: 4px;
      background: var(--accent-soft);
      color: var(--accent-strong);
      cursor: pointer;
    }
  `,
})
export class AnswerText {
  readonly text = input.required<string>();
  readonly selected = output<string>();
  protected readonly parts = computed(() => segments(this.text()));
}
