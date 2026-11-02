// Real browser, real backend, real model. Usage: BASE=http://127.0.0.1:4200 SHOTS=/tmp node e2e/ask.e2e.mjs
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import puppeteer from 'puppeteer-core';

const require = createRequire(import.meta.url);
const axeSource = readFileSync(require.resolve('axe-core/axe.min.js'), 'utf8');
const BASE = process.env.BASE ?? 'http://127.0.0.1:4200';
const SHOTS = process.env.SHOTS ?? '.';

let failed = 0;
const check = (name, ok, detail = '') => {
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? `: ${detail}` : ''}`);
  if (!ok) failed++;
};
const axe = async (page, label) => {
  await page.evaluate(axeSource);
  const result = await page.evaluate(() => globalThis.axe.run(document, { runOnly: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] }));
  check(`axe WCAG AA, ${label}`, result.violations.length === 0, result.violations.map((v) => `${v.id} (${v.nodes.length})`).join(', '));
};
const ask = async (page, question) => {
  await page.click('#question');
  await page.keyboard.down('Control');
  await page.keyboard.press('KeyA');
  await page.keyboard.up('Control');
  await page.keyboard.press('Backspace');
  await page.type('#question', question);
  await page.click('button[type=submit]');
};

const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: true, args: ['--no-sandbox'] });
try {
  const page = await browser.newPage();
  await page.setViewport({ width: 1280, height: 900 });
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));

  await page.goto(BASE, { waitUntil: 'networkidle0' });
  check('page title', (await page.title()).includes('Ask'));
  await axe(page, 'empty page');

  const started = Date.now();
  await ask(page, 'What does MASVS-STORAGE-1 require?');
  await page.waitForFunction(() => document.querySelectorAll('app-source-list li').length > 0, { timeout: 15000 });
  const sourcesAfter = Date.now() - started;
  check('sources appear before the answer finishes', sourcesAfter < 6000, `${sourcesAfter} ms`);
  await page.waitForFunction(() => /Every sentence cites|Do not trust|do not answer/.test(document.querySelector('.answer').textContent), { timeout: 90000 });
  const text = await page.$eval('.answer', (e) => e.textContent);
  check('the answer is verified', text.includes('Every sentence cites'), text.slice(0, 90));
  await page.screenshot({ path: `${SHOTS}/ask-answer.png` });
  await axe(page, 'with an answer');

  await page.click('button.cite');
  await page.waitForFunction(() => document.activeElement?.id?.startsWith('source-'), { timeout: 3000 });
  const opened = await page.$eval('app-source-list li.selected details', (d) => d.open);
  check('a citation opens and focuses its source', opened);
  await page.screenshot({ path: `${SHOTS}/ask-source.png` });

  await ask(page, 'What is the capital of France?');
  await page.waitForFunction(() => document.querySelector('.answer').textContent.includes('Not found in the sources'), { timeout: 60000 });
  check('an off-topic question is refused', true);

  await page.click('input[type=checkbox]');
  await ask(page, 'Does the product integrate with Jenkins?');
  await page.waitForFunction(() => document.querySelectorAll('app-source-list li').length > 0, { timeout: 15000 });
  await page.waitForFunction(() => !document.querySelector('button[type=submit]').disabled, { timeout: 90000 });
  const names = await page.$$eval('app-source-list .name', (all) => all.map((n) => n.textContent));
  check('the collection filter limits the sources', names.every((n) => n.startsWith('Ostorlab')), [...new Set(names)].join(', '));

  await page.setViewport({ width: 420, height: 800 });
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
  check('no sideways scroll on a narrow screen', !overflow);
  await page.setViewport({ width: 1280, height: 900 });

  check('no page errors', errors.length === 0, errors.join(' | '));
} finally {
  await browser.close();
}
process.exit(failed ? 1 : 0);
