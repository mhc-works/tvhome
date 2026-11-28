package com.mhc_works.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The order of the apps used last, from the foreground events of the last day: the Last apps panel and the
 * Previous app action. Pure; Usage reads the events and LastAppsAction acts on the answer.
 */
final class LastApps {
    /** The panel shows at most this many apps. */
    static final int LIMIT = 8;

    /** System dialogs: an app in front of them is still the front app, so their events are not looked at. */
    private static final Set<String> DIALOGS = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller", "com.android.packageinstaller",
            "com.google.android.packageinstaller"));

    /** An app that came to the foreground. */
    static final class Event {
        final String pkg;
        final long time;

        Event(String pkg, long time) {
            this.pkg = pkg;
            this.time = time;
        }
    }

    private LastApps() { }

    /**
     * The apps by last time in front, newest first, each once; excluded (the launcher, Home, the TV's settings),
     * dialogs and non-launchable ones dropped, at most {@code limit}.
     */
    static List<String> order(List<Event> events, Set<String> excluded, Predicate<String> launchable, int limit) {
        List<Event> sorted = byTime(events);
        List<String> out = new ArrayList<>();
        for (int i = sorted.size() - 1; i >= 0 && out.size() < limit; i--) {
            String pkg = sorted.get(i).pkg;
            if (excluded.contains(pkg) || DIALOGS.contains(pkg) || out.contains(pkg)) continue;
            if (launchable.test(pkg)) out.add(pkg);
        }
        return out;
    }

    /**
     * The app Previous app switches to: the most recent app that is not the one in front (the last package in the
     * foreground, dialogs apart; from Home that is the most recent app itself). Null when there is none.
     */
    static String previous(List<Event> events, Set<String> excluded, Predicate<String> launchable) {
        List<String> order = order(events, excluded, launchable, LIMIT);
        String front = null;
        List<Event> sorted = byTime(events);
        for (int i = sorted.size() - 1; i >= 0 && front == null; i--) {
            if (!DIALOGS.contains(sorted.get(i).pkg)) front = sorted.get(i).pkg;
        }
        for (String pkg : order) if (!pkg.equals(front)) return pkg;
        return null;
    }

    private static List<Event> byTime(List<Event> events) {
        List<Event> sorted = new ArrayList<>(events);
        // Stable, so events at the same time keep the order they were read in.
        Collections.sort(sorted, (a, b) -> Long.compare(a.time, b.time));
        return sorted;
    }
}
