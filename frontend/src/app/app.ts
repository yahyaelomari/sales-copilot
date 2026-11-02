import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="skip" href="#content">Skip to content</a>
    <header>
      <span class="brand">AppSec Presales Copilot</span>
      <nav aria-label="Main">
        <a routerLink="/" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }" ariaCurrentWhenActive="page">Ask</a>
        <a routerLink="/explain" routerLinkActive="active" ariaCurrentWhenActive="page">Explain a finding</a>
        <a routerLink="/drafts" routerLinkActive="active" ariaCurrentWhenActive="page">Drafts</a>
      </nav>
      <span class="note">Built from public documentation. Not affiliated with any vendor.</span>
    </header>
    <main id="content" tabindex="-1"><router-outlet /></main>
  `,
  styles: `
    .skip {
      position: absolute;
      left: -999px;
    }
    .skip:focus {
      left: 0.5rem;
      top: 0.5rem;
      background: #fff;
      padding: 0.4rem;
    }
    header {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 1.25rem;
      padding: 0.6rem 1.25rem;
      background: var(--accent-strong);
      color: #fff;
    }
    .brand {
      font-weight: 700;
    }
    nav {
      display: flex;
      gap: 0.9rem;
    }
    nav a {
      color: #fff;
    }
    nav a.active {
      font-weight: 700;
    }
    .note {
      margin-left: auto;
      font-size: 0.8rem;
      color: #dbe5f0;
    }
    main {
      max-width: 1200px;
      margin: 0 auto;
      padding: 1.25rem;
    }
  `,
})
export class App {}
