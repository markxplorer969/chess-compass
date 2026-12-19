import { createRequire } from 'node:module';
import path from 'node:path';
import fs from 'node:fs';
const require = createRequire(import.meta.url);
const { chromium } = require('C:/Users/UseR/AppData/Roaming/npm/node_modules/@playwright/cli/node_modules/playwright-core');

const ext = path.join(process.cwd(), 'extension');
const profile = 'C:/Temp/opencode/cc-stress-' + Date.now();
fs.mkdirSync(profile, { recursive: true });
const ctx = await chromium.launchPersistentContext(profile, {
  headless: false,
  viewport: { width: 1300, height: 850 },
  args: [`--disable-extensions-except=${ext}`, `--load-extension=${ext}`, '--no-first-run'],
});
const page = ctx.pages()[0] || await ctx.newPage();
const logs = [];
page.on('console', (m) => { if (m.type() === 'error') logs.push(m.text().slice(0, 160)); });

const fens = [
  'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2',
  'r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3',
  'r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 0 7',
  '8/8/8/4k3/8/8/4Q3/6K1 w - - 0 1',
  '6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1',
];

const urlOf = (fen) => 'https://lichess.org/analysis/standard/' + encodeURIComponent(fen).replace(/%2F/g, '/');

async function snap() {
  return page.evaluate(() => {
    const host = document.querySelector('#chess-compass-host');
    const sr = host && host.shadowRoot;
    return {
      status: sr?.getElementById('status')?.textContent || '',
      move: sr?.getElementById('move')?.textContent || '',
      badge: sr?.getElementById('badge')?.textContent || '',
      meta: sr?.getElementById('meta')?.textContent || '',
    };
  });
}

try {
  // burst: visit positions with short gap to force stop/restart
  for (const fen of fens) {
    await page.goto(urlOf(fen), { waitUntil: 'domcontentloaded', timeout: 45000 });
    await page.waitForTimeout(700);
  }
  // final position: mate in 1 (Ra8#)
  let final = null;
  for (let i = 0; i < 25; i++) {
    await page.waitForTimeout(1000);
    final = await snap();
    if (/Stockfish|error/i.test(final.status)) break;
  }
  console.log('FINAL', JSON.stringify(final));
  // another burst on same page: navigate 3 positions quickly then wait
  for (const fen of [fens[0], fens[3], fens[1]]) {
    await page.goto(urlOf(fen), { waitUntil: 'domcontentloaded', timeout: 45000 });
    await page.waitForTimeout(400);
  }
  let last = null;
  for (let i = 0; i < 25; i++) {
    await page.waitForTimeout(1000);
    last = await snap();
    if (/Stockfish|error/i.test(last.status)) break;
  }
  console.log('LAST', JSON.stringify(last));
  console.log('ERRORS', JSON.stringify(logs.slice(0, 8)));
  await page.screenshot({ path: 'screenshots/test-stress-final.png' });
} catch (e) {
  console.log('ERR', e.message.slice(0, 400), JSON.stringify(logs.slice(0, 5)));
} finally {
  await ctx.close();
}
