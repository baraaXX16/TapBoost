package com.buffy.tapboost;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView txtStatus;
    private TextView txtLog;
    private TextView lblTaps;
    private SeekBar barTaps;
    private TextView lblGap;
    private SeekBar barGap;
    private int shownTaps = -1;
    private int shownGap = -1;
    private Button testBox;
    private int testCount = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 500);
        }
    };

    private final Shizuku.OnRequestPermissionResultListener permListener =
            new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    TapState.log("Shizuku permission: "
                            + (grantResult == PackageManager.PERMISSION_GRANTED ? "allowed" : "denied"));
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("tapboost", MODE_PRIVATE);
        Middleman.startWatcher();
        try {
            Shizuku.addRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) {
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#17171B"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(22);
        root.setPadding(p, dp(26), p, dp(18));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Tap Boost");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Adds one more tap after your finger. One round side button on the screen turns it ON and OFF while you play. Drags, holds and the joystick work as usual. No root. It does not read your screen.");
        sub.setTextColor(Color.parseColor("#B0B0B8"));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sub.setPadding(0, dp(6), 0, dp(16));
        root.addView(sub);

        txtStatus = new TextView(this);
        txtStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        txtStatus.setTypeface(Typeface.DEFAULT_BOLD);
        txtStatus.setPadding(0, 0, 0, dp(12));
        root.addView(txtStatus);

        addButton(root, "OPEN SHIZUKU", "#2F6FE0", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openShizuku();
            }
        });
        addButton(root, "ALLOW SHIZUKU", "#2F6FE0", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askShizuku();
            }
        });
        addButton(root, "SHOW SIDE BUTTON", "#2E9E4F", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showButton();
            }
        });
        addButton(root, "HIDE SIDE BUTTON", "#55555E", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, BoostService.class));
                TapState.log("Side button hidden.");
            }
        });

        TextView step = new TextView(this);
        step.setText("Setup (one time):\n"
                + "1. Install Shizuku if it is not on the tablet. Open it and start it. Easiest way: turn on Wireless debugging in Developer options, then in Shizuku tap \"Start via wireless debugging\". With a PC you can also start it with the command Shizuku shows for ADB.\n"
                + "2. Come back here and tap ALLOW SHIZUKU. Tap Allow on the Shizuku popup.\n"
                + "3. Tap SHOW SIDE BUTTON. If Android asks, allow \"Display over other apps\".\n"
                + "4. Open your game. The round button stays on the right side. Tap it once: it turns ON (green). Tap again: it turns OFF (grey). Drag it up or down if it covers a button.\n"
                + "5. Hold the round button for 1 second: a small menu opens. Use - and + to set the number of taps (2 to 20) and the gap in ms (0 to 200, steps of 5), and the switch to turn ON or OFF. Tap CLOSE to hide the menu.\n"
                + "Every short tap becomes the number of taps you set (2 to 20, default 2) with the gap you set between them (default 40 ms; 40 ms is the tested value for games). Swipes, camera drags and joystick movement pass through as they are. A new number or gap works the next time you turn the side button ON.\n"
                + "\nNotes:\n"
                + "- After a tablet restart Shizuku stops. Start Shizuku again, then the side button works.\n"
                + "- Emergency stop: put 5 fingers on the screen at once. The helper turns off by itself.\n"
                + "- If you turn the side button OFF, the helper stops too.");
        step.setTextColor(Color.parseColor("#C8C8CE"));
        step.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        step.setPadding(0, dp(12), 0, dp(10));
        root.addView(step);

        // Tap multiplier: 2 to 20 taps per short tap. Read again when the helper starts.
        // The same value can be changed from the menu of the side button (- / +).
        lblTaps = new TextView(this);
        lblTaps.setTextColor(Color.parseColor("#D8D8DE"));
        lblTaps.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        lblTaps.setPadding(0, dp(4), 0, 0);
        lblTaps.setText("Taps per tap: " + clamp(prefs.getInt("taps", Middleman.TAPS_MIN), Middleman.TAPS_MIN, Middleman.TAPS_MAX));
        root.addView(lblTaps);
        barTaps = new SeekBar(this);
        barTaps.setMax(Middleman.TAPS_MAX - Middleman.TAPS_MIN);
        barTaps.setProgress(clamp(prefs.getInt("taps", Middleman.TAPS_MIN), Middleman.TAPS_MIN, Middleman.TAPS_MAX) - Middleman.TAPS_MIN);
        barTaps.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int v = progress + Middleman.TAPS_MIN;
                lblTaps.setText("Taps per tap: " + v);
                prefs.edit().putInt("taps", v).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        root.addView(barTaps, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));

        // Gap between the taps: 0 to 200 ms in steps of 5. Same pref as the side button menu.
        final TextView lblGap = new TextView(this);
        this.lblGap = lblGap;
        lblGap.setTextColor(Color.parseColor("#D8D8DE"));
        lblGap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        lblGap.setPadding(0, dp(4), 0, 0);
        lblGap.setText("Gap between taps: " + clamp(prefs.getInt("gapms", Middleman.GAP_DEFAULT), Middleman.GAP_MIN, Middleman.GAP_MAX) + " ms");
        root.addView(lblGap);
        barGap = new SeekBar(this);
        barGap.setMax((Middleman.GAP_MAX - Middleman.GAP_MIN) / Middleman.GAP_STEP);
        barGap.setProgress((clamp(prefs.getInt("gapms", Middleman.GAP_DEFAULT), Middleman.GAP_MIN, Middleman.GAP_MAX) - Middleman.GAP_MIN) / Middleman.GAP_STEP);
        barGap.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int v = progress * Middleman.GAP_STEP;
                lblGap.setText("Gap between taps: " + v + " ms");
                prefs.edit().putInt("gapms", v).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        root.addView(barGap, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));

        // Test box: tap it with the side button ON. The number must go up by the Taps value.
        testBox = new Button(this);
        testBox.setAllCaps(false);
        testBox.setText("TEST BOX\nTaps seen: 0");
        testBox.setTextColor(Color.WHITE);
        testBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        testBox.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable tb = new GradientDrawable();
        tb.setCornerRadius(dp(14));
        tb.setColor(Color.parseColor("#2B3A55"));
        testBox.setBackground(tb);
        testBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                testCount++;
                testBox.setText("TEST BOX\nTaps seen: " + testCount);
                TapState.log("TEST BOX tap #" + testCount);
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(110));
        tlp.topMargin = dp(6);
        testBox.setOnTouchListener(new View.OnTouchListener() {
            private float dx, dy;
            private boolean movedLog;

            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        dx = e.getRawX();
                        dy = e.getRawY();
                        movedLog = false;
                        TapState.log("TEST BOX down");
                        break;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (!movedLog && Math.hypot(e.getRawX() - dx, e.getRawY() - dy) > dp(10)) {
                            movedLog = true;
                            TapState.log("TEST BOX drag");
                        }
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                        TapState.log("TEST BOX up");
                        break;
                }
                return false;
            }
        });
        root.addView(testBox, tlp);

        TextView clear = new TextView(this);
        clear.setText("Clear log");
        clear.setTextColor(Color.parseColor("#7FB4FF"));
        clear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        clear.setPadding(0, dp(8), 0, dp(4));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TapState.clearLog();
                testCount = 0;
                testBox.setText("TEST BOX\nTaps seen: 0");
            }
        });
        root.addView(clear);

        txtLog = new TextView(this);
        txtLog.setTextColor(Color.parseColor("#C8C8CE"));
        txtLog.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        txtLog.setTypeface(Typeface.MONOSPACE);
        txtLog.setGravity(Gravity.TOP);
        root.addView(txtLog);

        TextView foot = new TextView(this);
        foot.setText("Tap Boost uses Shizuku to run its helper with shell rights. It does not need root. Taps per tap: 2 to 20. Gap between taps: 0 to 200 ms.");
        foot.setTextColor(Color.parseColor("#77777F"));
        foot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        foot.setPadding(0, dp(12), 0, 0);
        root.addView(foot);

        setContentView(scroll);
    }

    private void addButton(LinearLayout root, String text, String color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(Color.parseColor(color));
        b.setBackground(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        lp.bottomMargin = dp(10);
        root.addView(b, lp);
    }

    private void openShizuku() {
        Intent i = new Intent();
        i.setComponent(new ComponentName("moe.shizuku.privileged.api", "moe.shizuku.manager.MainActivity"));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            try {
                Intent p = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=moe.shizuku.privileged.api"));
                p.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(p);
            } catch (Exception e2) {
                TapState.log("Shizuku is not installed. Install it first.");
                Toast.makeText(this, "Install Shizuku first", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void askShizuku() {
        if (!Middleman.shizukuRunning()) {
            TapState.log("Shizuku is not running. Tap OPEN SHIZUKU and start it.");
            return;
        }
        if (Middleman.shizukuAllowed()) {
            TapState.log("Shizuku permission already allowed.");
            return;
        }
        try {
            Shizuku.requestPermission(1);
        } catch (Throwable e) {
            TapState.log("Permission request failed: " + e);
        }
    }

    private void showButton() {
        if (!Settings.canDrawOverlays(this)) {
            TapState.log("Allow 'Display over other apps', then tap SHOW SIDE BUTTON again.");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                TapState.log("Could not open overlay settings: " + e);
            }
            return;
        }
        startForegroundService(new Intent(this, BoostService.class));
        TapState.log("Side button shown. Drag it up or down. Tap it to turn ON or OFF.");
    }

    private void refresh() {
        boolean run = Middleman.shizukuRunning();
        boolean allow = Middleman.shizukuAllowed();
        String s = "Shizuku: " + (run ? "running" : "not running") + "\n"
                + "Shizuku permission: " + (allow ? "allowed" : "not allowed") + "\n"
                + "Side button: " + (BoostService.shown ? "shown" : "hidden") + "\n"
                + "Tap boost: " + (Middleman.on ? "ON (extra taps are added)"
                : (Middleman.starting ? "starting..." : "OFF"));
        txtStatus.setText(s);
        txtStatus.setTextColor(Color.parseColor(Middleman.on ? "#7FE08F" : (allow ? "#E8E8EE" : "#FFB74D")));
        // The number can also be changed from the side button menu; keep the slider in sync.
        int t = clamp(prefs.getInt("taps", Middleman.TAPS_MIN), Middleman.TAPS_MIN, Middleman.TAPS_MAX);
        if (t != shownTaps) {
            shownTaps = t;
            lblTaps.setText("Taps per tap: " + t);
            if (barTaps.getProgress() != t - Middleman.TAPS_MIN) barTaps.setProgress(t - Middleman.TAPS_MIN);
        }
        int gap = clamp(prefs.getInt("gapms", Middleman.GAP_DEFAULT), Middleman.GAP_MIN, Middleman.GAP_MAX);
        if (gap != shownGap) {
            shownGap = gap;
            lblGap.setText("Gap between taps: " + gap + " ms");
            int p = gap / Middleman.GAP_STEP;
            if (barGap.getProgress() != p) barGap.setProgress(p);
        }
        String log = TapState.getLogText();
        txtLog.setText(log.isEmpty() ? "No activity yet." : log);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresher);
    }

    @Override
    protected void onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
