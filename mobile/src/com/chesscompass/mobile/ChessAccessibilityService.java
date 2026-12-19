package com.chesscompass.mobile;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Watches chess.com's window, reads the board on every change, asks the local
 * Stockfish engine for the best move and forwards the result to the overlay.
 */
public class ChessAccessibilityService extends AccessibilityService implements OverlayController.Host {

    private static final Map<String, String> TARGETS = new HashMap<String, String>();
    static {
        TARGETS.put("com.chess", "chess.com");
        // Add more apps here once their accessibility tree is verified, e.g. lichess.
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final BoardReader reader = new BoardReader();
    private final Random rng = new Random();

    private OverlayController overlay;
    private EngineController engine;
    private SharedPreferences prefs;
    private SharedPreferences.OnSharedPreferenceChangeListener prefListener;

    private boolean readScheduled = false;
    private BoardReader.ReadResult currentResult;
    private String currentLabel = "chess.com";
    private String lastKey;
    private boolean waitingShown = false;
    private boolean engineErrorShown = false;

    private Runnable pendingShow;   // Mode Aman: hasil ditahan dulu selama jeda pikir
    private long analyzeStartMs;

    private final Runnable readRunnable = new Runnable() {
        @Override public void run() {
            readScheduled = false;
            doRead();
        }
    };

    private final Runnable hideIfNoBoard = new Runnable() {
        @Override public void run() {
            if (currentResult == null && overlay != null && overlay.isShowing()) {
                overlay.hideAll();
                waitingShown = false;
            }
        }
    };

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        prefs = Prefs.get(this);
        overlay = new OverlayController(this, this);
        overlay.updatePresetLabel();
        overlay.updateSafeLabel();
        engine = new EngineController(this, new EngineController.Listener() {
            @Override public void onResult(EngineController.Result r) {
                deliverResult(r);
            }
        });
        engine.start();
        prefListener = new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
                if (Prefs.KEY_PRESET.equals(key)) onPresetChanged();
                else if (Prefs.KEY_SAFE_MODE.equals(key)) onSafeChanged();
            }
        };
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        scheduleRead(300);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || overlay == null) return;
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            scheduleRead(180);
            return;
        }
        CharSequence pkg = event.getPackageName();
        if (pkg != null && TARGETS.containsKey(pkg.toString())) {
            scheduleRead(140);
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        cancelPendingShow();
        if (prefs != null && prefListener != null) {
            try { prefs.unregisterOnSharedPreferenceChangeListener(prefListener); } catch (Throwable ignored) {}
        }
        main.removeCallbacksAndMessages(null);
        if (engine != null) engine.destroy();
        if (overlay != null) overlay.hideAll();
        super.onDestroy();
    }

    private void scheduleRead(long delayMs) {
        if (readScheduled) return;
        readScheduled = true;
        main.postDelayed(readRunnable, delayMs);
    }

    private void doRead() {
        if (engine == null || overlay == null) return;
        main.removeCallbacks(readRunnable);
        readScheduled = false;
        AccessibilityNodeInfo root;
        try { root = getRootInActiveWindow(); } catch (Throwable t) { root = null; }
        String pkg = "";
        try {
            if (root != null && root.getPackageName() != null) pkg = root.getPackageName().toString();
        } catch (Throwable ignored) {}
        String label = TARGETS.get(pkg);
        if (label == null) {
            cancelPendingShow();
            if (overlay.isShowing()) overlay.hideAll();
            reader.reset();
            engine.stop();
            currentResult = null;
            lastKey = null;
            waitingShown = false;
            engineErrorShown = false;
            return;
        }
        currentLabel = label;
        BoardReader.ReadResult r = null;
        try { r = reader.read(root); } catch (Throwable t) { r = null; }
        if (r == null) {
            cancelPendingShow();
            currentResult = null;
            lastKey = null;
            engine.stop();
            if (overlay.isShowing() && !waitingShown) {
                overlay.showWaiting(label);
                waitingShown = true;
                main.removeCallbacks(hideIfNoBoard);
                main.postDelayed(hideIfNoBoard, 900);
            }
            // Keep probing while a chess app is foreground: transitions (resume, new
            // game, board render) do not always emit further accessibility events.
            main.removeCallbacks(readRunnable);
            readScheduled = true;
            main.postDelayed(readRunnable, 500);
            return;
        }
        waitingShown = false;
        if (r.boardKey.equals(lastKey) && currentResult != null) return;
        cancelPendingShow();
        currentResult = r;
        lastKey = r.boardKey;
        engineErrorShown = false;
        overlay.setAnalyzing(r);
        int preset = Prefs.preset(this);
        analyzeStartMs = System.currentTimeMillis();
        engine.analyze(new EngineController.Request(r.boardKey, r.fen, Prefs.PRESET_DEPTH[preset], Prefs.PRESET_TIME[preset]));
    }

    private void onPresetChanged() {
        if (overlay == null) return;
        overlay.updatePresetLabel();
        cancelPendingShow();
        if (engine != null && currentResult != null) {
            engineErrorShown = false;
            overlay.setAnalyzing(currentResult);
            int p = Prefs.preset(this);
            analyzeStartMs = System.currentTimeMillis();
            engine.analyze(new EngineController.Request(currentResult.boardKey, currentResult.fen, Prefs.PRESET_DEPTH[p], Prefs.PRESET_TIME[p]));
        }
    }

    private void onSafeChanged() {
        if (overlay == null) return;
        overlay.updateSafeLabel();
        cancelPendingShow();
        if (engine != null && currentResult != null) {
            engineErrorShown = false;
            overlay.setAnalyzing(currentResult);
            int p = Prefs.preset(this);
            analyzeStartMs = System.currentTimeMillis();
            engine.analyze(new EngineController.Request(currentResult.boardKey, currentResult.fen, Prefs.PRESET_DEPTH[p], Prefs.PRESET_TIME[p]));
        }
    }

    @Override
    public void onPresetCycle() {
        int next = (Prefs.preset(this) + 1) % 3;
        Prefs.setPreset(this, next); // preference listener -> onPresetChanged()
    }

    @Override
    public void onSafeCycle() {
        Prefs.setSafeMode(this, !Prefs.safeMode(this)); // preference listener -> onSafeChanged()
    }

    private void cancelPendingShow() {
        if (pendingShow != null) {
            main.removeCallbacks(pendingShow);
            pendingShow = null;
        }
    }

    private void scheduleShow(final OverlayController.UiResult ui, long delayMs) {
        cancelPendingShow();
        pendingShow = new Runnable() {
            @Override public void run() {
                pendingShow = null;
                if (overlay == null || currentResult == null || ui.board != currentResult) return;
                overlay.showResult(ui);
            }
        };
        main.postDelayed(pendingShow, Math.max(0, delayMs));
    }

    /** Mode Aman: pilih kandidat ke-2/ke-3 sesekali; null = tetap pakai langkah terbaik. */
    private EngineController.Candidate pickHumanCandidate(EngineController.Result res) {
        if (res.candidates == null || res.candidates.size() < 2) return null;
        List<EngineController.Candidate> cs = new ArrayList<EngineController.Candidate>();
        for (EngineController.Candidate c : res.candidates) {
            if (c != null && c.move != null && c.hasScore) cs.add(c);
        }
        if (cs.size() < 2) return null;
        Collections.sort(cs, new Comparator<EngineController.Candidate>() {
            @Override public int compare(EngineController.Candidate a, EngineController.Candidate b) {
                return a.rank - b.rank;
            }
        });
        int n = Math.min(3, cs.size());
        double[] vals = new double[n];
        boolean[] mates = new boolean[n];
        for (int i = 0; i < n; i++) {
            EngineController.Candidate c = cs.get(i);
            vals[i] = Humanizer.evalPawns(c.scoreType, c.scoreValue);
            mates[i] = (c.scoreType == 1);
        }
        int idx = Humanizer.pick(vals, mates, Humanizer.VARIETY, rng);
        return idx > 0 ? cs.get(idx) : null;
    }

    private OverlayController.UiResult buildUi(BoardReader.ReadResult cur, EngineController.Result res,
                                               EngineController.Candidate chosen, boolean myTurn) {
        String uci = chosen != null && chosen.move != null ? chosen.move : res.bestmove;
        int sType = res.scoreType, sVal = res.scoreValue;
        boolean hasScore = res.hasScore;
        int depth = res.depth;
        List<String> pvSrc = res.pv;
        if (chosen != null) {
            if (chosen.hasScore) { sType = chosen.scoreType; sVal = chosen.scoreValue; hasScore = true; }
            if (chosen.depth > 0) depth = chosen.depth;
            if (!chosen.pv.isEmpty()) pvSrc = chosen.pv;
        }
        // Our color = bottom side of the board. Stockfish's score is from the side
        // to move, so negate it when it is the opponent's turn to get our POV.
        int povValue = myTurn ? sVal : -sVal;
        Verdict.Info v = Verdict.of(sType, povValue, hasScore);
        String san = ChessUtil.bestMoveToSan(cur.fen, uci);
        StringBuilder pv = new StringBuilder();
        int n = 0;
        for (String m : pvSrc) {
            if (n >= 5) break;
            if (n > 0) pv.append(' ');
            pv.append(m);
            n++;
        }
        OverlayController.UiResult ui = new OverlayController.UiResult();
        ui.san = san;
        ui.uci = uci;
        ui.pvLine = pv.toString();
        ui.verdict = v;
        ui.depth = depth;
        ui.whiteToMove = cur.whiteToMove;
        ui.myTurn = myTurn;
        ui.myColorWhite = cur.whiteAtBottom;
        ui.board = cur;
        ui.appLabel = currentLabel;
        ui.elapsedMs = res.timeMs;
        return ui;
    }

    private void deliverResult(EngineController.Result res) {
        if (overlay == null || engine == null) return;
        if (res.key == null) {
            if (res.error != null) overlay.showError(res.error);
            return;
        }
        BoardReader.ReadResult cur = currentResult;
        if (cur == null || !res.key.equals(cur.boardKey)) return; // stale result
        if (res.error != null) {
            engineErrorShown = true;
            overlay.showError(res.error);
            return;
        }
        boolean myTurn = (cur.whiteToMove == cur.whiteAtBottom);
        boolean safe = Prefs.safeMode(this);
        EngineController.Candidate chosen = (safe && myTurn) ? pickHumanCandidate(res) : null;
        OverlayController.UiResult ui = buildUi(cur, res, chosen, myTurn);
        if (safe && myTurn) {
            long delay = Humanizer.remainingDelayMs(System.currentTimeMillis() - analyzeStartMs, rng);
            scheduleShow(ui, delay);
        } else {
            cancelPendingShow();
            overlay.showResult(ui);
        }
    }
}
