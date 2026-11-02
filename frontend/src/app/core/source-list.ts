import { ChangeDetectionStrategy, Component, computed, effect, ElementRef, inject, input } from '@angular/core';
import { Source } from './api';
import { pageLabel, safeUrl } from './citations';

@Component({
  selector: 'app-source-list',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Sources</h2>
    @if (sources().length === 0) {
      <p class="muted">Sources appear here as soon as a question is asked.</p>
    } @else {
      <p class="muted">{{ citedCount() }} of {{ sources().length }} were cited. Open them and check before you quote anything.</p>
    }
    <ol>
      @for (source of sources(); track source.id) {
        <li [id]="'source-' + source.id" tabindex="-1" [class.selected]="source.id === selected()">
          <details [open]="source.id === selected()">
            <summary>
              <span class="id">{{ source.id }}</span>
              <span class="name">{{ source.source }}</span>
              @if (source.cited) {
                <span class="tag">cited</span>
              }
              <span class="where">{{ where(source) }}</span>
            </summary>
            <p class="text">{{ source.text }}</p>
            <p class="meta">
              @if (link(source); as url) {
                <a [href]="url" target="_blank" rel="noopener noreferrer">Open the original</a>
              }
              <span>Similarity {{ source.score.toFixed(2) }}</span>
              @if (source.foundBy.length > 0) {
                <span>Found by {{ source.foundBy.join(', ') }}</span>
              }
            </p>
          </details>
        </li>
      }
    </ol>
  `,
  styles: `
    h2 {
      font-size: 1.05rem;
      margin: 0 0 0.25rem;
    }
    ol {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      border: 1px solid var(--line);
      border-radius: 6px;
      margin-bottom: 0.5rem;
      background: var(--surface);
    }
    li.selected {
      border-color: var(--accent);
      box-shadow: 0 0 0 1px var(--accent);
    }
    summary {
      cursor: pointer;
      padding: 0.5rem 0.65rem;
    }
    .id {
      font-weight: 700;
      margin-right: 0.35rem;
    }
    .tag {
      font-size: 0.75rem;
      background: var(--good-soft);
      color: var(--good);
      padding: 0 0.35rem;
      border-radius: 4px;
      margin-left: 0.35rem;
    }
    .where {
      display: block;
      font-size: 0.85rem;
      color: var(--muted);
    }
    .text {
      white-space: pre-wrap;
      margin: 0;
      padding: 0 0.65rem;
      font-size: 0.9rem;
    }
    .meta {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem;
      font-size: 0.8rem;
      color: var(--muted);
      padding: 0.5rem 0.65rem;
      margin: 0;
    }
    .muted {
      color: var(--muted);
      font-size: 0.9rem;
      margin-top: 0;
    }
  `,
})
export class SourceList {
  readonly sources = input.required<Source[]>();
  readonly selected = input<string | null>(null);
  private readonly host = inject(ElementRef<HTMLElement>);

  protected readonly citedCount = computed(() => this.sources().filter((s) => s.cited).length);

  constructor() {
    // Move focus to the chosen source, so keyboard and screen reader users go there too.
    effect(() => {
      const id = this.selected();
      if (id) {
        queueMicrotask(() => {
          const item = this.host.nativeElement.querySelector(`#source-${id}`) as HTMLElement | null;
          item?.scrollIntoView({ block: 'nearest' });
          item?.focus();
        });
      }
    });
  }

  protected where(source: Source): string {
    return [source.section ?? source.title, pageLabel(source.page, source.pageEnd)].filter(Boolean).join(', ');
  }

  protected link(source: Source): string | null {
    return safeUrl(source.url);
  }
}
