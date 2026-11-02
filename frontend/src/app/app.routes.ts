import { Routes } from '@angular/router';
import { Ask } from './ask/ask';
import { Drafts } from './drafts/drafts';
import { Explain } from './explain/explain';

export const routes: Routes = [
  { path: '', component: Ask, title: 'Ask | AppSec Presales Copilot' },
  { path: 'explain', component: Explain, title: 'Explain a finding | AppSec Presales Copilot' },
  { path: 'drafts', component: Drafts, title: 'Drafts | AppSec Presales Copilot' },
  { path: '**', redirectTo: '' },
];
