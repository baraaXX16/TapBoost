package com.buffy.tapboost;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** Shared state between the accessibility service and the UI. */
public final class TapState {
    public static volatile boolean running = false;
    public static volatile int added = 0;

    private static final Object LOCK = new Object();
    private static final ArrayList<String> LOG = new ArrayList<String>();

    private TapState() {
    }

    public static void log(String s) {
        String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + s;
        synchronized (LOCK) {
            LOG.add(line);
            while (LOG.size() > 60) LOG.remove(0);
        }
        try {
            android.util.Log.i("TapBoost", s);
        } catch (Throwable ignored) {
        }
    }

    public static String getLogText() {
        StringBuilder sb = new StringBuilder();
        synchronized (LOCK) {
            for (String l : LOG) sb.append(l).append('\n');
        }
        return sb.toString();
    }

    public static void clearLog() {
        synchronized (LOCK) {
            LOG.clear();
        }
    }
}
