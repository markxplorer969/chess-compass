(() => {
  'use strict';

  const HOST = location.hostname;
  const SITE = HOST.includes('chess.com') ? 'chesscom' : HOST.includes('lichess.org') ? 'lichess' : null;
  if (!SITE) return;

  // ---------------------------------------------------------------- settings
  const DEFAULTS = { depth: 18, movetime: 2500, minPawns: 3.5, visible: true, showArrow: true };
  const settings = { ...DEFAULTS };
  const STRENGTH = {
    fast: { depth: 14, movetime: 1200 },
    normal: { depth: 18, movetime: 2500 },
    deep: { depth: 22, movetime: 5000 },
  };

  function saveSettings() {
    try {
      chrome.storage.local.set({ ccSettings: { ...settings } });
    } catch (e) { /* ignore */ }
  }

  try {
    chrome.storage.local.get(['ccSettings'], (res) => {
      if (res && res.ccSettings) Object.assign(settings, res.ccSettings);
      syncPanel();
      if (lastPos && settings.visible) requestAnalysis(lastPos);
    });
  } catch (e) { /* ignore */ }

  // ---------------------------------------------------------- engine bridge
  let engineReady = false;
  const SESSION_ID = Math.random().toString(36).slice(2, 8);
  let reqSeq = 0;
  let pendingReq = null;
  let lastResult = null;
  let lastError = '';
  let resolveSeq = 0;
  const resolveWaiters = new Map();

  function sendRuntime(msg) {
    return new Promise((resolve) => {
      try {
        chrome.runtime.sendMessage(msg, (res) => {
          if (chrome.runtime.lastError) { resolve({ ok: false, error: chrome.runtime.lastError.message }); return; }
          resolve(res || { ok: true });
        });
      } catch (e) { resolve({ ok: false, error: String((e && e.message) || e) }); }
    });
  }

  function sendToEngine(payload) {
    try {
      chrome.runtime.sendMessage({ source: 'chess-compass', target: 'background', type: 'to-engine', payload }, () => {
        if (chrome.runtime.lastError) { lastError = chrome.runtime.lastError.message; updatePanel(); }
      });
    } catch (e) {
      lastError = String((e && e.message) || e);
      updatePanel();
    }
  }

  function ensureEngine() {
    if (engineReady) return;
    sendRuntime({ source: 'chess-compass', target: 'background', type: 'ensure-offscreen' }).then((res) => {
      if (res && res.ok) {
        engineReady = true;
        lastError = '';
        if (lastPos && settings.visible) requestAnalysis(lastPos);
        else updatePanel();
      } else {
        lastError = (res && res.error) || 'gagal menyiapkan engine';
        updatePanel();
      }
    });
  }

  chrome.runtime.onMessage.addListener((msg) => {
    if (!msg || msg.source !== 'chess-compass' || msg.target !== 'content') return;
    if (msg.type === 'resolved') {
      const resolve = resolveWaiters.get(msg.id);
      if (resolve) { resolveWaiters.delete(msg.id); resolve(msg.fen || null); }
      return;
    }
    if (msg.type === 'engine-error') {
      lastError = msg.error || 'engine error';
      updatePanel();
      return;
    }
    if (msg.type === 'result') {
      if (!pendingReq || msg.id !== pendingReq.id) return;
      lastResult = msg;
      lastError = '';
      updatePanel();
    }
  });

  // ------------------------------------------------------------ fen helpers
  function emptyGrid() {
    return Array.from({ length: 8 }, () => Array(8).fill(''));
  }
  function gridKey(grid) {
    return grid.map((row) => row.map((p) => p || '.').join('')).join('/');
  }
  function gridPlacement(grid) {
    const rows = [];
    for (let r = 0; r < 8; r++) {
      let out = '';
      let empty = 0;
      for (let c = 0; c < 8; c++) {
        const p = grid[r][c];
        if (!p) { empty++; continue; }
        if (empty) { out += empty; empty = 0; }
        out += p;
      }
      if (empty) out += empty;
      rows.push(out);
    }
    return rows.join('/');
  }
  function castlingGuess(grid) {
    const at = (file, rank) => grid[8 - rank][file];
    let out = '';
    if (at(4, 1) === 'K') {
      if (at(7, 1) === 'R') out += 'K';
      if (at(0, 1) === 'R') out += 'Q';
    }
    if (at(4, 8) === 'k') {
      if (at(7, 8) === 'r') out += 'k';
      if (at(0, 8) === 'r') out += 'q';
    }
    return out || '-';
  }
  function fenFromGrid(grid, turn) {
    return `${gridPlacement(grid)} ${turn === 'b' ? 'b' : 'w'} ${castlingGuess(grid)} - 0 1`;
  }
  function normalizeSan(raw) {
    let s = String(raw || '').trim();
    if (!s) return null;
    s = s.replace(/^\d+\.(\.\.)?\s*/, '').replace(/^\.+/, '').replace(/[!?]+$/g, '').trim();
    s = s.replace(/0-0-0/g, 'O-O-O').replace(/0-0/g, 'O-O');
    const probe = s.replace(/[+#]+$/g, '');
    if (/^(O-O(-O)?|[NBRQK]?[a-h]?[1-8]?x?[a-h][1-8](=[NBRQ])?)$/.test(probe)) return probe;
    return null;
  }
  // ------------------------------------------------------------- chess.com
  function findChesscomBoard() {
    const boards = Array.from(document.querySelectorAll('wc-chess-board'));
    if (!boards.length) return null;
    let best = null;
    let bestArea = 0;
    for (const b of boards) {
      if (!b.querySelector('.piece')) continue;
      const r = b.getBoundingClientRect();
      const visible = r.width > 0 && r.height > 0;
      const area = visible ? r.width * r.height : 1;
      if (area > bestArea) { best = b; bestArea = area; }
    }
    return best || boards[0] || null;
  }

  function readChesscomGrid(board) {
    const pieces = board.querySelectorAll('.piece');
    if (!pieces.length) return null;
    const grid = emptyGrid();
    let count = 0;
    for (const el of pieces) {
      const cls = typeof el.className === 'string' ? el.className : el.getAttribute('class') || '';
      const sm = cls.match(/\bsquare-([1-8])([1-8])\b/);
      if (!sm) continue;
      let color = null;
      let piece = null;
      for (const tok of cls.split(/\s+/)) {
        if (/^[wb][pnbrqk]$/.test(tok)) {
          color = tok[0];
          piece = tok[1];
          break;
        }
      }
      if (!color) continue;
      const file = Number(sm[1]) - 1;
      const rank = Number(sm[2]);
      grid[8 - rank][file] = color === 'w' ? piece.toUpperCase() : piece;
      count++;
    }
    return count ? grid : null;
  }

  function readChesscomMoves(board) {
    const containers = [];
    if (board && board.id) {
      const own = document.querySelector(`wc-move-list[board-id="${board.id}"]`);
      if (own) containers.push(own);
    }
    for (const sel of ['wc-move-list', 'wc-chess-moves', '.play-controller-move-list', '.move-list']) {
      for (const el of document.querySelectorAll(sel)) if (!containers.includes(el)) containers.push(el);
    }
    for (const c of containers) {
      let nodes = Array.from(c.querySelectorAll('.main-line-row > .node'));
      if (!nodes.length) nodes = Array.from(c.querySelectorAll('.node.white-move, .node.black-move'));
      if (!nodes.length) continue;
      const moves = [];
      let lastColor = null;
      for (const n of nodes) {
        const color = n.classList.contains('white-move') ? 'w' : n.classList.contains('black-move') ? 'b' : null;
        const target = n.querySelector('.node-highlight-content, .move, .san');
        const txt = (target ? target.textContent : n.textContent || '').trim();
        let san = null;
        for (const token of txt.split(/\s+/)) {
          const norm = normalizeSan(token);
          if (norm) { san = norm; break; }
        }
        if (!san) continue;
        moves.push(san);
        if (color) lastColor = color;
      }
      if (moves.length) return { moves, lastColor };
    }
    return { moves: [], lastColor: null };
  }

  function readChesscomActiveTurn() {
    const active = document.querySelector('.clock-player-turn');
    if (!active) return null;
    const chain = [
      String(active.className || ''),
      String(active.parentElement?.className || ''),
      String(active.closest('[class*="clock-white"], [class*="clock-black"]')?.className || ''),
    ].join(' ');
    if (/\bclock-white\b/.test(chain)) return 'w';
    if (/\bclock-black\b/.test(chain)) return 'b';
    return null;
  }

  function readChesscomPosition() {
    const board = findChesscomBoard();
    if (!board) return null;
    const grid = readChesscomGrid(board);
    if (!grid) return null;
    const { moves, lastColor } = readChesscomMoves(board);
    let turn = null;
    if (lastColor === 'w') turn = 'b';
    else if (lastColor === 'b') turn = 'w';
    else turn = readChesscomActiveTurn();
    if (!turn && moves.length) turn = moves.length % 2 === 0 ? 'w' : 'b';
    if (!turn) turn = 'w';

    // Board read is primary here; engine frame will optionally replay SAN moves for exact FEN.
    const fen = fenFromGrid(grid, turn);
    const flip = board.classList.contains('flipped');
    return { site: 'chesscom', fen, gridKey: gridKey(grid), board, flipped: flip, turn, moves, source: 'board' };
  }

  // ---------------------------------------------------------------- lichess
  function findLichessBoard() {
    const boards = Array.from(document.querySelectorAll('cg-board'));
    let best = null;
    let bestArea = 0;
    for (const b of boards) {
      if (!b.querySelector('piece')) continue;
      const r = b.getBoundingClientRect();
      const area = r.width * r.height;
      if (area > bestArea) { best = b; bestArea = area; }
    }
    return best || boards[0] || null;
  }

  function readLichessGrid(board) {
    const wrap = board.closest('.cg-wrap') || document.querySelector('.cg-wrap');
    const flipped = !!wrap && wrap.classList.contains('orientation-black');
    const rect = board.getBoundingClientRect();
    if (rect.width < 50) return null;
    const square = rect.width / 8;
    const grid = emptyGrid();
    let count = 0;
    const names = { pawn: 'p', knight: 'n', bishop: 'b', rook: 'r', queen: 'q', king: 'k' };
    for (const el of board.querySelectorAll('piece')) {
      const cls = typeof el.className === 'string' ? el.className : el.getAttribute('class') || '';
      const tokens = cls.split(/\s+/);
      const color = tokens.includes('white') ? 'w' : tokens.includes('black') ? 'b' : null;
      let letter = null;
      for (const t of tokens) if (names[t]) { letter = names[t]; break; }
      if (!color || !letter) continue;
      const pr = el.getBoundingClientRect();
      if (!pr.width) continue;
      let vx = Math.floor((pr.left - rect.left + pr.width / 2) / square);
      let vy = Math.floor((pr.top - rect.top + pr.height / 2) / square);
      vx = Math.max(0, Math.min(7, vx));
      vy = Math.max(0, Math.min(7, vy));
      const file = flipped ? 7 - vx : vx;
      const row = flipped ? 7 - vy : vy;
      grid[row][file] = color === 'w' ? letter.toUpperCase() : letter;
      count++;
    }
    return count ? { grid, flipped, wrap } : null;
  }

  function readLichessMoves() {
    const out = [];
    for (const el of document.querySelectorAll('.movelist move, .movelist .move, l4x move, l4x .move')) {
      const san = normalizeSan((el.textContent || '').trim());
      if (san) out.push(san);
    }
    return out;
  }

  function lichessUrlTurn() {
    const m = location.pathname.match(/\/analysis\/[^/]+\/(.+)$/);
    if (!m) return null;
    try {
      const fen = decodeURIComponent(m[1]);
      const parts = fen.split(' ');
      if (parts.length >= 2 && (parts[1] === 'w' || parts[1] === 'b')) return parts[1];
    } catch (e) { /* ignore */ }
    return null;
  }

  function readLichessTurn() {
    const running = document.querySelector('.rclock.running');
    if (running) {
      const chain = String(running.className || '') + ' ' + String(running.parentElement?.className || '');
      if (/rclock-white|\bwhite\b/.test(chain)) return 'w';
      if (/rclock-black|\bblack\b/.test(chain)) return 'b';
    }
    const urlTurn = lichessUrlTurn();
    if (urlTurn) return urlTurn;
    const moves = readLichessMoves();
    if (moves.length) return moves.length % 2 === 0 ? 'w' : 'b';
    return null;
  }

  function readLichessPosition() {
    const board = findLichessBoard();
    if (!board) return null;
    const info = readLichessGrid(board);
    if (!info) return null;
    const moves = readLichessMoves();
    const turn = readLichessTurn() || 'w';
    const fen = fenFromGrid(info.grid, turn);
    return { site: 'lichess', fen, gridKey: gridKey(info.grid), board, flipped: info.flipped, turn, moves, source: 'board' };
  }

  function readPosition() {
    return SITE === 'chesscom' ? readChesscomPosition() : readLichessPosition();
  }

  // ------------------------------------------------------------------- state
  let lastPos = null;
  let lastKey = '';
  let lastPlacement = '';
  let manualTurn = null; // 'w' | 'b' | null, only for manual override when turn is unknown/guessed
  let statusText = 'Mencari papan...';
  let uiReady = false;
  let rafOn = false;

  // -------------------------------------------------------------------- UI
  let host = null;
  let shadow = null;
  let elPanel = null;
  let elChip = null;
  let elStatus = null;
  let elMove = null;
  let elMeta = null;
  let elSelect = null;
  let elSide = null;
  let elCanvas = null;
  let elBadge = null;

  function buildUi() {
    if (uiReady) return;
    uiReady = true;

    host = document.createElement('div');
    host.id = 'chess-compass-host';
    host.style.cssText = 'all: initial; position: fixed; inset: 0; z-index: 2147483600; pointer-events: none;';
    document.documentElement.appendChild(host);
    shadow = host.attachShadow({ mode: 'open' });
    shadow.innerHTML = `
      <style>
        :host { all: initial; }
        * { box-sizing: border-box; }
        #arrows {
          position: fixed; inset: 0; width: 100vw; height: 100vh;
          pointer-events: none; z-index: 1;
        }
        #panel {
          position: fixed; right: 14px; bottom: 14px; width: 232px;
          background: linear-gradient(180deg, #1e2026 0%, #15171c 100%);
          color: #eef1f6; border: 1px solid rgba(255,255,255,.12);
          border-radius: 12px; box-shadow: 0 10px 30px rgba(0,0,0,.45);
          font: 12px/1.35 -apple-system, "Segoe UI", Roboto, Arial, sans-serif;
          padding: 10px 11px 11px; pointer-events: auto; z-index: 2; user-select: none;
        }
        .head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 7px; }
        .title { font-weight: 700; font-size: 12.5px; letter-spacing: .2px; color: #cfd6e4; }
        #hide {
          background: transparent; border: 0; color: #8b93a7; font-size: 16px; line-height: 1;
          cursor: pointer; padding: 0 2px; border-radius: 5px;
        }
        #hide:hover { color: #fff; background: rgba(255,255,255,.08); }
        .status { color: #9aa4ba; font-size: 11px; margin-bottom: 4px; }
        .move { font-size: 21px; font-weight: 800; letter-spacing: .3px; min-height: 27px; color: #fff; }
        .badge {
          display: inline-block; margin-top: 4px; padding: 2px 7px; border-radius: 999px;
          font-size: 10.5px; font-weight: 700; letter-spacing: .3px; background: #2b3040; color: #cfd6e4;
        }
        .badge.win { background: rgba(34,197,94,.2); color: #4ade80; border: 1px solid rgba(34,197,94,.35); }
        .badge.edge { background: rgba(56,189,248,.18); color: #7dd3fc; border: 1px solid rgba(56,189,248,.3); }
        .badge.equal { background: rgba(148,163,184,.18); color: #cbd5e1; border: 1px solid rgba(148,163,184,.3); }
        .badge.loss { background: rgba(248,113,113,.18); color: #fca5a5; border: 1px solid rgba(248,113,113,.3); }
        .meta { color: #7f889d; font-size: 10.5px; margin-top: 5px; word-break: break-word; }
        .row { display: flex; gap: 6px; margin-top: 8px; }
        select, button.mini {
          font: 11px/1.2 -apple-system, "Segoe UI", Roboto, Arial, sans-serif;
          background: #262a35; color: #dfe5f0; border: 1px solid rgba(255,255,255,.1);
          border-radius: 7px; padding: 5px 6px; cursor: pointer; outline: none;
        }
        select { flex: 1; min-width: 0; }
        button.mini { white-space: nowrap; }
        button.mini:hover, select:hover { border-color: rgba(255,255,255,.25); }
        button.mini.active { background: #1f3b57; color: #bae6fd; border-color: rgba(56,189,248,.4); }
        #chip {
          position: fixed; right: 14px; bottom: 14px; width: 38px; height: 38px;
          border-radius: 50%; background: #15171c; color: #f8fafc; border: 1px solid rgba(255,255,255,.18);
          display: none; align-items: center; justify-content: center; font-size: 20px;
          cursor: pointer; pointer-events: auto; z-index: 2; box-shadow: 0 6px 18px rgba(0,0,0,.45);
        }
        .hidden { display: none !important; }
      </style>
      <canvas id="arrows"></canvas>
      <div id="panel">
        <div class="head">
          <span class="title">&#9822; Chess Compass</span>
          <button id="hide" title="Sembunyikan (Alt+Shift+C)">&times;</button>
        </div>
        <div id="status" class="status">Mencari papan...</div>
        <div id="move" class="move"></div>
        <div id="badge" class="badge" style="display:none"></div>
        <div id="meta" class="meta"></div>
        <div class="row">
          <select id="strength" title="Kekuatan analisa">
            <option value="fast">Cepat (depth 14)</option>
            <option value="normal">Normal (18)</option>
            <option value="deep">Dalam (22)</option>
          </select>
          <button id="side" class="mini" style="display:none" title="Balik giliran manual"></button>
        </div>
      </div>
      <div id="chip" title="Buka Chess Compass">&#9822;</div>
    `;

    elPanel = shadow.getElementById('panel');
    elChip = shadow.getElementById('chip');
    elStatus = shadow.getElementById('status');
    elMove = shadow.getElementById('move');
    elMeta = shadow.getElementById('meta');
    elBadge = shadow.getElementById('badge');
    elSelect = shadow.getElementById('strength');
    elSide = shadow.getElementById('side');
    elCanvas = shadow.getElementById('arrows');

    shadow.getElementById('hide').addEventListener('click', () => setVisible(false));
    elChip.addEventListener('click', () => setVisible(true));
    elSelect.addEventListener('change', () => {
      const preset = STRENGTH[elSelect.value] || STRENGTH.normal;
      settings.depth = preset.depth;
      settings.movetime = preset.movetime;
      saveSettings();
      if (lastPos) requestAnalysis(lastPos);
    });
    elSide.addEventListener('click', () => {
      if (!lastPos) return;
      const cur = sideToMove(lastPos);
      manualTurn = cur === 'w' ? 'b' : 'w';
      lastKey = '';
      tick();
    });

    window.addEventListener('keydown', (e) => {
      if (e.altKey && e.shiftKey && (e.code === 'KeyC' || String(e.key).toLowerCase() === 'c')) {
        e.preventDefault();
        setVisible(!settings.visible);
      }
    }, true);

    window.addEventListener('resize', () => drawArrowFrame());
    syncPanel();
    startArrowLoop();
  }

  function setVisible(v) {
    settings.visible = !!v;
    saveSettings();
    syncPanel();
    if (settings.visible && lastPos) requestAnalysis(lastPos);
    drawArrowFrame();
  }

  function syncPanel() {
    if (!uiReady) return;
    elPanel.classList.toggle('hidden', !settings.visible);
    elChip.style.display = settings.visible ? 'none' : 'flex';
    const preset = settings.depth <= 14 && settings.movetime <= 1200 ? 'fast' : settings.depth >= 22 ? 'deep' : 'normal';
    elSelect.value = preset;
    updatePanel();
  }

  function sideToMove(pos) {
    if (manualTurn) return manualTurn;
    const parts = pos.fen.split(' ');
    return parts[1] === 'b' ? 'b' : 'w';
  }

  function setStatus(text) {
    statusText = text;
    if (elStatus) elStatus.textContent = text;
  }

  function badgeClass(verdict) {
    if (verdict === 'PASTI MENANG') return 'badge win';
    if (verdict === 'UNGGUL') return 'badge edge';
    if (verdict === 'SEIMBANG' || verdict === 'TIDAK DIKETAHUI') return 'badge equal';
    return 'badge loss';
  }

  // Our pieces are always at the bottom of the board (flipped = black at bottom).
  // Stockfish scores are from the side to move, so when it's the opponent's turn
  // we negate the score to keep verdict/eval from OUR point of view.
  const ARROW_GRAY = '#94a3b8';
  function ourColor(pos) {
    return pos && pos.flipped ? 'b' : 'w';
  }
  function displayVerdict(res, pos) {
    const s = res.score || null;
    const my = ourColor(pos);
    const myTurn = sideToMove(pos) === my;
    const minP = Number(settings.minPawns) || 3.5;
    if (!s) return { my, myTurn, verdict: res.verdict || 'TIDAK DIKETAHUI', winning: false, evalText: '?', mate: null };
    if (myTurn) {
      return {
        my, myTurn, verdict: res.verdict, winning: !!res.winning, evalText: res.evalText,
        mate: s.type === 'mate' ? s.value : null,
      };
    }
    if (s.type === 'mate') {
      const v = -s.value;
      if (v > 0) return { my, myTurn, verdict: 'PASTI MENANG', winning: true, evalText: 'mate ' + v, mate: v };
      if (v === 0) return { my, myTurn, verdict: 'SEIMBANG', winning: false, evalText: 'mate 0', mate: 0 };
      return { my, myTurn, verdict: 'KALAH', winning: false, evalText: '-mate ' + Math.abs(v), mate: v };
    }
    const p = -s.value / 100;
    const plus = (n) => (n >= 0 ? '+' : '') + n.toFixed(2);
    if (p >= minP) return { my, myTurn, verdict: 'PASTI MENANG', winning: true, evalText: plus(p), mate: null };
    if (p >= 1.2) return { my, myTurn, verdict: 'UNGGUL', winning: false, evalText: plus(p), mate: null };
    if (p <= -minP) return { my, myTurn, verdict: 'KALAH', winning: false, evalText: plus(p), mate: null };
    if (p <= -1.2) return { my, myTurn, verdict: 'TERTEKAN', winning: false, evalText: plus(p), mate: null };
    return { my, myTurn, verdict: 'SEIMBANG', winning: false, evalText: plus(p), mate: null };
  }

  function updatePanel() {
    if (!uiReady) return;
    if (!lastPos) {
      setStatus('Papan tidak ditemukan di halaman ini.');
      elMove.textContent = '';
      elBadge.style.display = 'none';
      elMeta.textContent = '';
      elSide.style.display = 'none';
      return;
    }
    const side = sideToMove(lastPos) === 'w' ? 'Putih' : 'Hitam';
    const fresh = !!(lastResult && pendingReq && lastResult.id === pendingReq.id);
    const dv = fresh ? displayVerdict(lastResult, lastPos) : null;
    const myName = dv ? (dv.my === 'w' ? 'Putih' : 'Hitam') : (ourColor(lastPos) === 'w' ? 'Putih' : 'Hitam');
    const oppName = myName === 'Putih' ? 'Hitam' : 'Putih';
    if (lastError) {
      setStatus('Engine error: ' + lastError);
    } else if (!engineReady) {
      setStatus('Memuat Stockfish...');
    } else if (!dv) {
      setStatus('Menganalisa... (giliran ' + side + ')');
    } else {
      const who = dv.evalText === '?' ? '' : `Eval ${dv.evalText} · ` + (dv.myTurn ? `giliranmu (${myName})` : `lawan jalan (${oppName})`);
      setStatus('Stockfish lokal · ' + who);
    }

    if (dv) {
      const san = lastResult.san || lastResult.uci || '?';
      elMove.textContent = dv.myTurn ? ((dv.winning ? '★ ' : '') + san) : ('Lawan: ' + san);
      elBadge.className = badgeClass(dv.verdict);
      elBadge.style.display = 'inline-block';
      elBadge.textContent = dv.verdict + (dv.mate !== null && dv.mate > 0 ? ` (mate ${dv.mate})` : '');
      const src = lastPos.source === 'moves' ? 'riwayat langkah' : 'papan';
      const pv = lastResult.pv ? ` · pv ${lastResult.pv}` : '';
      elMeta.textContent = `depth ${lastResult.depth ?? '?'}${pv} · baca ${src} · ${lastPos.site === 'chesscom' ? 'chess.com' : 'lichess'}`;
    } else if (lastPos) {
      elMove.textContent = '· · ·';
      elBadge.style.display = 'none';
      elMeta.textContent = 'Menunggu hasil analisa...';
    }

    // manual turn toggle only useful when the page doesn't give a reliable turn (no clocks / move list)
    const showSide = lastPos.source === 'board' && lastPos.moves.length === 0;
    elSide.style.display = showSide ? 'inline-block' : 'none';
    elSide.textContent = 'Giliran: ' + side;
    elSide.classList.toggle('active', !!manualTurn);
  }

  // ---------------------------------------------------------------- analysis
  function requestAnalysis(pos) {
    if (!engineReady) { ensureEngine(); updatePanel(); return; }
    const id = SESSION_ID + '-' + (++reqSeq);
    let fen = pos.fen;
    if (manualTurn) {
      const parts = fen.split(' ');
      parts[1] = manualTurn;
      fen = parts.join(' ');
    }
    pendingReq = { id, fen };
    lastResult = null;
    updatePanel();
    sendToEngine({
      type: 'analyze',
      id,
      fen,
      depth: settings.depth,
      movetime: settings.movetime,
      minPawns: settings.minPawns,
    });
  }

  // ------------------------------------------------------------------- tick
  function tick() {
    buildUi();
    const pos = readPosition();
    if (!pos) {
      if (lastPos) {
        lastPos = null;
        lastKey = '';
        lastResult = null;
        pendingReq = null;
      }
      updatePanel();
      return;
    }
    const placement = pos.fen.split(' ')[0];
    if (placement !== lastPlacement) {
      lastPlacement = placement;
      manualTurn = null;
    }
    const turn = sideToMove(pos);
    const key = pos.fen + '|' + turn;
    if (key !== lastKey) {
      lastKey = key;
      lastPos = pos;
      lastPos.turn = turn;
      if (settings.visible) requestAnalysis(pos);
      else updatePanel();
    } else {
      lastPos.board = pos.board;
      lastPos.flipped = pos.flipped;
    }
  }

  // ------------------------------------------------------------------ arrow
  function drawArrowFrame() {
    if (!elCanvas) return;
    const dpr = window.devicePixelRatio || 1;
    const w = window.innerWidth;
    const h = window.innerHeight;
    const pw = Math.max(1, Math.round(w * dpr));
    const ph = Math.max(1, Math.round(h * dpr));
    if (elCanvas.width !== pw || elCanvas.height !== ph) {
      elCanvas.width = pw;
      elCanvas.height = ph;
      elCanvas.style.width = w + 'px';
      elCanvas.style.height = h + 'px';
    }
    const ctx = elCanvas.getContext('2d');
    if (!ctx) return;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);

    if (!settings.visible || !settings.showArrow || !lastPos || !lastResult || !pendingReq) return;
    if (lastResult.id !== pendingReq.id) return;
    const uci = lastResult.uci;
    if (!uci || uci.length < 4 || uci === '(none)') return;
    const board = lastPos.board;
    if (!board || !board.isConnected) return;
    const rect = board.getBoundingClientRect();
    if (rect.width < 40 || rect.height < 40) return;
    if (rect.bottom < 0 || rect.top > h || rect.right < 0 || rect.left > w) return;

    const flip = !!lastPos.flipped;
    const square = rect.width / 8;
    const centerOf = (sq) => {
      const file = sq.charCodeAt(0) - 97;
      const rank = Number(sq[1]) - 1;
      const vx = flip ? 7 - file : file;
      const vy = flip ? rank : 7 - rank;
      return {
        x: rect.left + (vx + 0.5) * square,
        y: rect.top + (vy + 0.5) * square,
      };
    };
    const a = centerOf(uci.slice(0, 2));
    const b = centerOf(uci.slice(2, 4));
    const dx = b.x - a.x;
    const dy = b.y - a.y;
    const len = Math.hypot(dx, dy) || 1;
    const ux = dx / len;
    const uy = dy / len;
    const headLen = Math.max(10, square * 0.32);
    const headW = Math.max(8, square * 0.26);
    const shaftEndX = b.x - ux * headLen * 0.85;
    const shaftEndY = b.y - uy * headLen * 0.85;
    const startX = a.x + ux * square * 0.6;
    const startY = a.y + uy * square * 0.6;
    const dv = displayVerdict(lastResult, lastPos);
    const color = dv.myTurn
      ? (dv.winning ? '#22c55e' : (dv.verdict === 'KALAH' || dv.verdict === 'TERTEKAN') ? '#f87171' : '#38bdf8')
      : ARROW_GRAY;

    const draw = (stroke, lw, alpha) => {
      ctx.save();
      ctx.globalAlpha = alpha;
      ctx.strokeStyle = stroke;
      ctx.fillStyle = stroke;
      ctx.lineWidth = lw;
      ctx.lineCap = 'round';
      ctx.beginPath();
      ctx.moveTo(startX, startY);
      ctx.lineTo(shaftEndX, shaftEndY);
      ctx.stroke();
      // arrowhead
      const px = -uy;
      const py = ux;
      ctx.beginPath();
      ctx.moveTo(b.x - ux * headLen * 0.1, b.y - uy * headLen * 0.1);
      ctx.lineTo(shaftEndX + px * headW * 0.5, shaftEndY + py * headW * 0.5);
      ctx.lineTo(shaftEndX - px * headW * 0.5, shaftEndY - py * headW * 0.5);
      ctx.closePath();
      ctx.fill();
      ctx.restore();
    };

    const lw = Math.max(5, square * 0.14);
    draw('rgba(0,0,0,.55)', lw + 4, 0.85);
    draw(color, lw, 0.9);
  }

  function startArrowLoop() {
    if (rafOn) return;
    rafOn = true;
    const loop = () => {
      drawArrowFrame();
      window.requestAnimationFrame(loop);
    };
    window.requestAnimationFrame(loop);
  }

  // ----------------------------------------------------------- engine replay
  // The offscreen engine page replays SAN moves with chess.js and returns an exact FEN
  // (castling rights, en passant, side to move) when the replay matches the board we read.
  function resolveExactFen(pos) {
    return new Promise((resolve) => {
      if (!engineReady || !pos.moves || pos.moves.length < 1) return resolve(null);
      const id = SESSION_ID + 'r' + (++resolveSeq);
      resolveWaiters.set(id, resolve);
      sendToEngine({ type: 'resolve', id, moves: pos.moves, gridKey: pos.gridKey });
      setTimeout(() => {
        if (resolveWaiters.has(id)) {
          resolveWaiters.delete(id);
          resolve(null);
        }
      }, 1500);
    });
  }

  // Patch requestAnalysis to try exact FEN replay before asking engine
  const originalRequestAnalysis = requestAnalysis;
  requestAnalysis = function (pos) {
    if (!engineReady) { ensureEngine(); updatePanel(); return; }
    if (pos.moves && pos.moves.length > 0) {
      const localKey = lastKey;
      resolveExactFen(pos).then((exactFen) => {
        if (lastKey !== localKey) return; // position changed while resolving
        if (exactFen) {
          pos.fen = exactFen;
          pos.source = 'moves';
          pos.turn = exactFen.split(' ')[1] === 'b' ? 'b' : 'w';
        }
        originalRequestAnalysis(pos);
      });
    } else {
      originalRequestAnalysis(pos);
    }
  };

  // ---------------------------------------------------------------- startup
  ensureEngine();
  buildUi();
  setInterval(tick, 450);
  tick();
})();
