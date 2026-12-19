package com.chesscompass.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Floating panel (touchable, draggable) + full-screen arrow overlay (touch-through). */
public class OverlayController {

    public interface Host {
        void onPresetCycle();
        void onSafeCycle();
    }

    public static class UiResult {
        public String san;
        public String uci;
        public String pvLine;
        public Verdict.Info verdict;
        public int depth;
        public boolean whiteToMove;
        public boolean myTurn;         // side at the bottom of the board is to move
        public boolean myColorWhite;   // our color = bottom side
        public BoardReader.ReadResult board;
        public String appLabel;
        public long elapsedMs;
    }

    private final Context ctx;
    private final WindowManager wm;
    private final Host host;
    private final SharedPreferences prefs;

    private final ArrowView arrowView;
    private final LinearLayout panel;
    private final WindowManager.LayoutParams arrowLp;
    private final WindowManager.LayoutParams panelLp;

    private final View dot;
    private final LinearLayout headerRow;
    private final TextView titleView;
    private final TextView collapseBtn;
    private final LinearLayout collapsedRow;
    private final TextView expandBtn;
    private final TextView shortMove;
    private final LinearLayout content;
    private final TextView moveText;
    private final TextView badgeText;
    private final TextView evalText;
    private final TextView metaText;
    private final TextView presetBtn;
    private final TextView safeBtn;

    private boolean arrowAdded = false;
    private boolean panelAdded = false;
    private boolean collapsed = false;
    private String appLabel = "chess.com";

    public OverlayController(Context ctx, Host host) {
        this.ctx = ctx;
        this.host = host;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        this.prefs = Prefs.get(ctx);

        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int sw = dm.widthPixels, sh = dm.heightPixels;

        arrowView = new ArrowView(ctx);
        arrowLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        arrowLp.gravity = Gravity.TOP | Gravity.START;
        arrowLp.x = 0;
        arrowLp.y = 0;
        // Android 12+ blocks touches through non-touchable overlays whose obscuring
        // opacity is > 0.8; keep the arrow layer slightly under that so board taps
        // always reach chess.com.
        arrowLp.alpha = 0.79f;

        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(10), dp(12), dp(11));
        panel.setBackground(roundBg(0xF214181D, 16, 0x33FFFFFF, 1));
        panel.setElevation(dp(10));
        panel.setMinimumWidth(dp(248));

        // Header (drag handle): dot + title + collapse button
        headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        dot = new View(ctx);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.rightMargin = dp(6);
        dot.setBackground(circleBg(0xFFF59E0B));
        headerRow.addView(dot, dotLp);

        titleView = new TextView(ctx);
        titleView.setText("♞  CHESS COMPASS");
        titleView.setTextColor(0xFFA7B0BC);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        headerRow.addView(titleView, titleLp);

        collapseBtn = new TextView(ctx);
        collapseBtn.setText("–");
        collapseBtn.setTextColor(0xFFCBD5E1);
        collapseBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        collapseBtn.setGravity(Gravity.CENTER);
        collapseBtn.setPadding(dp(8), 0, dp(4), dp(2));
        collapseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setCollapsed(true, true); }
        });
        headerRow.addView(collapseBtn, new LinearLayout.LayoutParams(dp(30), dp(28)));
        panel.addView(headerRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Collapsed row (small knob + short move)
        collapsedRow = new LinearLayout(ctx);
        collapsedRow.setOrientation(LinearLayout.HORIZONTAL);
        collapsedRow.setGravity(Gravity.CENTER_VERTICAL);
        collapsedRow.setVisibility(View.GONE);
        expandBtn = new TextView(ctx);
        expandBtn.setText("♞");
        expandBtn.setTextColor(0xFF22C55E);
        expandBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        expandBtn.setGravity(Gravity.CENTER);
        expandBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setCollapsed(false, true); }
        });
        collapsedRow.addView(expandBtn, new LinearLayout.LayoutParams(dp(36), dp(36)));
        shortMove = new TextView(ctx);
        shortMove.setTextColor(0xFFF8FAFC);
        shortMove.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        shortMove.setTypeface(Typeface.DEFAULT_BOLD);
        shortMove.setPadding(dp(4), 0, dp(4), 0);
        collapsedRow.addView(shortMove, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        panel.addView(collapsedRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Main content
        content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(3), 0, 0);

        moveText = new TextView(ctx);
        moveText.setText("Mencari papan...");
        moveText.setTextColor(0xFFF8FAFC);
        moveText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        moveText.setTypeface(Typeface.DEFAULT_BOLD);
        moveText.setSingleLine(true);
        moveText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        content.addView(moveText, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout badgeRow = new LinearLayout(ctx);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        badgeRow.setPadding(0, dp(5), 0, 0);

        badgeText = new TextView(ctx);
        badgeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        badgeText.setTypeface(Typeface.DEFAULT_BOLD);
        badgeText.setPadding(dp(7), dp(2), dp(7), dp(2));
        badgeText.setVisibility(View.GONE);
        badgeRow.addView(badgeText, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        evalText = new TextView(ctx);
        evalText.setTextColor(0xFFCBD5E1);
        evalText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        evalText.setPadding(dp(8), 0, 0, 0);
        evalText.setSingleLine(true);
        evalText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams evalLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        badgeRow.addView(evalText, evalLp);
        content.addView(badgeRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        metaText = new TextView(ctx);
        metaText.setTextColor(0xFF94A3B8);
        metaText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        metaText.setPadding(0, dp(5), 0, 0);
        metaText.setMaxLines(2);
        metaText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        metaText.setLineSpacing(0f, 1.08f);
        content.addView(metaText, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout footer = new LinearLayout(ctx);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(0, dp(8), 0, 0);

        presetBtn = new TextView(ctx);
        presetBtn.setTextColor(0xFFE2E8F0);
        presetBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        presetBtn.setTypeface(Typeface.DEFAULT_BOLD);
        presetBtn.setGravity(Gravity.CENTER);
        presetBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        presetBtn.setBackground(roundBg(0xFF262A35, 8, 0x1AFFFFFF, 1));
        presetBtn.setText(Prefs.presetLabel(Prefs.preset(ctx)));
        presetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.onPresetCycle(); }
        });
        footer.addView(presetBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        safeBtn = new TextView(ctx);
        safeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        safeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        safeBtn.setGravity(Gravity.CENTER);
        safeBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        safeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.onSafeCycle(); }
        });
        LinearLayout.LayoutParams safeLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        safeLp.leftMargin = dp(6);
        footer.addView(safeBtn, safeLp);
        updateSafeLabel();

        TextView dragHint = new TextView(ctx);
        dragHint.setText("geser");
        dragHint.setTextColor(0xFF64748B);
        dragHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        dragHint.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hintLp.leftMargin = dp(8);
        footer.addView(dragHint, hintLp);

        content.addView(footer, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        panel.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        panelLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        boolean hasSaved = prefs.contains(Prefs.KEY_PANEL_X) && prefs.contains(Prefs.KEY_PANEL_Y);
        panelLp.x = hasSaved ? prefs.getInt(Prefs.KEY_PANEL_X, 0) : Math.max(0, sw - dp(300) - dp(12));
        panelLp.y = hasSaved ? prefs.getInt(Prefs.KEY_PANEL_Y, 0) : dp(46);
        collapsed = prefs.getBoolean(Prefs.KEY_COLLAPSED, false);

        if (Build.VERSION.SDK_INT >= 28) {
            arrowLp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            panelLp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        attachDrag(headerRow);
        attachDrag(collapsedRow);
        attachDrag(titleView);

        presetBtn.setVisibility(View.VISIBLE);
        applyCollapsed();
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    private GradientDrawable roundBg(int fill, float radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(Math.max(1, dp(strokeDp)), strokeColor);
        return g;
    }

    private GradientDrawable circleBg(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        return g;
    }

    private void attachDrag(View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        startX = panelLp.x; startY = panelLp.y; moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = Math.round(e.getRawX() - downX), dy = Math.round(e.getRawY() - downY);
                        if (!moved && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) moved = true;
                        if (moved) {
                            panelLp.x = startX + dx;
                            panelLp.y = startY + dy;
                            clampPanelPos();
                            try { if (panelAdded) wm.updateViewLayout(panel, panelLp); } catch (Throwable ignored) {}
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (moved) {
                            prefs.edit().putInt(Prefs.KEY_PANEL_X, panelLp.x).putInt(Prefs.KEY_PANEL_Y, panelLp.y).apply();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void clampPanelPos() {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int sw = dm.widthPixels, sh = dm.heightPixels;
        int w = panel.getWidth() > 0 ? panel.getWidth() : dp(270);
        int h = panel.getHeight() > 0 ? panel.getHeight() : dp(180);
        int maxX = Math.max(0, sw - Math.min(w, sw));
        int maxY = Math.max(0, sh - Math.min(h, sh));
        panelLp.x = Math.max(0, Math.min(panelLp.x, maxX));
        panelLp.y = Math.max(0, Math.min(panelLp.y, maxY));
    }

    private void setCollapsed(boolean c, boolean persist) {
        collapsed = c;
        if (persist) prefs.edit().putBoolean(Prefs.KEY_COLLAPSED, c).apply();
        applyCollapsed();
    }

    private void applyCollapsed() {
        if (collapsed) {
            headerRow.setVisibility(View.GONE);
            content.setVisibility(View.GONE);
            collapsedRow.setVisibility(View.VISIBLE);
            panel.setPadding(dp(6), dp(4), dp(10), dp(4));
        } else {
            collapsedRow.setVisibility(View.GONE);
            headerRow.setVisibility(View.VISIBLE);
            content.setVisibility(View.VISIBLE);
            panel.setPadding(dp(12), dp(10), dp(12), dp(11));
        }
        if (panelAdded) {
            try { wm.updateViewLayout(panel, panelLp); } catch (Throwable ignored) {}
        }
    }

    /** Ensure both windows are attached. Returns true if the panel is on screen. */
    private boolean ensureAdded() {
        if (!arrowAdded) {
            try { wm.addView(arrowView, arrowLp); arrowAdded = true; } catch (Throwable t) { arrowAdded = false; }
        }
        if (!panelAdded) {
            clampPanelPos();
            try {
                wm.addView(panel, panelLp);
                panelAdded = true;
                applyCollapsed();
            } catch (Throwable t) { panelAdded = false; }
        }
        return panelAdded;
    }

    public boolean isShowing() { return panelAdded; }

    public void hideAll() {
        if (panelAdded) {
            try { wm.removeView(panel); } catch (Throwable ignored) {}
            panelAdded = false;
        }
        if (arrowAdded) {
            try { wm.removeView(arrowView); } catch (Throwable ignored) {}
            arrowAdded = false;
        }
        arrowView.clearArrow();
    }

    public void updatePresetLabel() {
        presetBtn.setText(Prefs.presetLabel(Prefs.preset(ctx)));
    }

    public void updateSafeLabel() {
        boolean on = Prefs.safeMode(ctx);
        safeBtn.setText(on ? "Aman: ON" : "Aman: OFF");
        safeBtn.setTextColor(on ? 0xFF86EFAC : 0xFFCBD5E1);
        safeBtn.setBackground(roundBg(on ? 0xFF14321F : 0xFF262A35, 8, on ? 0x5534D399 : 0x1AFFFFFF, 1));
    }

    private void setBadge(String text, int color) {
        if (text == null || text.isEmpty()) {
            badgeText.setVisibility(View.GONE);
        } else {
            badgeText.setVisibility(View.VISIBLE);
            badgeText.setText(text);
            badgeText.setTextColor(color);
            badgeText.setBackground(roundBg((color & 0x00FFFFFF) | 0x33000000, 6, (color & 0x00FFFFFF) | 0x59000000, 1));
        }
    }

    private void setDot(int color) {
        dot.setBackground(circleBg(color));
    }

    public void showWaiting(String label) {
        appLabel = label;
        if (!ensureAdded()) return;
        arrowView.clearArrow();
        setDot(0xFFF59E0B);
        moveText.setText("Mencari papan...");
        setBadge(null, 0);
        evalText.setText("");
        metaText.setText("Buka halaman permainan di " + label + ".");
        shortMove.setText("...");
        expandBtn.setTextColor(0xFFF59E0B);
    }

    public void setAnalyzing(BoardReader.ReadResult r) {
        if (!ensureAdded()) return;
        arrowView.clearArrow();
        setDot(0xFF38BDF8);
        moveText.setText("Menghitung...");
        boolean myTurn = (r.whiteToMove == r.whiteAtBottom);
        String side = r.whiteToMove ? "PUTIH" : "HITAM";
        setBadge(myTurn ? "GILIRANMU · " + side : "LAWAN JALAN · " + side, 0xFFCBD5E1);
        evalText.setText("");
        StringBuilder m = new StringBuilder();
        m.append("sumber: ").append(r.source);
        if (r.ply >= 0) m.append(" · ply ").append(r.ply);
        m.append(" · bawah = ").append(r.whiteAtBottom ? "Putih (kita)" : "Hitam (kita)");
        if (Prefs.safeMode(ctx) && myTurn) m.append(" · aman");
        metaText.setText(m.toString());
        shortMove.setText("...");
        expandBtn.setTextColor(0xFF38BDF8);
    }

    public void showResult(UiResult u) {
        if (!ensureAdded()) return;
        Verdict.Info v = u.verdict;
        int color = v.color;
        int arrowColor = u.myTurn ? color : 0xFF94A3B8; // grey arrow = opponent's expected move
        setDot(color);
        String san = u.san != null ? u.san : u.uci;
        String move = u.myTurn ? ((v.winning ? "★ " : "") + san) : ("Lawan: " + san);
        moveText.setText(move);
        setBadge(v.badge, color);
        String who = u.myColorWhite ? "Putih" : "Hitam";
        String opp = u.myColorWhite ? "Hitam" : "Putih";
        evalText.setText("Eval " + v.evalText + (u.myTurn ? " · giliranmu (" + who + ")" : " · lawan jalan (" + opp + ")"));
        StringBuilder m = new StringBuilder();
        m.append("depth ").append(u.depth);
        if (u.pvLine != null && !u.pvLine.isEmpty()) m.append(" · pv ").append(u.pvLine);
        m.append(" · ").append(u.board.source).append(" · ").append(u.appLabel);
        if (Prefs.safeMode(ctx) && u.myTurn) m.append(" · aman");
        metaText.setText(m.toString());
        shortMove.setText(move);
        expandBtn.setTextColor(arrowColor);

        // Arrow overlay
        arrowView.clearArrow();
        if (u.uci != null && u.uci.length() >= 4 && u.board != null) {
            int fi = (u.uci.charAt(0) - 'a') + (u.uci.charAt(1) - '1') * 8;
            int ti = (u.uci.charAt(2) - 'a') + (u.uci.charAt(3) - '1') * 8;
            if (u.uci.charAt(2) >= 'a' && u.uci.charAt(2) <= 'h' && u.uci.charAt(3) >= '1' && u.uci.charAt(3) <= '8'
                    && u.uci.charAt(0) >= 'a' && u.uci.charAt(0) <= 'h' && u.uci.charAt(1) >= '1' && u.uci.charAt(1) <= '8') {
                Rect from = u.board.rects[fi], to = u.board.rects[ti];
                if (from != null && to != null) arrowView.setArrow(from, to, arrowColor);
            }
        }
    }

    public void showError(String msg) {
        if (!ensureAdded()) return;
        arrowView.clearArrow();
        setDot(0xFFF87171);
        moveText.setText("Engine error");
        setBadge("ERROR", 0xFFF87171);
        evalText.setText("");
        metaText.setText(msg == null ? "?" : msg.length() > 180 ? msg.substring(0, 180) : msg);
        shortMove.setText("error");
        expandBtn.setTextColor(0xFFF87171);
    }

    /** Full-screen translucent arrow layer. */
    private static class ArrowView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private Rect from, to;
        private int color = 0xFF22C55E;
        private boolean visible = false;

        ArrowView(Context c) {
            super(c);
            fill.setStyle(Paint.Style.FILL);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setColor(0x99000000);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            setBackgroundColor(Color.TRANSPARENT);
        }

        void setArrow(Rect from, Rect to, int color) {
            this.from = new Rect(from);
            this.to = new Rect(to);
            this.color = color;
            this.visible = true;
            fill.setColor(color);
            stroke.setStrokeWidth(Math.max(2f, Math.min(from.width(), from.height()) * 0.05f));
            invalidate();
        }

        void clearArrow() {
            visible = false;
            from = null;
            to = null;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!visible || from == null || to == null) return;
            float sx = from.exactCenterX(), sy = from.exactCenterY();
            float tx = to.exactCenterX(), ty = to.exactCenterY();
            float dx = tx - sx, dy = ty - sy;
            float len = (float) Math.hypot(dx, dy);
            if (len < 2f) return;
            float ux = dx / len, uy = dy / len;
            float sq = Math.min(from.width(), from.height());
            float startInset = sq * 0.18f;
            float endInset = sq * 0.12f;
            float headLen = Math.max(sq * 0.36f, 20f);
            float headW = Math.max(sq * 0.30f, 18f);
            float shaftW = Math.max(sq * 0.11f, 7f);
            float ax = sx + ux * startInset, ay = sy + uy * startInset;
            float bx = tx - ux * endInset, by = ty - uy * endInset;
            if (len < startInset + endInset + 4f) { ax = sx; ay = sy; bx = tx; by = ty; }
            if (headLen > len * 0.6f) { headLen = len * 0.55f; headW = Math.max(sq * 0.22f, 14f); }
            float baseX = bx - ux * headLen, baseY = by - uy * headLen;
            float px = -uy, py = ux;
            path.reset();
            path.moveTo(ax + px * shaftW / 2f, ay + py * shaftW / 2f);
            path.lineTo(baseX + px * shaftW / 2f, baseY + py * shaftW / 2f);
            path.lineTo(baseX + px * headW / 2f, baseY + py * headW / 2f);
            path.lineTo(bx, by);
            path.lineTo(baseX - px * headW / 2f, baseY - py * headW / 2f);
            path.lineTo(baseX - px * shaftW / 2f, baseY - py * shaftW / 2f);
            path.lineTo(ax - px * shaftW / 2f, ay - py * shaftW / 2f);
            path.close();
            canvas.drawPath(path, stroke);
            canvas.drawPath(path, fill);
        }
    }
}
