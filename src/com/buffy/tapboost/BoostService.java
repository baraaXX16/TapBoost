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
import android.widget.TextView;
import android.widget.Toast;

/** Shows the floating ON/OFF side button over games. */
public class BoostService extends Service {
    public static volatile boolean shown = false;

    private WindowManager wm;
    private TextView btn;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int size, screenW, screenH;
    private int lastState = -1;
    private float downRawX, downRawY;
    private int downX, downY;
    private boolean moved;
    private long lastTapAt;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            if (dm.widthPixels != screenW || dm.heightPixels != screenH) {
                screenW = dm.widthPixels;
                screenH = dm.heightPixels;
                place();
            }
            paint();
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
        b.setContentText("Side button is shown. Tap it to turn ON or OFF.");
        b.setOngoing(true);
        return b.build();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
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
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = (int) (e.getRawX() - downRawX);
                        int dy = (int) (e.getRawY() - downRawY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) moved = true;
                        if (moved) {
                            lp.x = clamp(downX + dx, 0, screenW - size);
                            lp.y = clamp(downY + dy, 0, screenH - size);
                            wm.updateViewLayout(btn, lp);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (moved) {
                            prefs.edit().putFloat("btnY", lp.y / (float) Math.max(1, screenH - size)).apply();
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

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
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
