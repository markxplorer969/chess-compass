import { Chess } from './lib/chess.mjs';

const PARENT_SRC = 'chess-compass';

let worker = null;
let ready = false;
let busy = false;
let current = null;
let pending = null;
let ignoreBestmove = false;
let lastScore = null;
let lastDepth = null;
let lastPv = null;

function post(msg) {
  try {
    chrome.runtime.sendMessage({ source: PARENT_SRC, target: 'background', ...msg }).catch(() => {});
  } catch (e) { /* ignore */ }
}

function verdictOf(score, minPawns) {
  if (!score) return { verdict: 'TIDAK DIKETAHUI', winning: false, evalText: '?', evalPawns: 0 };
  if (score.type === 'mate') {
    if (score.value > 0) return { verdict: 'PASTI MENANG', winning: true, evalText: 'mate ' + score.value, evalPawns: 99 };
    if (score.value === 0) return { verdict: 'SEIMBANG', winning: false, evalText: 'mate 0', evalPawns: 0 };
    return { verdict: 'KALAH', winning: false, evalText: '-mate ' + Math.abs(score.value), evalPawns: -99 };
  }
  const pawns = score.value / 100;
  const plus = (n) => (n >= 0 ? '+' : '') + n.toFixed(2);
  if (pawns >= minPawns) return { verdict: 'PASTI MENANG', winning: true, evalText: plus(pawns), evalPawns: pawns };
  if (pawns >= 1.2) return { verdict: 'UNGGUL', winning: false, evalText: plus(pawns), evalPawns: pawns };
  if (pawns <= -minPawns) return { verdict: 'KALAH', winning: false, evalText: plus(pawns), evalPawns: pawns };
  if (pawns <= -1.2) return { verdict: 'TERTEKAN', winning: false, evalText: plus(pawns), evalPawns: pawns };
  return { verdict: 'SEIMBANG', winning: false, evalText: plus(pawns), evalPawns: pawns };
}

function uciToSan(fen, uci) {
  if (!uci || uci === '(none)') return uci;
  try {
    const chess = new Chess(fen);
    const move = chess.move({
      from: uci.slice(0, 2),
      to: uci.slice(2, 4),
      promotion: uci[4] || undefined,
    });
    return move ? move.san : uci;
  } catch (e) {
    return uci;
  }
}

function startSearch(req) {
  busy = true;
  current = req;
  lastScore = null;
  lastDepth = null;
  lastPv = null;
  worker.postMessage('position fen ' + req.fen);
  worker.postMessage(`go depth ${req.depth} movetime ${req.movetime}`);
}

function onLine(raw) {
  const line = String(raw || '').trim();
  if (!line) return;

  if (line.startsWith('info ')) {
    const m = line.match(/\bscore (cp|mate) (-?\d+)/);
    if (m) lastScore = { type: m[1], value: Number(m[2]) };
    const d = line.match(/\bdepth (\d+)/);
    if (d) lastDepth = Number(d[1]);
    const pv = line.match(/\bpv (.+)$/);
    if (pv) lastPv = pv[1].split(/\s+/).slice(0, 5).join(' ');
    return;
  }

  if (line.startsWith('bestmove')) {
    const uci = line.split(/\s+/)[1];

    if (ignoreBestmove) {
      ignoreBestmove = false;
      if (pending) {
        const next = pending;
        pending = null;
        startSearch(next);
      } else {
        busy = false;
        current = null;
      }
      return;
    }

    if (current) {
      const req = current;
      current = null;
      busy = false;
      const minPawns = Number(req.minPawns) || 3.5;
      const v = verdictOf(lastScore, minPawns);
      post({
        type: 'result',
        tabId: req.tabId,
        id: req.id,
        ok: true,
        fen: req.fen,
        uci,
        san: uciToSan(req.fen, uci),
        score: lastScore,
        depth: lastDepth,
        pv: lastPv,
        ...v,
      });
    }

    if (pending) {
      const next = pending;
      pending = null;
      startSearch(next);
    }
    return;
  }
}

function analyze(req) {
  if (!ready) { pending = req; return; }
  if (busy) {
    pending = req;
    if (!ignoreBestmove) {
      ignoreBestmove = true;
      worker.postMessage('stop');
    }
    return;
  }
  startSearch(req);
}

function resolveMoves(msg) {
  try {
    const chess = new Chess();
    for (const san of msg.moves) chess.move(san);
    const key = chess.board().map((row) => row.map((p) => (p ? (p.color === 'w' ? p.type.toUpperCase() : p.type) : '.')).join('')).join('/');
    post({ type: 'resolved', tabId: msg.tabId, id: msg.id, fen: key === msg.gridKey ? chess.fen() : null });
  } catch (e) {
    post({ type: 'resolved', tabId: msg.tabId, id: msg.id, fen: null });
  }
}

function initEngine() {
  worker = new Worker(new URL('./engine/stockfish-nnue-16-single.js', import.meta.url));
  worker.onmessage = (ev) => {
    const data = ev.data;
    if (typeof data === 'string') onLine(data);
    else if (data && typeof data.line === 'string') onLine(data.line);
  };
  worker.onerror = (ev) => {
    post({
      type: 'engine-error',
      tabId: (current && current.tabId) || (pending && pending.tabId) || null,
      error: 'engine worker error: ' + (ev.message || 'unknown'),
    });
  };

  let stage = 'uci';
  const boot = (ev) => {
    const data = ev.data;
    const line = typeof data === 'string' ? data.trim() : (data && data.line ? String(data.line).trim() : '');
    if (stage === 'uci' && line === 'uciok') {
      stage = 'ready';
      worker.postMessage('setoption name Threads value 1');
      worker.postMessage('setoption name Hash value 32');
      worker.postMessage('isready');
    } else if (stage === 'ready' && line === 'readyok') {
      stage = 'done';
      worker.removeEventListener('message', boot);
      ready = true;
      if (pending) {
        const req = pending;
        pending = null;
        startSearch(req);
      }
    }
  };
  worker.addEventListener('message', boot);
  worker.postMessage('uci');
}

chrome.runtime.onMessage.addListener((msg) => {
  if (!msg || msg.source !== PARENT_SRC || msg.target !== 'offscreen') return;
  if (msg.type === 'analyze') analyze(msg);
  else if (msg.type === 'resolve') resolveMoves(msg);
});

window.addEventListener('error', (ev) => {
  post({ type: 'engine-error', tabId: null, error: 'frame error: ' + (ev.message || 'unknown') });
});

initEngine();
