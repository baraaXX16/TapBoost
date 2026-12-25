package com.buffy.tapboost;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Shows the floating ON/OFF side button over games.
 * Tap the round button: ON/OFF. Hold it for 1 second: a small menu opens
 * with - / + for the number of taps (2..20) and an ON/OFF switch.
 */
public class BoostService extends Service {
    public static volatile boolean shown = false;

    private WindowManager wm;
    private TextView btn;
    private WindowManager.LayoutParams lp;
    private LinearLayout panel;
    private WindowManager.LayoutParams plp;
    private TextView txtCount;
    private TextView txtGap;
    private TextView txtSwitch;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int size, screenW, screenH;
    private int lastState = -1;
    private float downRawX, downRawY;
    private int downX, downY;
    private boolean moved;
    private boolean longFired;
    private long lastTapAt;
    private long lastPanelTapAt;

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            if (!moved && btn != null) {
                longFired = true;
                openMenu();
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            if (dm.widthPixels != screenW || dm.heightPixels != screenH) {
                screenW = dm.widthPixels;
                screenH = dm.heightPixels;
                closeMenu();
                place();
            }
            paint();
            if (panel != null) updatePanel();
            handler.postDelayed(this, 250);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        shown = true;
        prefs = getSharedPreferences("tapboost", MODE_PRIVATE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForeground(1, notification());
        if (!Settings.canDrawOverlays(this)) {
            TapState.log("Overlay permission is off. Open the app and tap SHOW SIDE BUTTON.");
            stopSelf();
            return;
        }
        addButton();
        handler.post(tick);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private Notification notification() {
        String id = "tapboost";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(id, "Tap Boost", NotificationManager.IMPORTANCE_LOW));
        Notification.Builder b = new Notification.Builder(this, id);
        b.setSmallIcon(android.R.drawable.ic_menu_compass);
        b.setContentTitle("Tap Boost");
        b.setContentText("Side button is shown. Tap it to turn ON or OFF. Hold it for the menu.");
        b.setOngoing(true);
        return b.build();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private int taps() {
        return clamp(prefs.getInt("taps", Middleman.TAPS_MIN), Middleman.TAPS_MIN, Middleman.TAPS_MAX);
    }

    private int gap() {
        return clamp(prefs.getInt("gapms", Middleman.GAP_DEFAULT), Middleman.GAP_MIN, Middleman.GAP_MAX);
    }

    private void addButton() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        size = dp(64);

        btn = new TextView(this);
        btn.setGravity(Gravity.CENTER);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setElevation(dp(6));

        lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        place();

        btn.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        downX = lp.x;
                        downY = lp.y;
                        moved = false;
                        longFired = false;
                        handler.postDelayed(longPress, 1000);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = (int) (e.getRawX() - downRawX);
                        int dy = (int) (e.getRawY() - downRawY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            moved = true;
                            handler.removeCallbacks(longPress);
                        }
                        if (moved) {
                            lp.x = clamp(downX + dx, 0, screenW - size);
                            lp.y = clamp(downY + dy, 0, screenH - size);
                            wm.updateViewLayout(btn, lp);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(longPress);
                        if (moved) {
                            prefs.edit().putFloat("btnY", lp.y / (float) Math.max(1, screenH - size)).apply();
                        } else if (longFired) {
                            // The menu was opened by this hold. Do not toggle on release.
                            longFired = false;
                        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                            // The middleman doubles a tap on this button too, so ignore fast second taps.
                            long now = System.currentTimeMillis();
                            if (now - lastTapAt > 700) {
                                lastTapAt = now;
                                toggle();
                            }
                        }
                        return true;
                }
                return true;
            }
        });
        wm.addView(btn, lp);
        paint();
    }

    private void place() {
        float frac = prefs.getFloat("btnY", 0.5f);
        lp.x = screenW - size - dp(2);
        lp.y = clamp((int) (frac * (screenH - size)), 0, screenH - size);
        if (btn != null && btn.getParent() != null) wm.updateViewLayout(btn, lp);
    }

    private void paint() {
        if (btn == null) return;
        int state = Middleman.on ? 2 : (Middleman.starting ? 1 : 0);
        if (state == lastState) return;
        lastState = state;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        String text;
        if (state == 2) {
            text = "ON";
            bg.setColor(Color.parseColor("#2E9E4F"));
        } else if (state == 1) {
            text = "...";
            bg.setColor(Color.parseColor("#9A7B1F"));
        } else {
            text = "OFF";
            bg.setColor(Color.parseColor("#55555E"));
        }
        bg.setStroke(dp(2), Color.WHITE);
        btn.setBackground(bg);
        btn.setText(text);
    }

    private void toggle() {
        if (Middleman.on || Middleman.starting) {
            Toast.makeText(this, "Tap Boost OFF", Toast.LENGTH_SHORT).show();
            Middleman.stopAsync();
        } else {
            TapState.log("Turning ON...");
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final boolean ok = Middleman.start(BoostService.this);
                    if (!ok) {
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(BoostService.this, "Tap Boost: " + Middleman.lastError, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }
            }).start();
        }
        paint();
    }

    // ---- menu (hold the round button) ----

    private TextView mkText(String text, int textSp, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radiusDp));
        d.setColor(color);
        return d;
    }

    private TextView mkButton(String text, int bgColor, int textSp) {
        final TextView tv = mkText(text, textSp, Color.WHITE);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setBackground(rounded(bgColor, 12));
        tv.setClickable(true);
        return tv;
    }

    private boolean panelTapOk() {
        long now = System.currentTimeMillis();
        if (now - lastPanelTapAt < 180) return false;
        lastPanelTapAt = now;
        return true;
    }

    private void openMenu() {
        if (panel != null) {
            updatePanel();
            return;
        }
        int panelW = dp(220);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(10), dp(12), dp(12));
        panel.setBackground(rounded(Color.parseColor("#EE1B1B22"), 18));
        panel.setElevation(dp(8));
        panel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
            }
        });

        TextView title = mkText("Tap Boost", 13, Color.parseColor("#B0B0B8"));
        panel.addView(title, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(26)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView minus = mkButton("\u2212", Color.parseColor("#3A3A46"), 24);
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!panelTapOk()) return;
                changeTaps(-1);
            }
        });
        row.addView(minus, new LinearLayout.LayoutParams(dp(58), dp(52)));

        txtCount = mkText("", 18, Color.WHITE);
        txtCount.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(txtCount, new LinearLayout.LayoutParams(0, dp(52), 1f));

        TextView plus = mkButton("+", Color.parseColor("#3A3A46"), 24);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!panelTapOk()) return;
                changeTaps(1);
            }
        });
        row.addView(plus, new LinearLayout.LayoutParams(dp(58), dp(52)));
        panel.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);

        TextView gapMinus = mkButton("\u2212", Color.parseColor("#3A3A46"), 24);
        gapMinus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!panelTapOk()) return;
                changeGap(-1);
            }
        });
        row2.addView(gapMinus, new LinearLayout.LayoutParams(dp(58), dp(52)));

        txtGap = mkText("", 14, Color.WHITE);
        txtGap.setTypeface(Typeface.DEFAULT_BOLD);
        row2.addView(txtGap, new LinearLayout.LayoutParams(0, dp(52), 1f));

        TextView gapPlus = mkButton("+", Color.parseColor("#3A3A46"), 24);
        gapPlus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!panelTapOk()) return;
                changeGap(1);
            }
        });
        row2.addView(gapPlus, new LinearLayout.LayoutParams(dp(58), dp(52)));
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        r2lp.topMargin = dp(8);
        panel.addView(row2, r2lp);

        txtSwitch = mkButton("", Color.parseColor("#55555E"), 16);
        txtSwitch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!panelTapOk()) return;
                toggle();
                updatePanel();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        slp.topMargin = dp(10);
        panel.addView(txtSwitch, slp);

        TextView note = mkText("New values start at next ON.", 11, Color.parseColor("#9A9AA4"));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
        nlp.topMargin = dp(6);
        panel.addView(note, nlp);

        TextView close = mkButton("CLOSE", Color.parseColor("#2F2F3A"), 13);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!panelTapOk()) return;
                closeMenu();
            }
        });
        panel.addView(close, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));

        plp = new WindowManager.LayoutParams(panelW, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        plp.gravity = Gravity.TOP | Gravity.START;
        plp.x = clamp(lp.x - panelW - dp(10), dp(4), Math.max(dp(4), screenW - panelW - dp(4)));
        plp.y = clamp(lp.y - dp(30), dp(4), Math.max(dp(4), screenH - dp(240)));
        wm.addView(panel, plp);
        updatePanel();

        // Put the panel next to the button once its real height is known.
        panel.post(new Runnable() {
            @Override
            public void run() {
                if (panel == null) return;
                int h = panel.getHeight();
                int ny = clamp(lp.y + (size - h) / 2, dp(4), Math.max(dp(4), screenH - h - dp(4)));
                if (ny != plp.y) {
                    plp.y = ny;
                    try {
                        wm.updateViewLayout(panel, plp);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private void closeMenu() {
        if (panel != null) {
            try {
                wm.removeView(panel);
            } catch (Throwable ignored) {
            }
            panel = null;
            txtCount = null;
            txtGap = null;
            txtSwitch = null;
        }
    }

    private void changeTaps(int delta) {
        int v = clamp(taps() + delta, Middleman.TAPS_MIN, Middleman.TAPS_MAX);
        prefs.edit().putInt("taps", v).apply();
        TapState.log("Taps per tap set to " + v);
        updatePanel();
    }

    private void changeGap(int steps) {
        int v = clamp(gap() + steps * Middleman.GAP_STEP, Middleman.GAP_MIN, Middleman.GAP_MAX);
        prefs.edit().putInt("gapms", v).apply();
        TapState.log("Gap between taps set to " + v + " ms");
        updatePanel();
    }

    private void updatePanel() {
        if (panel == null || txtCount == null) return;
        txtCount.setText(taps() + " taps");
        txtGap.setText(gap() + " ms gap");
        if (Middleman.on) {
            txtSwitch.setText("Tap boost: ON");
            txtSwitch.setBackground(rounded(Color.parseColor("#2E9E4F"), 12));
        } else if (Middleman.starting) {
            txtSwitch.setText("Tap boost: starting...");
            txtSwitch.setBackground(rounded(Color.parseColor("#9A7B1F"), 12));
        } else {
            txtSwitch.setText("Tap boost: OFF");
            txtSwitch.setBackground(rounded(Color.parseColor("#55555E"), 12));
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        handler.removeCallbacks(longPress);
        closeMenu();
        if (btn != null) {
            try {
                wm.removeView(btn);
            } catch (Throwable ignored) {
            }
            btn = null;
        }
        shown = false;
        Middleman.stopSync();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
