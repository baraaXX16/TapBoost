package com.buffy.tapboost;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/**
 * Runs the "tapmid" helper on the tablet through Shizuku (shell rights).
 * The helper takes the real touchscreen, copies every finger to a virtual
 * touchscreen and adds one more tap after each short tap.
 */
public final class Middleman {
    /** Delay between the real tap and the extra tap. 40 ms worked in the game. */
    public static final int GAP_MIN = 0;
    public static final int GAP_MAX = 200;
    public static final int GAP_STEP = 5;
    public static final int GAP_DEFAULT = 40;
    /** Helper supports 2 to 20 taps per tap. */
    public static final int TAPS_MIN = 2;
    public static final int TAPS_MAX = 20;
    /** The helper stops by itself after one day. The OFF button kills it sooner. */
    private static final int RUN_SECONDS = 86400;
    private static final String REMOTE = "/data/local/tmp/tm";

    /** The helper is adding the extra tap now. */
    public static volatile boolean on = false;
    /** The helper is starting (3 s countdown). */
    public static volatile boolean starting = false;
    public static volatile String lastError = "";

    private static volatile boolean shizukuRunning = false;
    private static volatile boolean shizukuAllowed = false;
    private static volatile boolean watcherStarted = false;

    private Middleman() {
    }

    public static boolean shizukuRunning() {
        return shizukuRunning;
    }

    public static boolean shizukuAllowed() {
        return shizukuAllowed;
    }

    /** Checks Shizuku state in the background. Call once from the app. */
    public static void startWatcher() {
        if (watcherStarted) return;
        watcherStarted = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    try {
                        boolean run = Shizuku.pingBinder();
                        shizukuRunning = run;
                        shizukuAllowed = run
                                && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
                    } catch (Throwable e) {
                        shizukuRunning = false;
                        shizukuAllowed = false;
                    }
                    try {
                        Thread.sleep(700);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private static IShizukuService service() {
        return IShizukuService.Stub.asInterface(Shizuku.getBinder());
    }

    private static String readAll(IRemoteProcess rp) {
        StringBuilder sb = new StringBuilder();
        try {
            ParcelFileDescriptor pfd = rp.getInputStream();
            if (pfd == null) return sb.toString();
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(pfd), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(line);
            }
            br.close();
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    /** Runs on a worker thread. Returns true when the helper was started. */
    public static boolean start(Context ctx) {
        if (on || starting) return true;
        starting = true;
        lastError = "";
        try {
            if (!Shizuku.pingBinder()) return fail("Shizuku is not running. Start Shizuku first.");
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
                return fail("No Shizuku permission. Tap ALLOW SHIZUKU first.");

            // Copy the helper file to a folder the shell user can read.
            File dir = ctx.getExternalFilesDir(null);
            if (dir == null) return fail("No shared folder for the helper file.");
            File local = new File(dir, "tm");
            copyAsset(ctx, "tm", local);

            IShizukuService svc = service();

            // Put the helper in /data/local/tmp and make it runnable.
            String install = "cat '" + local.getAbsolutePath() + "' > " + REMOTE
                    + " && chmod 755 " + REMOTE + " && echo INSTALL_OK || echo INSTALL_FAIL";
            String out = readAll(svc.newProcess(new String[]{"sh", "-c", install}, null, null));
            TapState.log("Install: " + out.trim());
            if (!out.contains("INSTALL_OK")) return fail("Could not copy the helper to the tablet.");

            // Stop an old copy, then start for one day. tm becomes the sh process.
            int taps = ctx.getSharedPreferences("tapboost", Context.MODE_PRIVATE).getInt("taps", TAPS_MIN);
            if (taps < TAPS_MIN) taps = TAPS_MIN;
            if (taps > TAPS_MAX) taps = TAPS_MAX;
            int gap = ctx.getSharedPreferences("tapboost", Context.MODE_PRIVATE).getInt("gapms", GAP_DEFAULT);
            if (gap < GAP_MIN) gap = GAP_MIN;
            if (gap > GAP_MAX) gap = GAP_MAX;
            String script = "for p in $(pidof tm); do kill -TERM $p; done; sleep 1; "
                    + "exec " + REMOTE + " " + RUN_SECONDS + " " + gap + " " + taps + " 2>&1";
            final IRemoteProcess rp = svc.newProcess(new String[]{"sh", "-c", script}, null, null);
            final ParcelFileDescriptor pfd = rp.getInputStream();
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    readOutput(pfd);
                }
            });
            reader.setDaemon(true);
            reader.start();
            TapState.log("Middleman starting (" + taps + " taps, " + gap + " ms gap)...");
            return true;
        } catch (Throwable e) {
            return fail("Start failed: " + e);
        }
    }

    private static boolean fail(String msg) {
        starting = false;
        on = false;
        lastError = msg;
        TapState.log(msg);
        return false;
    }

    private static void readOutput(ParcelFileDescriptor pfd) {
        try {
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(pfd), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                TapState.log("tm: " + line);
                if (line.startsWith("ON for")) {
                    on = true;
                    starting = false;
                } else if (line.startsWith("OFF")) {
                    on = false;
                    starting = false;
                } else if (line.startsWith("No touchscreen") || line.startsWith("uhid")
                        || line.startsWith("Bad screen") || line.startsWith("grab")) {
                    lastError = line;
                }
            }
        } catch (Throwable ignored) {
        }
        on = false;
        starting = false;
        TapState.log("Middleman is off.");
    }

    /** Asks the helper to stop. Safe to call from any thread. */
    public static void stopAsync() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                stopSync();
            }
        });
        t.setDaemon(true);
        t.start();
    }

    /** Asks the helper to stop and waits a moment for the kill command. */
    public static void stopSync() {
        try {
            if (!Shizuku.pingBinder()) {
                on = false;
                starting = false;
                return;
            }
            IShizukuService svc = service();
            String out = readAll(svc.newProcess(new String[]{"sh", "-c",
                    "for p in $(pidof tm); do kill -TERM $p; done; echo KILLED"}, null, null));
            TapState.log("Stop: " + out.trim());
        } catch (Throwable e) {
            TapState.log("Stop failed: " + e);
        }
    }

    private static void copyAsset(Context ctx, String name, File dst) throws Exception {
        InputStream in = ctx.getAssets().open(name);
        File tmp = new File(dst.getParentFile(), name + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        in.close();
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) throw new Exception("Could not write " + dst);
    }
}
