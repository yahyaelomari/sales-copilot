import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [App], providers: [provideRouter([])] }).compileComponents();
  });

  it('has a main landmark, a skip link and the affiliation note', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('main#content')).toBeTruthy();
    expect(page.querySelector('a.skip')?.getAttribute('href')).toBe('#content');
    expect(page.textContent).toContain('Not affiliated with any vendor');
  });
});
