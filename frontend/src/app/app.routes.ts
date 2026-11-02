import { Routes } from '@angular/router';
import { Ask } from './ask/ask';

export const routes: Routes = [
  { path: '', component: Ask, title: 'Ask | AppSec Presales Copilot' },
  { path: '**', redirectTo: '' },
];
