package com.mhc_works.tvhome;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Per-package last use from UsageStatsManager; empty until usage access is granted. */
final class Usage {
    static final long DAY_MS = 24L * 60 * 60 * 1000;

    /**
     * The end of every usage query: open, not now. When the clock jumps forward at boot (the TA5's clock lags after
     * a cold start until the network corrects it), Android moves its stored usage windows by the same jump, so the
     * window it records into starts in the future. A query that ends now skips that window and finds nothing until
     * the clock catches up; one that ends later reads it, and inWindow drops the moved times.
     */
    static final long QUERY_END = Long.MAX_VALUE;

    private Usage() { }

    static Map<String, Long> lastUsed(Context ctx, int days) {
        UsageStatsManager manager = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null) return Collections.emptyMap();
        long now = System.currentTimeMillis();
        long windowMs = days * DAY_MS;
        List<UsageStats> stats = manager.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - windowMs, QUERY_END);
        if (stats == null) return Collections.emptyMap();
        // Each window's record on its own, not Android's aggregate: there a moved time would hide a valid one.
        List<LastApps.Event> records = new ArrayList<>();
        for (UsageStats windowStats : stats) {
            records.add(new LastApps.Event(windowStats.getPackageName(), windowStats.getLastTimeUsed()));
        }
        // shortcut: tested on a jump of days only; check again if the clock ever resets to 1970.
        return latestInWindow(records, now, windowMs);
    }

    /** Each package's latest time that lies in the window ending now; a package without one is left out. */
    static Map<String, Long> latestInWindow(List<LastApps.Event> records, long now, long windowMs) {
        Map<String, Long> result = new HashMap<>();
        for (LastApps.Event record : records) {
            if (!inWindow(record.time, now, windowMs)) continue;
            Long known = result.get(record.pkg);
            if (known == null || record.time > known) result.put(record.pkg, record.time);
        }
        return result;
    }

    /** Whether a usage time lies in the window that ends now; a time after now is one a clock jump moved. */
    static boolean inWindow(long time, long now, long windowMs) {
        return time >= now - windowMs && time <= now;
    }
}
