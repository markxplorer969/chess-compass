package com.chesscompass.mobile;

import java.util.Locale;

/** Same verdict logic/thresholds as the CLI and Chrome extension. */
public final class Verdict {
    public static final double MIN_PAWNS = 3.5;

    public static final class Info {
        public String verdict;   // PASTI MENANG / UNGGUL / SEIMBANG / TERTEKAN / KALAH
        public String badge;     // chip text, e.g. "PASTI MENANG (mate 1)"
        public String evalText;  // "+0.17" or "mate 1"
        public boolean winning;  // qualifies as PASTI MENANG
        public double pawns;
        public int color;        // ARGB for arrow + badge
    }

    public static Info of(int scoreType, int scoreValue, boolean hasScore) {
        Info info = new Info();
        info.pawns = 0;
        if (!hasScore) {
            info.verdict = "TIDAK DIKETAHUI";
            info.badge = info.verdict;
            info.evalText = "?";
            info.winning = false;
            info.color = 0xFF94A3B8;
            return info;
        }
        if (scoreType == 1) { // mate in N plies (UCI "score mate N"), POV = side to move
            int n = scoreValue;
            info.evalText = (n > 0 ? "mate " : n == 0 ? "mate " : "-mate ") + Math.abs(n);
            if (n > 0) {
                info.verdict = "PASTI MENANG";
                info.badge = "PASTI MENANG (mate " + n + ")";
                info.winning = true;
                info.color = 0xFF22C55E;
            } else if (n == 0) {
                info.verdict = "SEIMBANG";
                info.badge = info.verdict;
                info.winning = false;
                info.color = 0xFF38BDF8;
            } else {
                info.verdict = "KALAH";
                info.badge = info.verdict;
                info.winning = false;
                info.color = 0xFFF87171;
                info.pawns = -99;
            }
            return info;
        }
        double pawns = scoreValue / 100.0;
        info.pawns = pawns;
        info.evalText = String.format(Locale.US, "%+.2f", pawns);
        if (pawns >= MIN_PAWNS) {
            info.verdict = "PASTI MENANG";
            info.winning = true;
            info.color = 0xFF22C55E;
        } else if (pawns >= 1.2) {
            info.verdict = "UNGGUL";
            info.color = 0xFF38BDF8;
        } else if (pawns <= -MIN_PAWNS) {
            info.verdict = "KALAH";
            info.color = 0xFFF87171;
        } else if (pawns <= -1.2) {
            info.verdict = "TERTEKAN";
            info.color = 0xFFF87171;
        } else {
            info.verdict = "SEIMBANG";
            info.color = 0xFF38BDF8;
        }
        info.badge = info.verdict;
        return info;
    }

    private Verdict() {}
}
