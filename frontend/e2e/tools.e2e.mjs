// Explainer and drafts: real browser, real backend, real model, real scan report.
// Usage: BASE=http://127.0.0.1:4200 SHOTS=/tmp node e2e/tools.e2e.mjs
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import puppeteer from 'puppeteer-core';

const require = createRequire(import.meta.url);
const axeSource = readFileSync(require.resolve('axe-core/axe.min.js'), 'utf8');
const BASE = process.env.BASE ?? 'http://127.0.0.1:4200';
const SHOTS = process.env.SHOTS ?? '.';
const report = readFileSync(new URL('../../samples/insecurebankv2-mobsf-findings.json', import.meta.url), 'utf8');

let failed = 0;
const check = (name, ok, detail = '') => {
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? `: ${detail}` : ''}`);
  if (!ok) failed++;
};
const axe = async (page, label) => {
  await page.evaluate(axeSource);
  const result = await page.evaluate(() => globalThis.axe.run(document, { runOnly: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] }));
  check(`axe WCAG AA, ${label}`, result.violations.length === 0, result.violations.map((v) => `${v.id} (${v.nodes.length}): ${v.nodes[0].target}`).join(', '));
};
const setValue = async (page, selector, value) => {
  await page.$eval(selector, (el, v) => {
    el.value = v;
    el.dispatchEvent(new Event('input', { bubbles: true }));
  }, value);
};

const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: true, args: ['--no-sandbox'] });
try {
  const page = await browser.newPage();
  await page.setViewport({ width: 1280, height: 1000 });
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));

  await page.goto(`${BASE}/explain`, { waitUntil: 'networkidle0' });
  check('explain page title', (await page.title()).includes('Explain'));
  await axe(page, 'empty explain page');

  await page.click('.triage summary');
  await setValue(page, '#report', report);
  await page.waitForFunction(() => !document.querySelector('.triage > button').disabled);
  await page.click('.triage > button');
  await page.waitForFunction(() => document.querySelector('.triage table'), { timeout: 10000 });
  const triage = await page.$eval('.triage', (e) => e.textContent);
  check('sorts the real scan: 16 findings, 11 mapped', triage.includes('16 findings: 11 map'), triage.slice(0, 80));
  check('unmapped findings stay visible', triage.includes('StrandHogg') && triage.includes('Janus'));
  await axe(page, 'triage table');

  await page.click('.triage table button');
  await page.waitForFunction(() => /For the business owner|Do not trust|could not be reached/.test(document.querySelector('section').textContent) && document.querySelector('.chain'), { timeout: 90000 });
  const explained = await page.$eval('section', (e) => e.textContent);
  check('three voices from a real finding', explained.includes('For the developer') && explained.includes('For the CISO') && explained.includes('For the business owner'));
  check('verified', explained.includes('Every sentence cites'));
  check('uses the scanner severity', explained.includes('High, from the scanner'));
  await page.screenshot({ path: `${SHOTS}/explain.png`, fullPage: true });
  await axe(page, 'an explanation');

  await page.click('button.cite');
  await page.waitForFunction(() => document.activeElement?.id?.startsWith('source-'), { timeout: 3000 });
  check('a citation in a voice focuses its source', true);

  await page.goto(`${BASE}/explain`, { waitUntil: 'networkidle0' });
  await setValue(page, '#finding', 'Quantum sprocket misalignment');
  await page.waitForFunction(() => !document.querySelector('form button[type=submit]').disabled);
  await page.click('form button[type=submit]');
  await page.waitForFunction(() => document.querySelector('section').textContent.includes('no control or regulation is claimed'), { timeout: 15000 });
  check('an unmapped finding claims nothing', true);

  await page.goto(`${BASE}/drafts`, { waitUntil: 'networkidle0' });
  await axe(page, 'empty drafts page');
  await setValue(page, '#input', 'A Moroccan bank launching a mobile wallet');
  await page.waitForFunction(() => !document.querySelector('button[type=submit]').disabled);
  await page.click('button[type=submit]');
  await page.waitForFunction(() => document.querySelector('.answer .status'), { timeout: 120000 });
  const discovery = await page.$eval('.answer', (e) => e.textContent);
  check('discovery questions are drafted', discovery.includes('?'), discovery.slice(0, 100).replace(/\s+/g, ' '));
  check('discovery does not lean on the off-topic books', !(await page.$$eval('app-source-list .name', (n) => n.map((x) => x.textContent).join())).includes('One Call'));
  await page.screenshot({ path: `${SHOTS}/drafts.png`, fullPage: true });
  await axe(page, 'a draft');

  const radios = await page.$$('input[type=radio]');
  await radios[3].click();
  await setValue(page, '#input', 'Do you support on-premises deployment?\nWhat is your favourite colour?');
  await page.waitForFunction(() => !document.querySelector('button[type=submit]').disabled);
  await page.click('button[type=submit]');
  await page.waitForFunction(() => document.querySelectorAll('.answer h2').length === 2, { timeout: 120000 });
  const form = await page.$eval('.answer', (e) => e.textContent);
  check('a questionnaire answers line by line', form.includes('on-premises'));
  check('a question the docs cannot answer is refused', form.includes('written promise'));

  check('no page errors', errors.length === 0, errors.join(' | '));
} finally {
  await browser.close();
}
process.exit(failed ? 1 : 0);
