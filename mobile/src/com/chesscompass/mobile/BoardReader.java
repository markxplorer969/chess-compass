package com.chesscompass.mobile;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Side;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the chess.com Android board from the accessibility tree.
 *
 * In a game (BotGameActivityV2 / GameActivity etc.) every square is a View with a
 * contentDescription such as "Putih Pion di e2", "Hitam Kuda di b8" or "a6, kosong".
 * The words are localized (46 locales extracted from APK strings.xml into LocaleTable).
 * Move list SAN tokens (TextViews like "e4", "Nf3", "O-O") are replayed with chesslib
 * to recover castling rights, en passant square and side to move exactly; if the
 * move list is missing/unreadable we fall back to the board position with inferred
 * castling rights and a board-diff turn tracker.
 */
public class BoardReader {

    public static final class ReadResult {
        public char[] board = new char[64];   // index = file + rank*8 (a1=0, h8=63)
        public Rect[] rects = new Rect[64];   // screen-coordinate bounds of each square
        public String placement;              // FEN piece placement
        public String fen;                    // full FEN used for Stockfish
        public boolean whiteToMove;
        public String source;                 // "riwayat langkah" / "papan"
        public String boardKey;               // unique key = fen
        public int ply = -1;                  // number of plies if known from move list
        public boolean whiteAtBottom;         // bottom side of the board = our color
    }

    private static final class ANode {
        final AccessibilityNodeInfo node;
        final Rect rect;
        final CharSequence text;
        final CharSequence desc;
        final boolean clickable;
        final boolean inClickable;
        ANode(AccessibilityNodeInfo n, Rect r, CharSequence t, CharSequence d, boolean c, boolean pc) {
            node = n; rect = r; text = t; desc = d; clickable = c; inClickable = pc;
        }
    }

    private static final class SqParse {
        int sq;
        char piece; // 0 empty
    }

    private static final class SanToken {
        final String text;
        final float x, y;
        SanToken(String t, float x, float y) { this.text = t; this.x = x; this.y = y; }
    }

    // chess.com's move list exposes lowercase SAN in accessibility (e.g. "nf3", "bb5", "o-o").
    private static final Pattern SAN = Pattern.compile(
            "^(?:[O0]-[O0](?:-[O0])?|[KQRBN][a-h]?[1-8]?x?[a-h][1-8]|[a-h](?:x[a-h])?[1-8](?:=[QRBN])?)[+#]?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COORD = Pattern.compile("(?<![a-z0-9])([a-h][1-8])(?![a-z0-9])");
    private static final Pattern TOKEN_SPLIT = Pattern.compile("[\\s,.;:()\\[\\]!?/\"'«»]+");

    private char[] lastBoard;
    private boolean lastWhiteToMove = true;
    private final LinkedHashMap<String, Boolean> history = new LinkedHashMap<String, Boolean>(32, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 120;
        }
    };

    public void reset() {
        lastBoard = null;
        lastWhiteToMove = true;
        history.clear();
    }

    /** Returns null if the tree does not currently contain a full, valid chess board. */
    public ReadResult read(AccessibilityNodeInfo root) {
        if (root == null) return null;
        List<ANode> nodes = new ArrayList<ANode>(160);
        collect(root, nodes, false, 0);
        if (nodes.isEmpty()) return null;

        SqParse[] sqInfo = new SqParse[64];
        long[] sqArea = new long[64];
        Rect[] rects = new Rect[64];
        int[] nodeSq = new int[64];

        for (ANode an : nodes) {
            if (!an.node.isVisibleToUser()) continue;
            if (an.desc == null) continue;
            Rect rc = an.rect;
            int w = rc.width(), h = rc.height();
            if (w < 24 || h < 24 || w > 320 || h > 320) continue;
            float ratio = (float) w / (float) h;
            if (ratio < 0.55f || ratio > 1.8f) continue;
            SqParse sp = parseSquareDesc(an.desc.toString());
            if (sp == null) continue;
            long area = (long) w * h;
            if (sqInfo[sp.sq] == null || area < sqArea[sp.sq]) {
                sqInfo[sp.sq] = sp;
                sqArea[sp.sq] = area;
                rects[sp.sq] = new Rect(rc);
            }
        }
        for (int i = 0; i < 64; i++) {
            if (sqInfo[i] == null) return null;
        }

        // Geometry check: squares must form a proper 8x8 grid.
        float[] xByFile = new float[8];
        float[] yByRank = new float[8];
        boolean[] fSet = new boolean[8];
        boolean[] rSet = new boolean[8];
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (int f = 0; f < 8; f++) {
            for (int r = 0; r < 8; r++) {
                Rect rc = rects[f + r * 8];
                float cx = rc.exactCenterX(), cy = rc.exactCenterY();
                if (!fSet[f]) { xByFile[f] = cx; fSet[f] = true; }
                else if (Math.abs(xByFile[f] - cx) > 8f) return null;
                if (!rSet[r]) { yByRank[r] = cy; rSet[r] = true; }
                else if (Math.abs(yByRank[r] - cy) > 8f) return null;
                left = Math.min(left, rc.left); top = Math.min(top, rc.top);
                right = Math.max(right, rc.right); bottom = Math.max(bottom, rc.bottom);
            }
        }
        if (!uniformSpacing(xByFile) || !uniformSpacing(yByRank)) return null;
        Rect boardRect = new Rect(left, top, right, bottom);
        // Our pieces are always at the bottom: compare a1 vs a8 vertical position.
        boolean whiteAtBottom = rects[0].exactCenterY() > rects[56].exactCenterY();

        char[] board = new char[64];
        int wKings = 0, bKings = 0, wPieces = 0, bPieces = 0;
        for (int i = 0; i < 64; i++) {
            SqParse sp = sqInfo[i];
            char pc = sp.piece;
            if (pc == 0) continue;
            boolean white = Character.isUpperCase(pc);
            if (white) wPieces++; else bPieces++;
            if (pc == 'K') wKings++;
            if (pc == 'k') bKings++;
            board[i] = pc;
        }
        if (wKings != 1 || bKings != 1 || wPieces > 16 || bPieces > 16) return null;

        String placement = placementOf(board);
        List<String> sans = extractSan(nodes, boardRect);

        ReadResult res = new ReadResult();
        res.board = board;
        res.rects = rects;
        res.placement = placement;

        String replayFen = null;
        if (!sans.isEmpty()) {
            replayFen = ChessUtil.replaySan(sans);
            if (!placementMatches(replayFen, placement) && sans.size() > 1) {
                // Right-to-left horizontal move list (e.g. Arabic UI): try reversed order.
                float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                for (SanToken t : lastTokens) { minY = Math.min(minY, t.y); maxY = Math.max(maxY, t.y); }
                if (maxY - minY < 24f) {
                    List<String> rev = new ArrayList<String>(sans);
                    Collections.reverse(rev);
                    String r2 = ChessUtil.replaySan(rev);
                    if (placementMatches(r2, placement)) {
                        replayFen = r2;
                        sans = rev;
                    }
                }
            }
        }

        boolean whiteToMove;
        String fen;
        String source;
        int ply = -1;

        if (placementMatches(replayFen, placement)) {
            try {
                Board rb = new Board();
                rb.loadFromFen(replayFen);
                String rp = rb.getFen().split(" ")[0];
                if (rp.equals(placement)) {
                    fen = rb.getFen();
                    whiteToMove = rb.getSideToMove() == Side.WHITE;
                    source = "riwayat langkah";
                    ply = sans.size();
                } else {
                    replayFen = null;
                    fen = null; source = null; whiteToMove = true;
                }
            } catch (Throwable t) {
                replayFen = null;
                fen = null; source = null; whiteToMove = true;
            }
        } else {
            replayFen = null;
            fen = null; source = null; whiteToMove = true;
        }

        if (replayFen == null || fen == null) {
            Boolean known = history.get(placement);
            if (known != null) {
                whiteToMove = known;
            } else if (lastBoard != null) {
                int arrW = 0, arrB = 0;
                for (int i = 0; i < 64; i++) {
                    char nowPc = board[i], wasPc = lastBoard[i];
                    if (nowPc == wasPc || nowPc == 0) continue;
                    if (Character.isUpperCase(nowPc)) arrW++; else arrB++;
                }
                if (arrW > arrB) whiteToMove = false;       // White just moved
                else if (arrB > arrW) whiteToMove = true;   // Black just moved
                else whiteToMove = lastWhiteToMove;         // ambiguous (e.g. undo) -> keep
            } else {
                // First observation without any move list (e.g. puzzle / custom FEN):
                // the side at the bottom of the board is the player to move.
                whiteToMove = whiteAtBottom;
            }
            String castling = inferCastling(board);
            String ep = inferEp(board, lastBoard);
            fen = placement + " " + (whiteToMove ? "w" : "b") + " " + castling + " " + ep + " 0 1";
            source = "papan";
        }

        res.fen = fen;
        res.whiteToMove = whiteToMove;
        res.source = source;
        res.ply = ply;
        res.boardKey = fen;
        res.whiteAtBottom = whiteAtBottom;

        history.put(placement, whiteToMove);
        lastBoard = board.clone();
        lastWhiteToMove = whiteToMove;
        return res;
    }

    // Kept from the last extractSan() call so the RTL check can inspect token rows.
    private List<SanToken> lastTokens = new ArrayList<SanToken>();

    private static boolean placementMatches(String fen, String placement) {
        if (fen == null || fen.isEmpty()) return false;
        int sp = fen.indexOf(' ');
        String p = sp >= 0 ? fen.substring(0, sp) : fen;
        return p.equals(placement);
    }

    private static boolean uniformSpacing(float[] v) {
        double[] d = new double[7];
        double sum = 0;
        for (int i = 0; i < 7; i++) {
            d[i] = v[i + 1] - v[i];
            if (d[i] == 0) return false;
            sum += Math.abs(d[i]);
        }
        double avg = sum / 7.0;
        if (avg < 20.0) return false;
        for (int i = 0; i < 7; i++) {
            if (Math.signum(d[i]) != Math.signum(d[0])) return false;
            double ad = Math.abs(d[i]);
            if (ad < avg * 0.65 || ad > avg * 1.35) return false;
        }
        return true;
    }

    private static void collect(AccessibilityNodeInfo n, List<ANode> out, boolean parentClickable, int depth) {
        if (n == null || depth > 80) return;
        Rect r = new Rect();
        try { n.getBoundsInScreen(r); } catch (Throwable ignored) {}
        boolean clickable = false;
        try { clickable = n.isClickable(); } catch (Throwable ignored) {}
        out.add(new ANode(n, r, n.getText(), n.getContentDescription(), clickable, parentClickable || clickable));
        int cnt = 0;
        try { cnt = n.getChildCount(); } catch (Throwable ignored) {}
        for (int i = 0; i < cnt; i++) {
            AccessibilityNodeInfo c = null;
            try { c = n.getChild(i); } catch (Throwable ignored) {}
            if (c != null) collect(c, out, parentClickable || clickable, depth + 1);
        }
    }

    private static int squareIndex(String token) {
        if (token == null || token.length() != 2) return -1;
        char f = token.charAt(0), r = token.charAt(1);
        if (f < 'a' || f > 'h' || r < '1' || r > '8') return -1;
        return (f - 'a') + (r - '1') * 8;
    }

    private static SqParse parseSquareDesc(String desc) {
        if (desc == null) return null;
        String raw = desc.trim();
        if (raw.isEmpty() || raw.length() > 90) return null;
        String low = raw.toLowerCase(Locale.ROOT);

        int sq = -1;
        int coords = 0;
        String color = null, piece = null;

        String[] tokens = TOKEN_SPLIT.split(low);
        for (String t : tokens) {
            if (t.isEmpty()) continue;
            int idx = squareIndex(t);
            if (idx >= 0) {
                coords++;
                if (sq < 0) sq = idx;
                continue;
            }
            if (color == null) {
                String c = LocaleTable.COLOR.get(t);
                if (c != null) { color = c; continue; }
            }
            if (piece == null) {
                String p = LocaleTable.PIECE.get(t);
                if (p != null) { piece = p; continue; }
            }
        }

        if (sq < 0 || coords != 1) {
            // Fallback for punctuation/no-space scripts.
            Matcher m = COORD.matcher(low);
            int found = -1, n = 0;
            while (m.find()) {
                n++;
                found = squareIndex(m.group(1));
            }
            if (n != 1) return null;
            sq = found;
            if (color == null) {
                for (Map.Entry<String, String> e : LocaleTable.COLOR.entrySet()) {
                    if (low.contains(e.getKey())) { color = e.getValue(); break; }
                }
            }
            if (piece == null) {
                for (Map.Entry<String, String> e : LocaleTable.PIECE.entrySet()) {
                    if (low.contains(e.getKey())) { piece = e.getValue(); break; }
                }
            }
        }

        if (sq < 0) return null;
        char pc = 0;
        if (color == null && piece == null) {
            pc = 0;
        } else if (color != null && piece != null) {
            char letter = piece.charAt(0);
            pc = color.equals("w") ? Character.toUpperCase(letter) : letter;
        } else {
            return null; // incomplete label, not a square description
        }
        SqParse sp = new SqParse();
        sp.sq = sq;
        sp.piece = pc;
        return sp;
    }

    private List<String> extractSan(List<ANode> nodes, Rect boardRect) {
        List<SanToken> toks = new ArrayList<SanToken>();
        for (ANode an : nodes) {
            if (an.text == null) continue;
            try { if (!an.node.isVisibleToUser()) continue; } catch (Throwable ignored) {}
            String t = an.text.toString().trim();
            if (t.length() < 2 || t.length() > 9) continue;
            String clean = t.replaceAll("[!?]+$", "");
            if (!SAN.matcher(clean).matches()) continue;
            clean = canonicalSan(clean);
            if (Rect.intersects(boardRect, an.rect)) continue;
            if (an.rect.width() <= 0 || an.rect.height() <= 0) continue;
            toks.add(new SanToken(clean, an.rect.exactCenterX(), an.rect.exactCenterY()));
        }
        Collections.sort(toks, new Comparator<SanToken>() {
            @Override
            public int compare(SanToken a, SanToken b) {
                int ra = Math.round(a.y / 18f), rb = Math.round(b.y / 18f);
                if (ra != rb) return Integer.compare(ra, rb);
                return Float.compare(a.x, b.x);
            }
        });
        List<SanToken> dedup = new ArrayList<SanToken>(toks.size());
        for (SanToken t : toks) {
            SanToken prev = dedup.isEmpty() ? null : dedup.get(dedup.size() - 1);
            if (prev != null && prev.text.equals(t.text)
                    && Math.abs(prev.x - t.x) < 18f && Math.abs(prev.y - t.y) < 18f) continue;
            dedup.add(t);
            if (dedup.size() >= 500) break;
        }
        lastTokens = dedup;
        List<String> out = new ArrayList<String>(dedup.size());
        for (SanToken t : dedup) out.add(t.text);
        return out;
    }

    /** Normalize "nf3"/"O-O" style tokens to chesslib's SAN casing ("Nf3", "e8=Q"). */
    private static String canonicalSan(String s) {
        String t = s.toLowerCase(Locale.ROOT).replace('0', 'o');
        if (t.startsWith("o-o")) {
            return t.replace('o', 'O');
        }
        if (t.length() > 0 && "kqrbn".indexOf(t.charAt(0)) >= 0) {
            t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        }
        int eq = t.indexOf('=');
        if (eq >= 0 && eq + 1 < t.length()) {
            t = t.substring(0, eq + 1) + Character.toUpperCase(t.charAt(eq + 1)) + t.substring(eq + 2);
        }
        return t;
    }

    private static String placementOf(char[] board) {
        StringBuilder sb = new StringBuilder(72);
        for (int r = 7; r >= 0; r--) {
            int empty = 0;
            for (int f = 0; f < 8; f++) {
                char pc = board[f + r * 8];
                if (pc == 0) {
                    empty++;
                } else {
                    if (empty > 0) { sb.append(empty); empty = 0; }
                    sb.append(pc);
                }
            }
            if (empty > 0) sb.append(empty);
            if (r > 0) sb.append('/');
        }
        return sb.toString();
    }

    private static String inferCastling(char[] b) {
        StringBuilder sb = new StringBuilder(4);
        if (b[4] == 'K') {               // e1 king
            if (b[7] == 'R') sb.append('K');   // h1 rook
            if (b[0] == 'R') sb.append('Q');   // a1 rook
        }
        if (b[60] == 'k') {              // e8 king
            if (b[63] == 'r') sb.append('k');  // h8 rook
            if (b[56] == 'r') sb.append('q');  // a8 rook
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    private static String inferEp(char[] b, char[] prev) {
        if (prev == null) return "-";
        for (int f = 0; f < 8; f++) {
            if (prev[f + 8] == 'P' && b[f + 8] == 0 && prev[f + 24] == 0 && b[f + 24] == 'P') {
                return squareName(f, 2); // white double push -> ep target on rank 3 (index rank 2)
            }
            if (prev[f + 48] == 'p' && b[f + 48] == 0 && prev[f + 32] == 0 && b[f + 32] == 'p') {
                return squareName(f, 5); // black double push -> ep target on rank 6 (index rank 5)
            }
        }
        return "-";
    }

    private static String squareName(int file, int rankIdx) {
        return "" + (char) ('a' + file) + (char) ('1' + rankIdx);
    }
}
