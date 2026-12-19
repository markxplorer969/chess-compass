import { createRequire } from 'node:module';
import path from 'node:path';
import fs from 'node:fs';
const require = createRequire(import.meta.url);
const { chromium } = require('C:/Users/UseR/AppData/Roaming/npm/node_modules/@playwright/cli/node_modules/playwright-core');

const root = process.cwd();
const ext = path.join(root, 'extension');
const profile = 'C:/Temp/opencode/cc-ext-profile-' + Date.now();
fs.mkdirSync(profile, { recursive: true });

const target = process.argv[2] || 'lichess';
const url = target === 'lichess'
  ? 'https://lichess.org/analysis/standard/rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR%20w%20KQkq%20-%200%202'
  : 'https://www.chess.com/analysis';

const ctx = await chromium.launchPersistentContext(profile, {
  headless: false,
  viewport: { width: 1400, height: 900 },
  args: [
    `--disable-extensions-except=${ext}`,
    `--load-extension=${ext}`,
    '--disable-blink-features=AutomationControlled',
    '--disable-features=DisableLoadExtensionCommandLineSwitch',
    '--no-first-run',
  ],
});

const page = ctx.pages()[0] || await ctx.newPage();
const logs = [];
page.on('console', (m) => { if (m.type() === 'error' || /chess|stockfish|engine|\[CC\]/i.test(m.text())) logs.push('[console.' + m.type() + '] ' + m.text().slice(0, 240)); });
page.on('pageerror', (e) => logs.push('[pageerror] ' + String(e).slice(0, 240)));

try {
  await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 60000 });
  await page.waitForTimeout(2000);
  await page.waitForSelector('#chess-compass-host', { timeout: 15000 }).catch(() => logs.push('no host element'));
  let snap = null;
  for (let i = 0; i < 40; i++) {
    await page.waitForTimeout(1000);
    snap = await page.evaluate(() => {
      const host = document.querySelector('#chess-compass-host');
      if (!host || !host.shadowRoot) return { nohost: true };
      const sr = host.shadowRoot;
      const c = sr.getElementById('arrows');
      let painted = 0;
      if (c) {
        const ctx2 = c.getContext('2d');
        const data = ctx2.getImageData(0, 0, c.width, Math.min(c.height, 900)).data;
        for (let j = 3; j < data.length; j += 4 * 97) if (data[j] > 0) painted++;
      }
      return {
        status: sr.getElementById('status')?.textContent,
        move: sr.getElementById('move')?.textContent,
        badge: sr.getElementById('badge')?.textContent,
        meta: sr.getElementById('meta')?.textContent,
        painted,
        hostRect: (() => { const r = sr.getElementById('panel').getBoundingClientRect(); return { x: r.x, y: r.y, w: r.width, h: r.height }; })(),
      };
    });
    if (snap && snap.move && snap.move !== '· · ·' && snap.badge) break;
    if (snap && snap.status && /error/i.test(snap.status)) break;
  }
  console.log('SNAP', JSON.stringify(snap));
  console.log('LOGS', JSON.stringify(logs.slice(0, 20), null, 1));
  await page.screenshot({ path: `test-ext-${target}.png` });
} catch (e) {
  console.log('ERR', e.message.slice(0, 500));
  console.log('LOGS', JSON.stringify(logs.slice(0, 20), null, 1));
} finally {
  await ctx.close();
}
