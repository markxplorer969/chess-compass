package com.chesscompass.mobile;

import android.content.Context;
import android.content.SharedPreferences;

/** Shared settings between MainActivity, the overlay panel and the accessibility service. */
public final class Prefs {
    public static final String NAME = "cc_prefs";
    public static final String KEY_PRESET = "preset";       // 0 cepat, 1 normal, 2 dalam
    public static final String KEY_PANEL_X = "panel_x";
    public static final String KEY_PANEL_Y = "panel_y";
    public static final String KEY_COLLAPSED = "collapsed";
    public static final String KEY_SAFE_MODE = "safe_mode";   // mode aman: variasi langkah + jeda pikir

    public static final String[] PRESET_NAMES = {"Cepat", "Normal", "Dalam"};
    public static final int[] PRESET_DEPTH = {14, 18, 22};
    public static final int[] PRESET_TIME = {1200, 2500, 5000};
    public static final String[] PRESET_HINT = {"depth 14 · 1.2 dtk", "depth 18 · 2.5 dtk", "depth 22 · 5 dtk"};

    public static SharedPreferences get(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static int preset(Context c) {
        int p = get(c).getInt(KEY_PRESET, 1);
        return (p < 0 || p > 2) ? 1 : p;
    }

    public static void setPreset(Context c, int p) {
        if (p < 0 || p > 2) p = 1;
        get(c).edit().putInt(KEY_PRESET, p).apply();
    }

    public static String presetLabel(int p) {
        return PRESET_NAMES[Math.max(0, Math.min(2, p))] + " ▾";
    }

    public static boolean safeMode(Context c) {
        return get(c).getBoolean(KEY_SAFE_MODE, true);
    }

    public static void setSafeMode(Context c, boolean on) {
        get(c).edit().putBoolean(KEY_SAFE_MODE, on).apply();
    }

    private Prefs() {}
}
