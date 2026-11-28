package com.mhc_works.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Stops this launcher being a Home candidate when it keeps crashing, so Android hands Home to the stock launcher and
 * the TV is never left in a crash loop. It stays when no other Home is enabled. Crash times live in filesDir; the
 * handler writes them synchronously.
 */
final class CrashGuard {
    private static final String TAG = "TvHomeCrash";
    static final int CRASH_LIMIT = 3;
    static final long WINDOW_MS = 2 * 60_000L;
    private static final String CRASHES = "crashes";
    /** They answer HOME but are no launcher: the setup wizard, Settings, provisioning (as in tools/check.py). */
    private static final List<String> NOT_LAUNCHERS = Arrays.asList("com.google.android.tungsten.setupwraith",
            "com.android.tv.settings", "com.android.settings", "com.android.provision");

    private CrashGuard() { }

    /** The crash times still inside the window, plus now. */
    static List<Long> record(List<Long> prior, long now) {
        List<Long> out = new ArrayList<>();
        for (long t : prior) {
            if (t <= now && now - t < WINDOW_MS) out.add(t);
        }
        out.add(now);
        return out;
    }

    static boolean tripped(List<Long> recent) {
        return recent.size() >= CRASH_LIMIT;
    }

    static List<Long> parse(String text) {
        List<Long> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            try {
                out.add(Long.parseLong(line.trim()));
            } catch (NumberFormatException ignored) {
                // skip a torn line
            }
        }
        return out;
    }

    static String format(List<Long> times) {
        StringBuilder sb = new StringBuilder();
        for (long t : times) sb.append(t).append('\n');
        return sb.toString();
    }

    static void install(Context ctx) {
        Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                onCrash(app);
            } catch (Throwable ignored) {
                // never let the guard hide the original crash
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    /** The app was updated: stand in as Home again. */
    static void restoreHome(Context ctx) {
        new File(ctx.getFilesDir(), CRASHES).delete();
        setHome(ctx, true);
    }

    private static void onCrash(Context app) {
        File crashes = new File(app.getFilesDir(), CRASHES);
        List<Long> recent = record(parse(read(crashes)), System.currentTimeMillis());
        write(crashes, format(recent));
        if (!tripped(recent)) return;
        crashes.delete();
        if (!otherHome(app)) {
            Log.w(TAG, "Crash loop: no other Home is enabled, staying");
            return;
        }
        setHome(app, false);
        Log.w(TAG, "Crash loop: stopped being a Home candidate");
    }

    /** Whether a Home activity can take over: another app's launcher, not a stand-in for the locked boot. */
    static boolean standsIn(String pkg, String activity, int priority, String ours) {
        return !ours.equals(pkg) && !NOT_LAUNCHERS.contains(pkg)
                && priority >= 0 && !activity.endsWith("FallbackHome");   // Android's answers HOME at -1000
    }

    /** With the stock launcher disabled, switching ours off would leave the TV without a Home. */
    private static boolean otherHome(Context app) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        String ours = app.getPackageName();
        for (ResolveInfo r : app.getPackageManager().queryIntentActivities(home, 0)) {
            ActivityInfo a = r.activityInfo;
            if (a != null && standsIn(a.packageName, a.name, r.priority, ours)) return true;
        }
        return false;
    }

    /** Our Home activity on or off; off, Android offers Home to the next launcher that is enabled. */
    private static void setHome(Context app, boolean on) {
        app.getPackageManager().setComponentEnabledSetting(new ComponentName(app, MainActivity.class),
                on ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
    }

    private static String read(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void write(File f, String text) {
        try {
            Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // nothing more the handler can do
        }
    }
}
