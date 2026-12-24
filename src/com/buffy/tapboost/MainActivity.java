package com.buffy.tapboost;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView txtStatus;
    private TextView txtLog;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("tapboost", MODE_PRIVATE);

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
        sub.setText("Floating tap helper for games. Each tap in a blue box becomes 2 fast taps at your finger. Make any shape with many boxes and lock it. No root. It does not read the screen.");
        sub.setTextColor(Color.parseColor("#B0B0B8"));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sub.setPadding(0, dp(6), 0, dp(16));
        root.addView(sub);

        txtStatus = new TextView(this);
        txtStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        txtStatus.setTypeface(Typeface.DEFAULT_BOLD);
        txtStatus.setPadding(0, 0, 0, dp(10));
        root.addView(txtStatus);

        Button enable = new Button(this);
        enable.setAllCaps(false);
        enable.setText("OPEN ACCESSIBILITY SETTINGS");
        enable.setTextColor(Color.WHITE);
        enable.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        enable.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable eb = new GradientDrawable();
        eb.setCornerRadius(dp(14));
        eb.setColor(Color.parseColor("#2F6FE0"));
        enable.setBackground(eb);
        enable.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Exception e) {
                    TapState.log("Could not open accessibility settings: " + e);
                }
            }
        });
        root.addView(enable, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58)));

        TextView step = new TextView(this);
        step.setText("1. Open the settings and turn on Tap Boost under \"Installed apps\" or \"Downloaded apps\".\n"
                + "2. Come back here. Blue boxes appear. Tap ADD to add a new box. Use many boxes to make any shape you need.\n"
                + "3. Drag MOVE to move a box. Drag SIZE to change its size. Tap X to delete a box.\n"
                + "4. Put boxes only where you tap to hit. Keep boxes off your HUD (buttons, map, bars). The HUD is different in each game, so make your own shape for each game.\n"
                + "5. Tap LOCK when the shape is right. The handles go away, so you cannot move a box by mistake. Tap UNLOCK to edit again.\n"
                + "6. Tap inside a box: it sends 2 fast taps at your finger point. Drag or hold inside a box: the app sends that drag or hold to the game right after you lift your finger (look / camera / hold buttons).\n"
                + "Note: do not tap in a box while you hold another finger on the screen. Android cancels a held finger when the app sends a tap.");
        step.setTextColor(Color.parseColor("#C8C8CE"));
        step.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        step.setPadding(0, dp(10), 0, dp(10));
        root.addView(step);

        // Settings sliders.
        final TextView lblTaps = label(root, "Taps per click: 2");
        final SeekBar barTaps = seek(root, 4);
        barTaps.setProgress(clamp(prefs.getInt("taps", 2), 1, 5) - 1);
        lblTaps.setText("Taps per click: " + (barTaps.getProgress() + 1));

        final TextView lblGap = label(root, "Gap between taps: 4 ms");
        final SeekBar barGap = seek(root, 20);
        barGap.setProgress(clamp(prefs.getInt("gap", 4) / 2, 0, 20));
        lblGap.setText("Gap between taps: " + (barGap.getProgress() * 2) + " ms");

        barTaps.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int v = progress + 1;
                lblTaps.setText("Taps per click: " + v);
                prefs.edit().putInt("taps", v).apply();
            }
        });
        barGap.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int v = progress * 2;
                lblGap.setText("Gap between taps: " + v + " ms");
                prefs.edit().putInt("gap", v).apply();
            }
        });

        // Test box: drag the blue box over this test box, then tap inside the blue box.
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
        tlp.topMargin = dp(10);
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
        foot.setText("Samsung / Android 13 and newer: if the service switch is greyed out, open Settings > Apps > Tap Boost > menu (3 dots) > Allow restricted settings.\n"
                + "Some games ignore taps made this way. If that happens, the app cannot help in that game.");
        foot.setTextColor(Color.parseColor("#77777F"));
        foot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        foot.setPadding(0, dp(12), 0, 0);
        root.addView(foot);

        setContentView(scroll);
    }

    private abstract static class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private TextView label(LinearLayout root, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#D8D8DE"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setPadding(0, dp(6), 0, 0);
        root.addView(tv);
        return tv;
    }

    private SeekBar seek(LinearLayout root, int max) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        root.addView(sb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));
        return sb;
    }

    private void refresh() {
        boolean on = TapState.running;
        txtStatus.setText(on ? "Accessibility service: ON   |   taps sent: " + TapState.added
                : "Accessibility service: OFF");
        txtStatus.setTextColor(Color.parseColor(on ? "#7FE08F" : "#FF8A80"));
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

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
