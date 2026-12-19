package com.chesscompass.mobile;

import java.util.Random;

/**
 * Mode Aman (anti-deteksi): bikin main mirip manusia.
 *
 * - Variasi langkah: 28% kesempatan ambil kandidat ke-2/ke-3 dari MultiPV 3,
 *   asal kerugian eval-nya kecil (<= 0.45 pawn utk rank 2, <= 0.80 utk rank 3;
 *   lebih longgar kalau posisi sudah menang besar).
 * - Jeda pikir: hasil baru ditampilkan setelah total waktu pikir 2.2-6.0 detik
 *   (termasuk waktu engine), supaya tidak ada langkah kilat.
 * - Kalau posisi sedang kalah atau ada mate paksa, tetap pakai langkah terbaik.
 */
public final class Humanizer {
    public static final double VARIETY = 0.28;
    public static final long TARGET_MIN_MS = 2200;
    public static final long TARGET_SPAN_MS = 3800;
    public static final long MIN_DELAY_MS = 180;

    /** Eval dalam satuan pawn dari sudut pandang pemain yang jalan. */
    public static double evalPawns(int scoreType, int scoreValue) {
        if (scoreType == 1) { // mate in N ply
            return scoreValue > 0 ? 10000.0 - Math.abs(scoreValue) : -10000.0 + Math.abs(scoreValue);
        }
        return scoreValue / 100.0;
    }

    /**
     * values[] dan isMate[] urut ranking (index 0 = langkah terbaik).
     * Mengembalikan index kandidat yang dipilih (0 = tetap terbaik).
     */
    public static int pick(double[] values, boolean[] isMate, double variety, Random rng) {
        if (values == null || values.length <= 1) return 0;
        double best = values[0];
        if (best < -0.5) return 0;   // lagi kalah: pakai yang terbaik
        if (isMate[0]) return 0;     // jangan buang mate paksa
        double allow2 = best > 3.0 ? 0.9 : 0.45;
        double allow3 = best > 3.0 ? 1.6 : 0.80;
        int cand2 = values[1] >= best - allow2 ? 1 : -1;
        int cand3 = (values.length > 2 && values[2] >= best - allow3) ? 2 : -1;
        if (cand2 < 0 && cand3 < 0) return 0;
        if (rng.nextDouble() >= variety) return 0;
        if (cand2 >= 0 && cand3 >= 0) return rng.nextDouble() < 0.70 ? cand2 : cand3;
        return cand2 >= 0 ? cand2 : cand3;
    }

    /** Sisa waktu tunda (ms) supaya total waktu pikir mencapai target 2.2-6.0 detik. */
    public static long remainingDelayMs(long engineElapsedMs, Random rng) {
        long target = TARGET_MIN_MS + (long) (rng.nextDouble() * TARGET_SPAN_MS);
        long remaining = target - Math.max(0, engineElapsedMs);
        if (remaining < MIN_DELAY_MS) return MIN_DELAY_MS;
        return Math.min(remaining, TARGET_MIN_MS + TARGET_SPAN_MS);
    }

    private Humanizer() {}
}
