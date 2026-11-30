package com.mhc_works.tvhome;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** The lastapps and prevapp actions: reads the foreground events and opens the panel or switches app. */
final class LastAppsAction {
    private static final long WINDOW_MS = Usage.DAY_MS;

    /** The app the last switch went to, so a quick second press does not wait for the usage events to show it. */
    private static String switchedTo;
    private static long switchedAt;

    private LastAppsAction() { }

    /** The foreground events of the last day, oldest first; empty without usage access. */
    private static List<LastApps.Event> events(Context ctx) {
        List<LastApps.Event> out = new ArrayList<>();
        UsageStatsManager manager = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null) return out;
        long now = System.currentTimeMillis();
        UsageEvents events = manager.queryEvents(now - WINDOW_MS, Usage.QUERY_END);
        UsageEvents.Event event = new UsageEvents.Event();
        long last = 0;
        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(event);
            if (event.getEventType() != UsageEvents.Event.MOVE_TO_FOREGROUND) continue;
            if (!Usage.inWindow(event.getTimeStamp(), now, WINDOW_MS)) continue;
            out.add(new LastApps.Event(event.getPackageName(), event.getTimeStamp()));
            last = Math.max(last, event.getTimeStamp());
        }
        if (switchedTo != null && switchedAt > last) out.add(new LastApps.Event(switchedTo, switchedAt));
        return out;
    }

    /** The launchable apps in the order of the panel, or null (with its toast shown) without usage access. */
    static List<String> apps(Context ctx) {
        if (!usageAllowed(ctx)) return null;
        return LastApps.order(events(ctx), excluded(ctx), launchable(ctx), LastApps.LIMIT);
    }

    /** Last apps: the panel over whatever is on screen. */
    static void panel(Context ctx) {
        List<String> apps = apps(ctx);
        if (apps == null) return;
        if (apps.size() < 2) {
            Toast.makeText(ctx, R.string.last_apps_none, Toast.LENGTH_SHORT).show();
            return;
        }
        open(ctx, new Intent(ctx, LastAppsActivity.class).putExtra(LastAppsActivity.EXTRA_APPS,
                apps.toArray(new String[0])));
    }

    /** Previous app: brings the task of the app used before the front one back, as it was. */
    static void previous(Context ctx) {
        if (!usageAllowed(ctx)) return;
        String pkg = LastApps.previous(events(ctx), excluded(ctx), launchable(ctx));
        if (pkg == null) {
            Toast.makeText(ctx, R.string.last_apps_none, Toast.LENGTH_SHORT).show();
            return;
        }
        switchTo(ctx, pkg);
    }

    /** Whether usage access is granted; the toast says so when it is not. */
    private static boolean usageAllowed(Context ctx) {
        if (Grants.usageGranted(ctx)) return true;
        Toast.makeText(ctx, R.string.last_apps_no_access, Toast.LENGTH_LONG).show();
        return false;
    }

    /** Opens the app's launch entry without CLEAR_TOP or CLEAR_TASK, so a task that is still there comes forward. */
    static void switchTo(Context ctx, String pkg) {
        Intent open = AppEntries.launch(ctx.getPackageManager(), pkg);
        if (open == null) return;
        switchedTo = pkg;
        switchedAt = System.currentTimeMillis();
        open(ctx, open);
    }

    private static void open(Context ctx, Intent intent) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException ignored) {
        }
    }

    private static Set<String> excluded(Context ctx) {
        // What the Home rows leave out stays out here: the launcher and stock apps, and the hidden apps.
        Set<String> excluded = new HashSet<>(PopularApps.excluded(ctx));
        excluded.addAll(Config.load(ctx).hiddenPackages);
        return excluded;
    }

    private static Predicate<String> launchable(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        return pkg -> AppEntries.launchable(pm, pkg);
    }
}
