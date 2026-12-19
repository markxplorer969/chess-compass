package com.chesscompass.mobile;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/** Setup screen: permissions, engine preset, and an offline mate-in-1 self test. */
public class MainActivity extends Activity {

    private static final int BG = 0xFF0E1116;
    private static final int CARD = 0xFF151A21;
    private static final int TEXT = 0xFFF1F5F9;
    private static final int MUTED = 0xFF94A3B8;
    private static final int GREEN = 0xFF22C55E;
    private static final int AMBER = 0xFFF59E0B;
    private static final int BORDER = 0x1FFFFFFF;

    private TextView chipOverlay, chipAccess, testResult;
    private TextView[] presetButtons = new TextView[3];
    private TextView presetHint;
    private TextView safeToggle;
    private EngineController testEngine;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int contentW = Math.min((int) (dm.widthPixels * 0.92f), dp(620));
        int sidePad = Math.max(dp(14), (dm.widthPixels - contentW) / 2);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(sidePad, dp(22), sidePad, dp(28));

        // Title block
        TextView title = tv("♞  Chess Compass", 27, TEXT, true);
        root.addView(title);
        TextView sub = tv("Stockfish 16 lokal · overlay untuk APK chess.com · offline", 13, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(16));
        root.addView(sub);

        // Step 1: overlay permission
        LinearLayout c1 = card();
        c1.addView(tv("LANGKAH 1 · IZIN OVERLAY", 11, MUTED, true));
        c1.addView(spacer(6));
        c1.addView(tv("Izinkan Chess Compass tampil di atas aplikasi lain supaya panel dan panah bisa muncul di papan.", 13, TEXT, false));
        c1.addView(spacer(10));
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        chipOverlay = chip("BELUM", AMBER);
        r1.addView(chipOverlay);
        r1.addView(spaceWeight());
        TextView b1 = btn("Buka izin overlay", true);
        b1.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                } catch (Throwable t) {
                    try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
                    catch (Throwable ignored) {}
                }
            }
        });
        r1.addView(b1);
        c1.addView(r1);
        root.addView(c1);

        // Step 2: accessibility service
        LinearLayout c2 = card();
        c2.addView(tv("LANGKAH 2 · SERVICE AKSESIBILITAS", 11, MUTED, true));
        c2.addView(spacer(6));
        c2.addView(tv("Aktifkan “Papan Bantuan” (Chess Compass) di menu Aksesibilitas / Accessibility. Service ini membaca label kotak papan chess.com, bukan layar, jadi tidak perlu screenshot.\nAndroid 13+: kalau Papan Bantuan abu-abu/tidak bisa diaktifkan (aplikasi sideload), buka Info aplikasi → tombol ⋮ kanan atas → Izinkan pengaturan terbatas, lalu aktifkan lagi.", 13, TEXT, false));
        c2.addView(spacer(10));
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setGravity(Gravity.CENTER_VERTICAL);
        chipAccess = chip("BELUM", AMBER);
        r2.addView(chipAccess);
        r2.addView(spaceWeight());
        TextView b2 = btn("Buka Aksesibilitas", false);
        b2.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                catch (Throwable ignored) {}
            }
        });
        r2.addView(b2);
        c2.addView(r2);
        root.addView(c2);

        // Preset card
        LinearLayout c3 = card();
        c3.addView(tv("KEKUATAN ENGINE", 11, MUTED, true));
        c3.addView(spacer(8));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            presetButtons[i] = new TextView(this);
            presetButtons[i].setText(Prefs.PRESET_NAMES[i]);
            presetButtons[i].setGravity(Gravity.CENTER);
            presetButtons[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            presetButtons[i].setTypeface(Typeface.DEFAULT_BOLD);
            presetButtons[i].setPadding(dp(6), dp(10), dp(6), dp(10));
            presetButtons[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Prefs.setPreset(MainActivity.this, idx);
                    updatePresetUi();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            row.addView(presetButtons[i], lp);
        }
        c3.addView(row);
        presetHint = tv("", 12, MUTED, false);
        presetHint.setPadding(0, dp(8), 0, 0);
        c3.addView(presetHint);
        root.addView(c3);

        // Safe mode card (anti-deteksi)
        LinearLayout cSafe = card();
        cSafe.addView(tv("MODE AMAN (ANTI-DETEKSI)", 11, MUTED, true));
        cSafe.addView(spacer(6));
        cSafe.addView(tv("Bikin main mirip manusia: engine hitung 3 langkah terbaik, sesekali (28%) ambil langkah ke-2/ke-3 yang tetap kuat, dan panah baru muncul setelah jeda pikir 2,2–6 detik. Matikan kalau mau langkah engine murni tanpa jeda.", 13, TEXT, false));
        cSafe.addView(spacer(10));
        safeToggle = btn("", false);
        safeToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Prefs.setSafeMode(MainActivity.this, !Prefs.safeMode(MainActivity.this));
                updateSafeUi();
            }
        });
        cSafe.addView(safeToggle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(cSafe);

        // Test card
        LinearLayout c4 = card();
        c4.addView(tv("TES ENGINE", 11, MUTED, true));
        c4.addView(spacer(6));
        c4.addView(tv("Cek cepat tanpa chess.com: posisi mate-in-1 (Ra8#). Kalau hasilnya muncul, engine di HP sudah benar.", 13, TEXT, false));
        c4.addView(spacer(10));
        TextView b4 = btn("Tes Engine (mate 1)", false);
        b4.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runEngineTest(); }
        });
        c4.addView(b4, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        testResult = tv("", 13, TEXT, false);
        testResult.setPadding(0, dp(10), 0, 0);
        testResult.setLineSpacing(0f, 1.15f);
        c4.addView(testResult);
        root.addView(c4);

        // How-to card
        LinearLayout c5 = card();
        c5.addView(tv("CARA PAKAI", 11, MUTED, true));
        c5.addView(spacer(6));
        c5.addView(tv(
                "1. Aktifkan dua izin di atas (cukup sekali).\n" +
                "2. Buka chess.com, main vs bot / live / puzzle. Panel + panah muncul otomatis tiap langkah.\n" +
                "3. Panah = langkah terbaik Stockfish untuk pemain yang sedang jalan. Hijau = PASTI MENANG, biru = UNGGUL/SEIMBANG, merah = TERTEKAN/KALAH.\n" +
                "4. Geser panel lewat header-nya; tombol – menyusutkan jadi koin ♞. Tombol Cepat/Normal/Dalam mengganti kekuatan engine. Tombol Aman: ON/OFF di panel = mode anti-deteksi (variasi langkah + jeda pikir).\n" +
                "5. Kalau HP mematikan service: matikan optimasi baterai untuk Chess Compass dan izinkan autostart (khusus merek tertentu).\n" +
                "6. Mode Aman cuma bikin pola main lebih mirip manusia; tetap main wajar (jangan tiap game, jangan selalu menang telak) supaya tidak dicurigai.",
                13, TEXT, false));
        root.addView(c5);

        TextView foot = tv("Tanpa izin INTERNET: papan dan hasil analisa tidak dikirim ke mana pun.", 11, MUTED, false);
        foot.setPadding(0, dp(2), 0, 0);
        root.addView(foot);

        scroll.addView(root);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        updatePresetUi();
        updateSafeUi();
    }

    @Override
    protected void onDestroy() {
        if (testEngine != null) { testEngine.destroy(); testEngine = null; }
        super.onDestroy();
    }

    private void refreshStatus() {
        boolean ov = Settings.canDrawOverlays(this);
        setChip(chipOverlay, ov ? "AKTIF" : "BELUM", ov ? GREEN : AMBER);
        boolean acc = isAccessibilityEnabled();
        setChip(chipAccess, acc ? "AKTIF" : "BELUM", acc ? GREEN : AMBER);
    }

    private boolean isAccessibilityEnabled() {
        try {
            ComponentName cn = new ComponentName(this, ChessAccessibilityService.class);
            String flat = cn.flattenToString();
            String shortFlat = cn.flattenToShortString();
            String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled != null) {
                for (String s : enabled.split(":")) {
                    if (s.equalsIgnoreCase(flat) || s.equalsIgnoreCase(shortFlat)) return true;
                    ComponentName c = ComponentName.unflattenFromString(s);
                    if (c != null && c.getPackageName().equals(getPackageName())
                            && c.getClassName().equals(ChessAccessibilityService.class.getName())) return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void updatePresetUi() {
        int p = Prefs.preset(this);
        for (int i = 0; i < 3; i++) {
            boolean active = i == p;
            presetButtons[i].setTextColor(active ? 0xFF052E16 : 0xFFE2E8F0);
            presetButtons[i].setBackground(roundBg(active ? GREEN : 0xFF242A34, 10, active ? GREEN : 0x33FFFFFF, 1));
        }
        presetHint.setText(Prefs.PRESET_HINT[p] + " per langkah · tersimpan otomatis");
    }

    private void updateSafeUi() {
        boolean on = Prefs.safeMode(this);
        safeToggle.setText(on ? "Mode Aman: ON" : "Mode Aman: OFF");
        safeToggle.setTextColor(on ? 0xFF052E16 : 0xFFE2E8F0);
        safeToggle.setBackground(roundBg(on ? GREEN : 0xFF242A34, 10, on ? GREEN : 0x33FFFFFF, 1));
    }

    private void runEngineTest() {
        if (testEngine != null) { testEngine.destroy(); testEngine = null; }
        final int preset = Prefs.preset(this);
        testResult.setTextColor(MUTED);
        testResult.setText("Menghitung dengan Stockfish (" + Prefs.PRESET_NAMES[preset] + ")...");
        final EngineController eng = new EngineController(this, new EngineController.Listener() {
            @Override public void onResult(EngineController.Result r) {
                if (r.error != null) {
                    testResult.setTextColor(0xFFFF8A8A);
                    testResult.setText("Engine error: " + r.error);
                    return;
                }
                String fen = "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1";
                Verdict.Info v = Verdict.of(r.scoreType, r.scoreValue, r.hasScore);
                String san = ChessUtil.bestMoveToSan(fen, r.bestmove);
                String msg = String.format(Locale.US, "%s · %s · depth %d · %d nodes · %.2f dtk",
                        san, v.badge, r.depth, r.nodes, r.timeMs / 1000.0);
                testResult.setTextColor(v.color);
                testResult.setText(msg);
            }
        });
        testEngine = eng;
        eng.start();
        eng.analyze(new EngineController.Request("test", "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1",
                Prefs.PRESET_DEPTH[preset], Prefs.PRESET_TIME[preset]));
    }

    // ---------- small UI helpers ----------

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0f, 1.12f);
        return t;
    }

    private View spacer(int dpY) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(dpY)));
        return v;
    }

    private View spaceWeight() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, dp(1), 1f));
        return v;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(roundBg(CARD, 16, BORDER, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView chip(String text, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(9), dp(4), dp(9), dp(4));
        t.setBackground(roundBg((color & 0x00FFFFFF) | 0x33000000, 7, (color & 0x00FFFFFF) | 0x59000000, 1));
        return t;
    }

    private void setChip(TextView t, String text, int color) {
        t.setText(text);
        t.setTextColor(color);
        t.setBackground(roundBg((color & 0x00FFFFFF) | 0x33000000, 7, (color & 0x00FFFFFF) | 0x59000000, 1));
    }

    private TextView btn(String text, boolean primary) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(9), dp(14), dp(9));
        if (primary) {
            b.setTextColor(0xFF052E16);
            b.setBackground(roundBg(GREEN, 10, GREEN, 1));
        } else {
            b.setTextColor(0xFFE2E8F0);
            b.setBackground(roundBg(0xFF262A35, 10, 0x33FFFFFF, 1));
        }
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private GradientDrawable roundBg(int fill, float radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(Math.max(1, dp(strokeDp)), strokeColor);
        return g;
    }
}
