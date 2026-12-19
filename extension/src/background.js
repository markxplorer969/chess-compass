const SRC = 'chess-compass';
const OFFSCREEN_URL = 'src/offscreen.html';

let creating = null;

async function ensureOffscreen() {
  if (chrome.offscreen && typeof chrome.offscreen.hasDocument === 'function') {
    try {
      if (await chrome.offscreen.hasDocument()) return;
    } catch (e) { /* ignore */ }
  }
  if (creating) { await creating; return; }
  creating = chrome.offscreen.createDocument({
    url: OFFSCREEN_URL,
    reasons: ['WORKERS'],
    justification: 'Menjalankan Stockfish WASM lokal untuk analisa papan catur.',
  }).catch(() => {
    // document already exists
  }).finally(() => { creating = null; });
  await creating;
}

function relayToEngine(msg, tabId) {
  const out = { source: SRC, target: 'offscreen', tabId };
  if (msg.payload && typeof msg.payload === 'object') Object.assign(out, msg.payload);
  else Object.assign(out, msg);
  out.source = SRC;
  out.target = 'offscreen';
  out.tabId = tabId;
  chrome.runtime.sendMessage(out).catch(() => {});
}

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (!msg || msg.source !== SRC || msg.target !== 'background') return;

  if (msg.type === 'ensure-offscreen') {
    ensureOffscreen()
      .then(() => sendResponse({ ok: true }))
      .catch((e) => sendResponse({ ok: false, error: String((e && e.message) || e) }));
    return true;
  }

  if (msg.type === 'to-engine') {
    const tabId = sender.tab && typeof sender.tab.id === 'number' ? sender.tab.id : msg.tabId;
    ensureOffscreen()
      .then(() => {
        relayToEngine(msg, tabId);
        sendResponse({ ok: true });
      })
      .catch((e) => sendResponse({ ok: false, error: String((e && e.message) || e) }));
    return true;
  }

  if (msg.type === 'result' || msg.type === 'resolved' || msg.type === 'engine-error') {
    const tabId = msg.tabId;
    if (typeof tabId !== 'number') return;
    chrome.tabs.sendMessage(tabId, {
      source: SRC,
      target: 'content',
      type: msg.type,
      id: msg.id,
      fen: msg.fen,
      ok: msg.ok,
      uci: msg.uci,
      san: msg.san,
      score: msg.score,
      depth: msg.depth,
      pv: msg.pv,
      verdict: msg.verdict,
      winning: msg.winning,
      evalText: msg.evalText,
      evalPawns: msg.evalPawns,
      error: msg.error,
    }).catch(() => {});
  }
});
