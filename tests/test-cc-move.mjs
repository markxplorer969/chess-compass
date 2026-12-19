import { createRequire } from 'node:module';
import path from 'node:path';
import fs from 'node:fs';
const require = createRequire(import.meta.url);
const { chromium } = require('C:/Users/UseR/AppData/Roaming/npm/node_modules/@playwright/cli/node_modules/playwright-core');

const ext = path.join(process.cwd(), 'extension');
const profile = 'C:/Temp/opencode/cc-move-' + Date.now();
fs.mkdirSync(profile, { recursive: true });
const ctx = await chromium.launchPersistentContext(profile, {
  headless: false,
  viewport: { width: 1400, height: 900 },
  args: [`--disable-extensions-except=${ext}`, `--load-extension=${ext}`, '--disable-blink-features=AutomationControlled', '--no-first-run'],
});
const page = ctx.pages()[0] || await ctx.newPage();
const logs = [];
page.on('console', (m) => { if (m.type() === 'error' || /\[CC\]/i.test(m.text())) logs.push('[console.' + m.type() + '] ' + m.text().slice(0, 200)); });
page.on('pageerror', (e) => logs.push('[pageerror] ' + String(e).slice(0, 200)));

async function snap() {
  return page.evaluate(() => {
    const host = document.querySelector('#chess-compass-host');
    const sr = host?.shadowRoot;
    const c = sr?.getElementById('arrows');
    let painted = 0, cx = 0, cy = 0;
    if (c) {
      const g = c.getContext('2d');
      const d = g.getImageData(0, 0, c.width, c.height).data;
      const dpr = window.devicePixelRatio || 1;
      let sx = 0, sy = 0, n = 0;
      for (let y = 0; y < c.height; y += 4) {
        for (let x = 0; x < c.width; x += 4) {
          const i = (y * c.width + x) * 4;
          if (d[i + 3] > 40) { painted++; sx += x; sy += y; n++; }
        }
      }
      if (n) { cx = Math.round(sx / n / dpr); cy = Math.round(sy / n / dpr); }
    }
    const b = document.querySelector('wc-chess-board');
    const br = b ? b.getBoundingClientRect() : null;
    const ml = document.querySelector('wc-move-list');
    return {
      status: sr?.getElementById('status')?.textContent,
      move: sr?.getElementById('move')?.textContent,
      badge: sr?.getElementById('badge')?.textContent,
      meta: sr?.getElementById('meta')?.textContent,
      painted, cx, cy,
      board: br ? { x: Math.round(br.x), y: Math.round(br.y), w: Math.round(br.width), h: Math.round(br.height), cls: b.className } : null,
      moveNodes: ml ? ml.querySelectorAll('.main-line-row > .node').length : 0,
      moveText: ml ? ml.innerText.replace(/\s+/g, ' ').slice(0, 120) : '',
    };
  });
}
async function waitResult(minMs = 0) {
  for (let i = 0; i < 35; i++) {
    await page.waitForTimeout(1000);
    const s = await snap();
    if (s.move && s.move !== '· · ·' && s.badge && s.status && s.status.startsWith('Stockfish')) {
      if (i * 1000 >= minMs) return s;
    }
  }
  return snap();
}

try {
  await page.goto('https://www.chess.com/analysis', { waitUntil: 'domcontentloaded', timeout: 60000 });
  await page.waitForTimeout(3000);
  // close any modal
  await page.evaluate(() => {
    for (const b of document.querySelectorAll('button')) {
      const t = (b.textContent || '').trim();
      if (/^(Ok|Close)$/i.test(t)) b.click();
    }
  });
  await page.waitForTimeout(800);
  const s0 = await waitResult();
  console.log('S0', JSON.stringify(s0));

  // click e2 -> e4
  const br = s0.board;
  const sq = (file, rank) => {
    const flip = /flipped/.test(s0.board.cls || '');
    const col = flip ? 7 - file : file;
    const row = flip ? rank - 1 : 8 - rank;
    return { x: br.x + (col + 0.5) * br.w / 8, y: br.y + (row + 0.5) * br.h / 8 };
  };
  const a = sq(4, 2), b = sq(4, 4);
  await page.mouse.click(a.x, a.y);
  await page.waitForTimeout(250);
  await page.mouse.click(b.x, b.y);
  await page.waitForTimeout(600);
  const s1 = await waitResult(1500);
  console.log('S1', JSON.stringify(s1));
  await page.screenshot({ path: 'test-cc-move.png' });

  // flip board
  await page.evaluate(() => { document.querySelector('#board-controls-flip')?.click(); });
  await page.waitForTimeout(900);
  const s2 = await snap();
  console.log('S2', JSON.stringify(s2));
  await page.screenshot({ path: 'test-cc-move-flipped.png' });

  console.log('LOGS', JSON.stringify(logs.slice(0, 10), null, 1));
} catch (e) {
  console.log('ERR', e.message.slice(0, 500));
  console.log('LOGS', JSON.stringify(logs.slice(0, 10), null, 1));
} finally {
  await ctx.close();
}
