package com.buffy.tapboost;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Shows one or more movable blue "boost boxes" over other apps.
 *
 * Tap inside a box -> when the finger lifts, the app sends N fast taps (default 2)
 * at the exact finger point.
 * Drag or hold inside a box -> the box opens and the touch goes to the game
 * (camera look, hold buttons).
 * Touches outside all boxes are never taken by the app.
 *
 * The boxes can be moved, resized, added and deleted, so you can build any shape and
 * keep the HUD free. LOCK hides the handles so the shape stays fixed.
 *
 * The taps are sent with the accessibility gesture API. Nothing on the screen is read.
 * Android cancels a held finger when the app sends a tap, so the app only sends taps
 * right after the finger on a box goes up.
 */
public class TapAccessibilityService extends AccessibilityService {
    // Length of one sent tap (ms).
    private static final long TAP_MS = 12;
    // Extra wait (ms) after a box is opened for touches, before the taps fly.
    private static final long LEAD_MS = 24;
    // Ignore box touches this soon after a boost (stops a loop if a sent tap hits a box).
    private static final long SELF_GUARD_MS = 150;
    // A finger that stays longer than this without moving counts as a hold.
    private static final long TAP_MAX_MS = 250;
    private static final int MAX_ZONES = 8;

    private WindowManager wm;
    private SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final ArrayList<Zone> zones = new ArrayList<Zone>();
    private LinearLayout dockView;
    private WindowManager.LayoutParams lpDock;
    private TextView addView;
    private TextView lockView;
    private int dockW, dockH, addW, lockW, dockGap, dockPad;

    private int slopPx;
    private int minZone;
    private int handleW, handleH;
    private boolean locked = false;
    private boolean boxesTouchable = true;
    private int lastScreenW = 0;
    private int lastScreenH = 0;

    private boolean gestureBusy = false;
    private long lastFireAt = 0;
    private long lastInjectEndAt = 0;

    private static final class Zone {
        int x, y, w, h;
        FrameLayout view;
        WindowManager.LayoutParams lp;
        TextView move, size, del;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = getSharedPreferences("tapboost", MODE_PRIVATE);
        buildOverlays();
        TapState.running = true;
        TapState.log("Accessibility service connected");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Not used. The service does not read screen content.
    }

    @Override
    public void onInterrupt() {
        restoreBoxes();
        TapState.log("Service interrupted");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (wm == null || zones.isEmpty()) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                repositionAll();
            }
        });
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private static int clampI(int v, int lo, int hi) {
        if (hi < lo) return lo;
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private GradientDrawable roundRect(int color, int radiusPx, int strokePx, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(radiusPx);
        g.setColor(color);
        if (strokePx > 0) g.setStroke(strokePx, strokeColor);
        return g;
    }

    /** Screen size for the current rotation (for example 960x540 in landscape). */
    private int[] screenSize() {
        try {
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (d != null) {
                Point p = new Point();
                d.getRealSize(p);
                if (p.x > 0 && p.y > 0) return new int[]{p.x, p.y};
            }
        } catch (Throwable ignored) {
        }
        if (Build.VERSION.SDK_INT >= 30) {
            Rect r = wm.getCurrentWindowMetrics().getBounds();
            return new int[]{r.width(), r.height()};
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private WindowManager.LayoutParams overlayParams(int w, int h, int extraFlags) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | extraFlags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        return lp;
    }

    // ---- Build ----

    private void buildOverlays() {
        slopPx = dp(10);
        minZone = dp(100);
        handleW = dp(56);
        handleH = dp(36);
        addW = dp(60);
        lockW = dp(72);
        dockGap = dp(5);
        dockPad = dp(4);
        dockW = addW + dockGap + lockW + dockPad * 2;
        dockH = dp(44);

        int[] sz = screenSize();
        int W = sz[0];
        int H = sz[1];
        lastScreenW = W;
        lastScreenH = H;
        locked = prefs.getBoolean("locked", false);

        ArrayList<int[]> rects = loadZones();
        if (rects.isEmpty()) {
            int w = Math.round(W * 0.52f);
            int h = Math.round(H * 0.60f);
            int x = W - w - dp(6);
            int y = Math.round(H * 0.14f);
            rects.add(new int[]{x, y, w, h});
        }
        for (int[] r : rects) {
            if (zones.size() >= MAX_ZONES) break;
            addZoneView(r[0], r[1], r[2], r[3]);
        }
        buildDock(W, H);
        boxesTouchable = true;
    }

    private void buildDock(int W, int H) {
        LinearLayout d = new LinearLayout(this);
        d.setOrientation(LinearLayout.HORIZONTAL);
        d.setGravity(Gravity.CENTER_VERTICAL);
        d.setBackground(roundRect(Color.parseColor("#E61F1F26"), dp(10), 0, 0));
        d.setPadding(dockPad, dockPad, dockPad, dockPad);

        addView = new TextView(this);
        addView.setText("ADD");
        addView.setTextColor(Color.WHITE);
        addView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        addView.setTypeface(Typeface.DEFAULT_BOLD);
        addView.setGravity(Gravity.CENTER);
        addView.setBackground(roundRect(Color.parseColor("#E62F6FE0"), dp(6), 0, 0));
        addView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addZone();
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(addW, dp(36));
        alp.rightMargin = dockGap;
        d.addView(addView, alp);

        lockView = new TextView(this);
        lockView.setTextColor(Color.WHITE);
        lockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        lockView.setTypeface(Typeface.DEFAULT_BOLD);
        lockView.setGravity(Gravity.CENTER);
        lockView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleLock();
            }
        });
        d.addView(lockView, new LinearLayout.LayoutParams(lockW, dp(36)));

        dockView = d;
        lpDock = overlayParams(dockW, dockH, 0);
        lpDock.x = Math.round((W - dockW) / 2f);
        lpDock.y = dp(4);
        wm.addView(dockView, lpDock);
        updateDockLook();
    }

    private void updateDockLook() {
        if (dockView == null) return;
        lockView.setText(locked ? "UNLOCK" : "LOCK");
        lockView.setBackground(roundRect(Color.parseColor(locked ? "#E62E9E5B" : "#E64A4A52"), dp(6), 0, 0));
        addView.setVisibility(locked ? View.GONE : View.VISIBLE);
        // Keep the pill centered while ADD is shown; when locked only UNLOCK is shown.
        int[] sz = screenSize();
        int shown = dockW;
        if (locked) shown = lockW + dockPad * 2;
        lpDock.x = Math.round((sz[0] - shown) / 2f);
        lpDock.width = shown;
        if (wm != null && dockView != null) {
            try {
                wm.updateViewLayout(dockView, lpDock);
            } catch (Throwable ignored) {
            }
        }
    }

    private TextView makeHandle(String text, String bgColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundRect(Color.parseColor(bgColor), dp(6), 0, 0));
        return tv;
    }

    private Zone addZoneView(int x, int y, int w, int h) {
        int[] sz = screenSize();
        int W = sz[0];
        int H = sz[1];
        final Zone z = new Zone();
        z.w = clampI(w, minZone, W);
        z.h = clampI(h, minZone, H);
        z.x = clampI(x, 0, W - z.w);
        z.y = clampI(y, 0, H - z.h);

        FrameLayout v = new FrameLayout(this);
        v.setBackground(roundRect(Color.parseColor("#1A3D7FFF"), dp(10), dp(2), Color.parseColor("#B33D7FFF")));
        v.setOnTouchListener(new ZoneTouch(z));

        z.move = makeHandle("MOVE", "#E61F1F26");
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(handleW, handleH);
        mlp.gravity = Gravity.TOP | Gravity.START;
        mlp.leftMargin = dp(5);
        mlp.topMargin = dp(5);
        v.addView(z.move, mlp);
        z.move.setOnTouchListener(new DragMove(z));

        z.del = makeHandle("X", "#E6B33636");
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(handleW, handleH);
        dlp.gravity = Gravity.TOP | Gravity.END;
        dlp.rightMargin = dp(5);
        dlp.topMargin = dp(5);
        v.addView(z.del, dlp);
        z.del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                removeZone(z);
            }
        });

        z.size = makeHandle("SIZE", "#E61F1F26");
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(handleW, handleH);
        slp.gravity = Gravity.BOTTOM | Gravity.END;
        slp.rightMargin = dp(5);
        slp.bottomMargin = dp(5);
        v.addView(z.size, slp);
        z.size.setOnTouchListener(new DragSize(z));

        z.view = v;
        z.lp = overlayParams(z.w, z.h, 0);
        z.lp.x = z.x;
        z.lp.y = z.y;
        wm.addView(v, z.lp);
        zones.add(z);
        applyLockTo(z);
        return z;
    }

    private void addZone() {
        if (zones.size() >= MAX_ZONES) {
            TapState.log("Max boxes: " + MAX_ZONES);
            return;
        }
        int[] sz = screenSize();
        int W = sz[0];
        int H = sz[1];
        int w = Math.round(W * 0.34f);
        int h = Math.round(H * 0.40f);
        int off = zones.size() * dp(28);
        int x = clampI((W - w) / 2 + off, 0, W - w);
        int y = clampI((H - h) / 2 + off, 0, H - h);
        addZoneView(x, y, w, h);
        saveZones();
        TapState.log("Box added (" + zones.size() + ")");
    }

    private void removeZone(Zone z) {
        if (zones.size() <= 1) {
            TapState.log("Keep at least one box");
            return;
        }
        zones.remove(z);
        try {
            wm.removeView(z.view);
        } catch (Throwable ignored) {
        }
        saveZones();
        TapState.log("Box removed (" + zones.size() + ")");
    }

    private void toggleLock() {
        locked = !locked;
        prefs.edit().putBoolean("locked", locked).apply();
        for (Zone z : zones) applyLockTo(z);
        updateDockLook();
        TapState.log(locked ? "Boxes locked" : "Boxes unlocked");
    }

    private void applyLockTo(Zone z) {
        int vis = locked ? View.GONE : View.VISIBLE;
        if (z.move != null) z.move.setVisibility(vis);
        if (z.size != null) z.size.setVisibility(vis);
        if (z.del != null) z.del.setVisibility(vis);
    }

    // ---- Save / load ----

    private ArrayList<int[]> loadZones() {
        ArrayList<int[]> out = new ArrayList<int[]>();
        String s = prefs.getString("boxes", "");
        if (s == null || s.isEmpty()) return out;
        String[] parts = s.split(";");
        for (String p : parts) {
            String[] f = p.split(",");
            if (f.length != 4) continue;
            try {
                out.add(new int[]{Integer.parseInt(f[0]), Integer.parseInt(f[1]),
                        Integer.parseInt(f[2]), Integer.parseInt(f[3])});
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private void saveZones() {
        StringBuilder sb = new StringBuilder();
        for (Zone z : zones) {
            if (sb.length() > 0) sb.append(';');
            sb.append(z.x).append(',').append(z.y).append(',').append(z.w).append(',').append(z.h);
        }
        prefs.edit().putString("boxes", sb.toString()).apply();
    }

    private void repositionAll() {
        if (wm == null || zones.isEmpty()) return;
        int[] sz = screenSize();
        int W = sz[0];
        int H = sz[1];
        boolean turned = lastScreenW > 0 && lastScreenH > 0 && (lastScreenW != W || lastScreenH != H);
        float fx = turned ? (W / (float) lastScreenW) : 1f;
        float fy = turned ? (H / (float) lastScreenH) : 1f;
        for (Zone z : zones) {
            if (turned) {
                z.x = Math.round(z.x * fx);
                z.y = Math.round(z.y * fy);
                z.w = Math.round(z.w * fx);
                z.h = Math.round(z.h * fy);
            }
            z.w = clampI(z.w, minZone, W);
            z.h = clampI(z.h, minZone, H);
            z.x = clampI(z.x, 0, W - z.w);
            z.y = clampI(z.y, 0, H - z.h);
            z.lp.x = z.x;
            z.lp.y = z.y;
            z.lp.width = z.w;
            z.lp.height = z.h;
            try {
                wm.updateViewLayout(z.view, z.lp);
            } catch (Throwable ignored) {
            }
        }
        lastScreenW = W;
        lastScreenH = H;
        if (turned) saveZones();
        if (dockView != null) updateDockLook();
    }

    // ---- Box touch states ----

    private boolean ignoreBoxTouch() {
        long now = SystemClock.uptimeMillis();
        return gestureBusy || (now - lastInjectEndAt) < SELF_GUARD_MS;
    }

    /** Opens (or closes) all boxes for touches. Closed boxes pass touches to the game. */
    private void setBoxesTouchable(boolean want) {
        if (boxesTouchable == want) return;
        boxesTouchable = want;
        for (Zone z : zones) {
            if (want) {
                z.lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            } else {
                z.lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            }
            try {
                wm.updateViewLayout(z.view, z.lp);
            } catch (Throwable ignored) {
            }
        }
    }

    private void restoreBoxes() {
        gestureBusy = false;
        setBoxesTouchable(true);
    }

    private final class ZoneTouch implements View.OnTouchListener {
        private final Zone z;
        private boolean down = false;
        private boolean moved = false;
        private float downX, downY;
        private float lastPathX, lastPathY;
        private long downAt;
        private final Path path = new Path();

        ZoneTouch(Zone z) {
            this.z = z;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (ignoreBoxTouch()) {
                        down = false;
                        return true;
                    }
                    down = true;
                    moved = false;
                    downX = e.getRawX();
                    downY = e.getRawY();
                    downAt = SystemClock.uptimeMillis();
                    path.reset();
                    path.moveTo(downX, downY);
                    lastPathX = downX;
                    lastPathY = downY;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (!down) return true;
                    float mx = e.getRawX();
                    float my = e.getRawY();
                    if (!moved && Math.hypot(mx - downX, my - downY) > slopPx) moved = true;
                    if (moved && Math.hypot(mx - lastPathX, my - lastPathY) > dp(3)) {
                        path.lineTo(mx, my);
                        lastPathX = mx;
                        lastPathY = my;
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    if (!down) return true;
                    long dur = SystemClock.uptimeMillis() - downAt;
                    if (moved) {
                        path.lineTo(e.getRawX(), e.getRawY());
                        replayPath(path, clampI((int) dur, 40, 1500),
                                "Swipe in box sent to game (" + dur + " ms)");
                    } else if (dur <= TAP_MAX_MS) {
                        fireBoost(downX, downY);
                    } else {
                        Path p = new Path();
                        p.moveTo(downX, downY);
                        replayPath(p, clampI((int) dur, 100, 3000),
                                "Hold in box sent to game (" + dur + " ms)");
                    }
                    down = false;
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    down = false;
                    return true;
            }
            return true;
        }
    }

    private final class DragMove implements View.OnTouchListener {
        private final Zone z;
        private float downRawX, downRawY;
        private int startX, startY;

        DragMove(Zone z) {
            this.z = z;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = z.x;
                    startY = z.y;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int[] sz = screenSize();
                    z.x = clampI(startX + Math.round(e.getRawX() - downRawX), 0, sz[0] - z.w);
                    z.y = clampI(startY + Math.round(e.getRawY() - downRawY), 0, sz[1] - z.h);
                    z.lp.x = z.x;
                    z.lp.y = z.y;
                    try {
                        wm.updateViewLayout(z.view, z.lp);
                    } catch (Throwable ignored) {
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    saveZones();
                    return true;
            }
            return true;
        }
    }

    private final class DragSize implements View.OnTouchListener {
        private final Zone z;
        private float downRawX, downRawY;
        private int startW, startH;

        DragSize(Zone z) {
            this.z = z;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startW = z.w;
                    startH = z.h;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int[] sz = screenSize();
                    z.w = clampI(startW + Math.round(e.getRawX() - downRawX), minZone, sz[0] - z.x);
                    z.h = clampI(startH + Math.round(e.getRawY() - downRawY), minZone, sz[1] - z.y);
                    z.lp.width = z.w;
                    z.lp.height = z.h;
                    try {
                        wm.updateViewLayout(z.view, z.lp);
                    } catch (Throwable ignored) {
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    saveZones();
                    return true;
            }
            return true;
        }
    }

    // ---- Boost engine ----

    private long gestureDeadlineAt = 0;

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            // Safety: if a result callback is lost, never stay stuck.
            if (gestureBusy && SystemClock.uptimeMillis() > gestureDeadlineAt) {
                restoreBoxes();
                TapState.log("Gesture result timeout, boxes restored");
            }
        }
    };

    /** Double tap at the finger point (one tap becomes N fast taps). */
    private void fireBoost(float x, float y) {
        if (gestureBusy) return;
        final int n = clampI(prefs.getInt("taps", 2), 1, 6);
        final int gap = clampI(prefs.getInt("gap", 4), 0, 60);
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription.Builder b = new GestureDescription.Builder();
        long t = LEAD_MS;
        for (int i = 0; i < n; i++) {
            b.addStroke(new GestureDescription.StrokeDescription(p, t, TAP_MS));
            t += TAP_MS + gap;
        }
        sendGesture(b.build(), "BOOST " + n + " taps at " + Math.round(x) + "," + Math.round(y), n);
    }

    /** Sends the recorded drag path (or hold point) to the game. */
    private void replayPath(Path p, int durMs, String logMsg) {
        if (gestureBusy) return;
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, LEAD_MS, durMs))
                .build();
        sendGesture(g, logMsg, 0);
    }

    private void sendGesture(final GestureDescription g, final String logMsg, final int tapsAdded) {
        if (gestureBusy) return;
        // The boxes must not catch the touch we send, so open them for touches first.
        setBoxesTouchable(false);
        gestureBusy = true;
        lastFireAt = SystemClock.uptimeMillis();
        final long dur = Math.round(g.getMaxGestureDuration());
        // Wait two frames so the system applies "boxes not touchable" before the touch flies.
        postTwoFrames(new Runnable() {
            @Override
            public void run() {
                if (zones.isEmpty() || !gestureBusy) return;
                lastFireAt = SystemClock.uptimeMillis();
                gestureDeadlineAt = lastFireAt + dur + 1500;
                boolean ok = dispatchGesture(g, new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription d) {
                        gestureBusy = false;
                        lastInjectEndAt = SystemClock.uptimeMillis();
                        setBoxesTouchable(true);
                    }

                    @Override
                    public void onCancelled(GestureDescription d) {
                        gestureBusy = false;
                        lastInjectEndAt = SystemClock.uptimeMillis();
                        setBoxesTouchable(true);
                        TapState.log("Gesture cancelled by system (was another finger on the screen?)");
                    }
                }, main);
                if (!ok) {
                    gestureBusy = false;
                    setBoxesTouchable(true);
                    TapState.log("Gesture rejected");
                    return;
                }
                TapState.added += tapsAdded;
                TapState.log(logMsg);
                main.postDelayed(watchdog, dur + 1600);
            }
        });
    }

    private void postTwoFrames(final Runnable r) {
        final Choreographer cg = Choreographer.getInstance();
        cg.postFrameCallback(new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long t) {
                cg.postFrameCallback(new Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long t2) {
                        r.run();
                    }
                });
            }
        });
    }

    private void cleanup() {
        main.removeCallbacksAndMessages(null);
        gestureBusy = false;
        for (Zone z : zones) {
            try {
                wm.removeView(z.view);
            } catch (Throwable ignored) {
            }
        }
        zones.clear();
        if (dockView != null && wm != null) {
            try {
                wm.removeView(dockView);
            } catch (Throwable ignored) {
            }
        }
        dockView = null;
        if (TapState.running) TapState.log("Accessibility service stopped");
        TapState.running = false;
    }
}
