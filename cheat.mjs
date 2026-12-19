#!/usr/bin/env node
/**
 * Chess cheat: posisi -> langkah terbaik + vonis "pasti menang" atau tidak.
 * Engine: Stockfish lokal (UCI), legalitas langkah divalidasi chess.js.
 *
 * Contoh:
 *   node cheat.mjs --fen "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1"
 *   node cheat.mjs --moves "e4 e5 Nf3 Nc6 Bb5 a6"
 *   node cheat.mjs                      (REPL: tempel FEN atau deret langkah SAN)
 *   node cheat.mjs --fen "..." --only-winning --json
 *
 * Opsi: --depth 18  --max-time 4000  --min-pawns 3.5  --fen <FEN>  --moves "SAN ..."  --board  --json  --only-winning
 */
import { spawn } from 'node:child_process';
import path from 'node:path';
import readline from 'node:readline';
import { fileURLToPath } from 'node:url';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { Chess } = require('chess.js');
const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ENGINE = process.env.STOCKFISH || path.join(__dirname, 'stockfish.exe');

const arg = (n, d) => { const i = process.argv.indexOf('--' + n); if (i < 0) return d; const v = process.argv[i + 1]; return v && !v.startsWith('--') ? v : true; };
const DEPTH = Math.max(4, Number(arg('depth', '18')) || 18);
const MAX_TIME = Math.max(200, Number(arg('max-time', '4000')) || 4000);
const JSON_OUT = !!arg('json', false);
const ONLY_WINNING = !!arg('only-winning', false);
const MIN_PAWNS = Math.max(0.5, Number(arg('min-pawns', '3.5')) || 3.5); // vonis 'pasti menang'
const SHOW_BOARD = !!arg('board', false);

const START = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';

// ---------- engine ----------
class Engine {
  constructor() {
    this.lines = [];
    this.proc = spawn(ENGINE, [], { windowsHide: true });
    this.proc.stdout.on('data', (d) => {
      for (const l of d.toString().split(/\r?\n/)) if (l.trim()) this.lines.push(l.trim());
    });
    this.proc.stderr.on('data', () => {});
    this.proc.stdin.on('error', () => {});
    this.proc.on('error', (e) => { this.dead = e; });
  }
  send(cmd) { this.proc.stdin.write(cmd + '\n'); }
  async waitFor(pred, timeoutMs) {
    const t0 = Date.now();
    for (;;) {
      const hit = this.lines.find(pred);
      if (hit) return hit;
      if (Date.now() - t0 > timeoutMs) throw new Error('engine timeout');
      await new Promise((r) => setTimeout(r, 20));
    }
  }
  clear() { this.lines = []; }
  async init() {
    this.send('uci');
    await this.waitFor((l) => l === 'uciok', 5000);
    this.send('isready');
    await this.waitFor((l) => l === 'readyok', 5000);
    this.send('setoption name Threads value 1');
    this.send('setoption name Hash value 64');
    this.send('isready');
    await this.waitFor((l) => l === 'readyok', 5000);
  }
  async analyze(fen) {
    this.clear();
    this.send('position fen ' + fen);
    this.send(`go depth ${DEPTH} movetime ${MAX_TIME}`);
    const t0 = Date.now();
    let bm = null;
    while (Date.now() - t0 < MAX_TIME + 20000) {
      const bad = this.lines.find((l) => /CRITICAL ERROR|Unsupported position/i.test(l));
      if (bad) {
        const reason = /King can be captured/i.test(bad) ? 'raja pihak lawan sedang diserang, padahal bukan gilirannya' : bad.replace(/^info string.*Reason:\s*/i, '');
        throw new Error('posisi tidak sah: ' + reason);
      }
      bm = this.lines.find((l) => l.startsWith('bestmove'));
      if (bm) break;
      await new Promise((r) => setTimeout(r, 20));
    }
    if (!bm) throw new Error('engine timeout');
    const best = bm.split(/\s+/)[1];
    let score = null;
    for (const l of this.lines) {
      const m = l.match(/\bscore (cp|mate) (-?\d+)/);
      if (m) score = { type: m[1], value: Number(m[2]) };
    }
    const lastDepth = (this.lines.filter((l) => /^info .*\bdepth \d+/.test(l)).pop() || '').match(/\bdepth (\d+)/);
    return { best, score, depth: lastDepth ? Number(lastDepth[1]) : null };
  }
  quit() { try { if (!this.proc.killed && this.proc.exitCode === null) this.send('quit'); } catch {} try { this.proc.kill(); } catch {} }
}

// ---------- evaluasi ----------
function verdictOf(score) {
  if (!score) return { verdict: 'TIDAK DIKETAHUI', winning: false, evalText: '?' };
  if (score.type === 'mate') {
    if (score.value > 0) return { verdict: 'PASTI MENANG', winning: true, evalText: 'mate ' + score.value };
    if (score.value === 0) return { verdict: 'SEIMBANG', winning: false, evalText: 'mate 0' };
    return { verdict: 'KALAH', winning: false, evalText: '-mate ' + Math.abs(score.value) };
  }
  const pawns = score.value / 100;
  if (pawns >= MIN_PAWNS) return { verdict: 'PASTI MENANG', winning: true, evalText: plus(pawns) };
  if (pawns >= 1.2) return { verdict: 'UNGGUL', winning: false, evalText: plus(pawns) };
  if (pawns <= -MIN_PAWNS) return { verdict: 'KALAH', winning: false, evalText: plus(pawns) };
  if (pawns <= -1.2) return { verdict: 'TERTEKAN', winning: false, evalText: plus(pawns) };
  return { verdict: 'SEIMBANG', winning: false, evalText: plus(pawns) };
}
const plus = (n) => (n >= 0 ? '+' : '') + n.toFixed(2);

// ---------- util langkah ----------
function loadPosition(fen, movesText) {
  const chess = new Chess();
  if (fen) {
    try { chess.load(fen); } catch (e) { throw new Error('FEN tidak valid: ' + e.message); }
  }
  if (movesText) {
    const sans = movesText.replace(/\d+\.(\.\.)?/g, ' ').split(/\s+/).filter(Boolean);
    for (const san of sans) {
      try { chess.move(san); } catch { throw new Error('langkah tidak legal: ' + san); }
    }
  }
  if (chess.isGameOver()) {
    const why = chess.isCheckmate() ? 'skakmat' : chess.isStalemate() ? 'stalemate' : chess.isDraw() ? 'seri' : 'selesai';
    throw new Error('game sudah selesai (' + why + ')');
  }
  return chess;
}
function uciToSan(chess, uci) {
  if (!uci || uci === '(none)') return uci;
  const from = uci.slice(0, 2), to = uci.slice(2, 4), promo = uci[4];
  const legal = chess.moves({ verbose: true }).filter((m) => m.from === from && m.to === to && (!promo || m.promotion === promo));
  return legal[0]?.san || uci;
}

let engine = null;
async function recommend(chess) {
  if (!engine) { engine = new Engine(); await engine.init(); }
  const fen = chess.fen();
  const { best, score, depth } = await engine.analyze(fen);
  const san = uciToSan(chess, best);
  const v = verdictOf(score);
  return { fen, san, uci: best, score, depth, ...v };
}

function render(chess, r) {
  const lines = [];
  if (SHOW_BOARD) lines.push(chess.ascii(), '');
  const side = chess.turn() === 'w' ? 'Putih' : 'Hitam';
  lines.push(`Giliran: ${side} | Eval: ${r.evalText} | vonis: ${r.verdict}`);
  if (ONLY_WINNING && !r.winning) {
    lines.push(`Tidak ada langkah pasti menang. Saran tetap: ${r.san}`);
  } else {
    lines.push(`LANGKAH: ${r.san}` + (r.score?.type === 'mate' && r.score.value > 0 ? ` (mate dalam ${r.score.value})` : ''));
  }
  if (r.depth) lines.push(`(analisa depth ${r.depth})`);
  return lines.join('\n');
}

async function once(chess) {
  const r = await recommend(chess);
  if (JSON_OUT) console.log(JSON.stringify({ ok: true, fen: r.fen, sideToMove: chess.turn(), bestMoveUci: r.uci, bestMoveSan: r.san, score: r.score, verdict: r.verdict, winning: r.winning }));
  else console.log(render(chess, r));
  return r.winning;
}

async function main() {
  const fen = arg('fen', '');
  const movesText = arg('moves', '');
  if (fen === true || movesText === true) throw new Error('nilai --fen/--moves kosong');
  const hasInput = Boolean(fen || movesText);
  if (hasInput) {
    const chess = loadPosition(fen || START, movesText || '');
    await once(chess);
    return;
  }
  // REPL
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  const chess = new Chess();
  console.log('Tempel FEN atau deret langkah SAN (contoh: e4 e5 Nf3). "reset", "papan", "quit".');
  for await (const raw of rl) {
    const line = raw.trim();
    if (!line) continue;
    if (/^(quit|exit|q)$/i.test(line)) break;
    if (/^reset$/i.test(line)) { chess.reset(); console.log('posisi awal'); continue; }
    if (/^papan$/i.test(line)) { console.log(chess.ascii()); continue; }
    try {
      if (line.includes('/')) chess.load(line);
      else for (const san of line.replace(/\d+\.(\.\.)?/g, ' ').split(/\s+/).filter(Boolean)) chess.move(san);
      await once(chess);
    } catch (e) { console.log('ERROR: ' + e.message); }
  }
}

main()
  .catch((e) => {
    if (JSON_OUT) console.log(JSON.stringify({ ok: false, error: e.message }));
    else console.error('ERROR: ' + e.message);
    process.exitCode = 2;
  })
  .finally(() => { engine?.quit(); setTimeout(() => process.exit(process.exitCode || 0), 150); });
