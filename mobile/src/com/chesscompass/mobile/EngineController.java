package com.chesscompass.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the bundled Stockfish 16 binary (libstockfish.so, NNUE embedded) and talks UCI.
 * One search at a time: a new request while searching sends "stop" and is queued as
 * pending; when "bestmove" arrives for the old search, the pending one starts at once.
 */
public class EngineController {
    public static final String TAG = "ChessCompass";

    public static class Request {
        public String key;
        public String fen;
        public int depth;
        public long movetime;
        public Request(String key, String fen, int depth, long movetime) {
            this.key = key; this.fen = fen; this.depth = depth; this.movetime = movetime;
        }
    }

    public static class Result {
        public String key;
        public String bestmove;
        public String error;
        public int depth;
        public int scoreType; // 0 = cp, 1 = mate
        public int scoreValue;
        public boolean hasScore;
        public long nodes;
        public long timeMs;
        public final List<String> pv = new ArrayList<String>();
        public final List<Candidate> candidates = new ArrayList<Candidate>();
    }

    /** One MultiPV line: rank 1 = best move, rank 2/3 = alternatives for Mode Aman. */
    public static class Candidate {
        public int rank = 1;
        public String move;      // first move of pv (UCI)
        public int depth;
        public int scoreType;    // 0 = cp, 1 = mate (POV = side to move)
        public int scoreValue;
        public boolean hasScore;
        public long nodes;
        public long timeMs;
        public final List<String> pv = new ArrayList<String>();
    }

    public interface Listener { void onResult(Result r); }

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Process proc;
    private BufferedWriter writer;
    private Thread readerThread;
    private volatile boolean ready = false;
    private volatile boolean dead = false;
    private volatile boolean destroyed = false;

    // Engine protocol state (accessed only on the main thread).
    private Request current;
    private Result acc;
    private Request pending;
    private Request queued;
    private long searchStart;

    public EngineController(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    public synchronized void start() {
        if (proc != null || destroyed) return;
        ready = false;
        dead = false;
        try {
            File bin = new File(ctx.getApplicationInfo().nativeLibraryDir, "libstockfish.so");
            if (!bin.exists()) {
                postError(null, "libstockfish.so tidak ada di " + bin.getParent());
                dead = true;
                return;
            }
            ProcessBuilder pb = new ProcessBuilder(bin.getAbsolutePath());
            pb.directory(ctx.getFilesDir());
            pb.redirectErrorStream(true);
            proc = pb.start();
            writer = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), "UTF-8"));
            final BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), "UTF-8"));
            readerThread = new Thread(new Runnable() {
                @Override public void run() { readLoop(br); }
            }, "stockfish-reader");
            readerThread.setDaemon(true);
            readerThread.start();
            sendRaw("uci");
        } catch (Throwable t) {
            dead = true;
            ready = false;
            proc = null;
            postError(null, "gagal start engine: " + t.getMessage());
        }
    }

    public boolean isReady() { return ready && !dead && proc != null; }

    private void readLoop(BufferedReader br) {
        try {
            String line;
            while ((line = br.readLine()) != null) {
                final String l = line;
                main.post(new Runnable() {
                    @Override public void run() { if (!destroyed) handleLine(l); }
                });
            }
        } catch (Throwable ignored) {}
        if (!destroyed) {
            main.post(new Runnable() {
                @Override public void run() {
                    if (destroyed) return;
                    dead = true;
                    ready = false;
                    if (current != null) {
                        Result failed = acc;
                        Request done = current;
                        current = null;
                        acc = null;
                        pending = null;
                        if (failed == null) failed = new Result();
                        failed.key = done.key;
                        failed.error = "engine berhenti";
                        listener.onResult(failed);
                    }
                }
            });
        }
    }

    private void handleLine(String line) {
        if (line.startsWith("uciok")) {
            sendRaw("setoption name Threads value 1");
            sendRaw("setoption name Hash value 16");
            sendRaw("setoption name MultiPV value 3");
            sendRaw("isready");
        } else if (line.startsWith("readyok")) {
            ready = true;
            dead = false;
            if (queued != null) {
                Request q = queued;
                queued = null;
                if (current == null) startRequest(q);
                else { pending = q; sendRaw("stop"); }
            }
        } else if (line.startsWith("info depth ")) {
            if (current != null && acc != null) parseInfo(line);
        } else if (line.startsWith("bestmove")) {
            if (current == null) return;
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 2 && !"(none)".equals(parts[1])) acc.bestmove = parts[1];
            if (acc.timeMs <= 0) acc.timeMs = System.currentTimeMillis() - searchStart;
            Candidate top = findCandidate(acc, 1);
            if (top == null && acc.bestmove != null) {
                top = new Candidate();
                top.rank = 1;
                top.move = acc.bestmove;
                top.depth = acc.depth;
                top.scoreType = acc.scoreType;
                top.scoreValue = acc.scoreValue;
                top.hasScore = acc.hasScore;
                top.nodes = acc.nodes;
                top.timeMs = acc.timeMs;
                top.pv.addAll(acc.pv);
                acc.candidates.add(top);
            } else if (top != null && top.move == null && acc.bestmove != null) {
                top.move = acc.bestmove;
            }
            Result r = acc;
            Request done = current;
            current = null;
            acc = null;
            r.key = done.key;
            if (r.bestmove == null) r.error = "bestmove kosong";
            listener.onResult(r);
            if (pending != null) {
                Request p = pending;
                pending = null;
                startRequest(p);
            }
        } else if (line.contains("NNUE evaluation using")) {
            Log.i(TAG, line.trim());
        }
    }

    private static Candidate findCandidate(Result r, int rank) {
        for (Candidate c : r.candidates) if (c.rank == rank) return c;
        return null;
    }

    private void parseInfo(String line) {
        String[] p = line.trim().split("\\s+");
        int depth = 0, rank = 1, scoreType = 0, scoreValue = 0;
        boolean hasScore = false;
        long nodes = 0, time = 0;
        List<String> pv = null;
        for (int i = 1; i < p.length; i++) {
            String tok = p[i];
            try {
                if ("depth".equals(tok) && i + 1 < p.length) {
                    depth = Math.max(depth, Integer.parseInt(p[i + 1]));
                } else if ("multipv".equals(tok) && i + 1 < p.length) {
                    rank = Math.max(1, Integer.parseInt(p[i + 1]));
                } else if ("score".equals(tok) && i + 2 < p.length) {
                    String kind = p[i + 1], val = p[i + 2];
                    int v = Integer.parseInt(val);
                    if ("cp".equals(kind)) { scoreType = 0; scoreValue = v; hasScore = true; }
                    else if ("mate".equals(kind)) { scoreType = 1; scoreValue = v; hasScore = true; }
                } else if ("nodes".equals(tok) && i + 1 < p.length) {
                    nodes = Long.parseLong(p[i + 1]);
                } else if ("time".equals(tok) && i + 1 < p.length) {
                    time = Long.parseLong(p[i + 1]);
                } else if ("pv".equals(tok)) {
                    pv = new ArrayList<String>();
                    for (int j = i + 1; j < p.length; j++) pv.add(p[j]);
                    break;
                }
            } catch (NumberFormatException ignored) {}
        }
        if (pv == null || pv.isEmpty()) return; // only lines with a move list are useful

        Candidate c = findCandidate(acc, rank);
        if (c == null) {
            c = new Candidate();
            c.rank = rank;
            acc.candidates.add(c);
        }
        c.pv.clear();
        c.pv.addAll(pv);
        c.move = pv.get(0);
        if (depth > 0) c.depth = depth;
        if (hasScore) { c.scoreType = scoreType; c.scoreValue = scoreValue; c.hasScore = true; }
        if (nodes > 0) c.nodes = nodes;
        if (time > 0) c.timeMs = time;

        if (rank == 1) {
            acc.pv.clear();
            acc.pv.addAll(pv);
            if (depth > 0) acc.depth = Math.max(acc.depth, depth);
            if (hasScore) { acc.scoreType = scoreType; acc.scoreValue = scoreValue; acc.hasScore = true; }
            if (nodes > 0) acc.nodes = nodes;
            if (time > 0) acc.timeMs = time;
        }
    }

    private void startRequest(Request req) {
        current = req;
        acc = new Result();
        searchStart = System.currentTimeMillis();
        sendRaw("position fen " + req.fen);
        StringBuilder go = new StringBuilder("go");
        if (req.depth > 0) go.append(" depth ").append(req.depth);
        if (req.movetime > 0) go.append(" movetime ").append(req.movetime);
        sendRaw(go.toString());
    }

    /** Called on main thread whenever the board position changes. */
    public void analyze(Request req) {
        if (destroyed) return;
        if (proc == null || dead) {
            cleanup();
            start();
        }
        if (!ready) {
            queued = req;
            return;
        }
        if (current != null) {
            pending = req;
            sendRaw("stop");
        } else {
            startRequest(req);
        }
    }

    /** Cancel waiting analyses and stop current search (result may still arrive; caller ignores it). */
    public void stop() {
        pending = null;
        queued = null;
        if (current != null) sendRaw("stop");
    }

    private synchronized void sendRaw(String cmd) {
        if (writer == null) return;
        try {
            writer.write(cmd);
            writer.write('\n');
            writer.flush();
        } catch (Throwable t) {
            dead = true;
        }
    }

    private void postError(final String key, final String msg) {
        main.post(new Runnable() {
            @Override public void run() {
                if (destroyed) return;
                Result r = new Result();
                r.key = key;
                r.error = msg;
                listener.onResult(r);
            }
        });
    }

    private void cleanup() {
        try { if (writer != null) writer.close(); } catch (Throwable ignored) {}
        try { if (proc != null) proc.destroy(); } catch (Throwable ignored) {}
        proc = null;
        writer = null;
        ready = false;
        dead = false;
        current = null;
        pending = null;
        acc = null;
    }

    public void destroy() {
        destroyed = true;
        try { sendRaw("quit"); } catch (Throwable ignored) {}
        try { if (writer != null) writer.close(); } catch (Throwable ignored) {}
        try { if (proc != null) proc.destroy(); } catch (Throwable ignored) {}
        proc = null;
        writer = null;
        ready = false;
    }
}
