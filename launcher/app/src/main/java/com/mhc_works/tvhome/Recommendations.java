package com.mhc_works.tvhome;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Predicate;

/**
 * The Empfehlungen row: the titles the viewer's Apps publish on the TV as preview programs, grouped in their
 * Empfehlungskanäle (preview channels). Home only shows them and turns the shown window once a day; it never
 * picks or ranks titles itself.
 */
final class Recommendations {
    /** Titles in the row at most. */
    static final int LIMIT = 20;
    /** What Home loads: {@link #LIMIT} shown plus spare titles that fill the row from the end when one is hidden. */
    static final int RESERVE = 2 * LIMIT;
    /** A day count that turns nothing: the Apps keep their published order and every queue stays as it is. */
    /** The hour of the TV's clock at which a new day of the row starts. */
    static final int DAY_START_HOUR = 4;
    static final long STATIC_DAY = Long.MIN_VALUE;
    /** Film or series, as the App says; UNKNOWN when it says neither. */
    static final int UNKNOWN = 0, FILM = 1, SERIES = 2;
    private static final String TAG = "TvHome.Recommendations";
    private static final String[] CHANNEL_COLUMNS = {
            TvContract.Channels._ID,
            TvContract.Channels.COLUMN_PACKAGE_NAME,
            TvContract.Channels.COLUMN_TYPE,
            TvContract.Channels.COLUMN_BROWSABLE,
    };
    private static final String[] PROGRAM_COLUMNS = {
            TvContract.PreviewPrograms._ID,
            TvContract.PreviewPrograms.COLUMN_PACKAGE_NAME,
            TvContract.PreviewPrograms.COLUMN_CHANNEL_ID,
            TvContract.PreviewPrograms.COLUMN_TITLE,
            TvContract.PreviewPrograms.COLUMN_EPISODE_TITLE,
            TvContract.PreviewPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContract.PreviewPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI,
            TvContract.PreviewPrograms.COLUMN_THUMBNAIL_URI,
            TvContract.PreviewPrograms.COLUMN_INTENT_URI,
            TvContract.PreviewPrograms.COLUMN_END_TIME_UTC_MILLIS,
            TvContract.PreviewPrograms.COLUMN_CONTENT_ID,
            TvContract.PreviewPrograms.COLUMN_TYPE,
            TvContract.PreviewPrograms.COLUMN_RELEASE_DATE,
            TvContract.PreviewPrograms.COLUMN_WEIGHT,
    };

    private Recommendations() { }

    /** One preview program as plain values. */
    static final class Program {
        final String pkg;
        /** Its Empfehlungskanal. */
        final long channelId;
        /** The Empfehlungskanal is marked visible (browsable) on the TV. */
        final boolean channelVisible;
        /** The Empfehlungskanal's place among its App's channels, and the title's place in it; lower comes first. */
        final long channelOrder, order;
        final String title;
        /** "S1E2 Episode title", or null. */
        final String subtitle;
        final String artwork;
        final String deepLink;
        /** When a live programme ends; 0 when it does not say. */
        final long endTime;
        final String contentId;
        /** FILM, SERIES or UNKNOWN. */
        final int kind;
        /** The release year; 0 when unknown. */
        final int year;

        Program(String pkg, long channelId, boolean channelVisible, long channelOrder, long order, String title,
                String subtitle, String artwork, String deepLink, long endTime, String contentId, int kind, int year) {
            this.pkg = pkg;
            this.channelId = channelId;
            this.channelVisible = channelVisible;
            this.channelOrder = channelOrder;
            this.order = order;
            this.title = title;
            this.subtitle = subtitle;
            this.artwork = artwork;
            this.deepLink = deepLink;
            this.endTime = endTime;
            this.contentId = contentId;
            this.kind = kind;
            this.year = year;
        }

        /** As a Weiterschauen card without progress, so it shares that card and its launch path. */
        WatchItem card() {
            WatchItem item = new WatchItem(pkg, contentId, title, subtitle, artwork, deepLink, 0, -1f);
            item.kind = kind;
            item.year = year;
            return item;
        }
    }

    /**
     * The row, in order: per App only its visible Empfehlungskanäle (its first one when it marks none), in the App's
     * own order; the Apps take turns, up to {@code limit}. Titles in {@code watching}, ended programmes, Apps that
     * cannot be launched and what {@code hidden} says are left out and take no slot. An App with more titles than it
     * can fill has its queue turned by {@code day} (see {@link #day}), so the window moves once a day, and the Apps
     * take turns in an order shuffled by {@code day} (the same day, the same order); hiding never changes either.
     * {@link #STATIC_DAY} turns nothing.
     */
    static List<Program> select(List<Program> programs, List<WatchItem> watching, Predicate<String> launchable,
                                Predicate<Program> hidden, long now, int limit, long day) {
        Set<String> watchIds = new HashSet<>(), watchTitles = new HashSet<>();
        for (WatchItem w : watching) {
            if (w.id != null) watchIds.add(w.pkg + "\0" + w.id);
            if (w.title != null) watchTitles.add(WatchHistory.key(w.pkg, w.title));
        }
        // The first channel of each App, for Apps that mark none visible.
        Map<String, Program> firstChannel = new HashMap<>();
        Set<String> anyVisible = new HashSet<>();
        for (Program p : programs) {
            if (p.channelVisible) anyVisible.add(p.pkg);
            Program first = firstChannel.get(p.pkg);
            if (first == null || p.channelOrder < first.channelOrder
                    || (p.channelOrder == first.channelOrder && p.channelId < first.channelId)) {
                firstChannel.put(p.pkg, p);
            }
        }
        List<Program> sorted = new ArrayList<>(programs);
        sorted.sort((a, b) -> a.channelOrder != b.channelOrder ? Long.compare(a.channelOrder, b.channelOrder)
                : a.channelId != b.channelId ? Long.compare(a.channelId, b.channelId) : Long.compare(a.order, b.order));
        // Each App's queue in its own order; Apps in the order they first appear.
        Map<String, List<Program>> byApp = new LinkedHashMap<>();
        Map<String, Boolean> canLaunch = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (Program p : sorted) {
            if (p.title == null || p.title.trim().isEmpty()) continue;
            boolean channelShown = anyVisible.contains(p.pkg) ? p.channelVisible
                    : p.channelId == firstChannel.get(p.pkg).channelId;
            if (!channelShown) continue;
            if (p.endTime > 0 && p.endTime <= now) continue;
            if (p.contentId != null && watchIds.contains(p.pkg + "\0" + p.contentId)) continue;
            if (watchTitles.contains(WatchHistory.key(p.pkg, p.title))) continue;
            Boolean ok = canLaunch.get(p.pkg);
            if (ok == null) {
                ok = launchable.test(p.pkg);
                canLaunch.put(p.pkg, ok);
            }
            if (!ok) continue;
            // The same title in two of an App's channels shows once.
            if (!seen.add(WatchHistory.key(p.pkg, p.title))) continue;
            List<Program> queue = byApp.get(p.pkg);
            if (queue == null) byApp.put(p.pkg, queue = new ArrayList<>());
            queue.add(p);
        }
        boolean turning = day != STATIC_DAY;
        // Each queue is turned before hidden titles leave it, so a hide never moves the window.
        // The places an App can fill: its share of the row's limit, rounded up.
        int places = (Math.min(limit, LIMIT) + byApp.size() - 1) / Math.max(1, byApp.size());
        for (Map.Entry<String, List<Program>> e : byApp.entrySet()) {
            List<Program> queue = e.getValue();
            if (turning && queue.size() > places) {
                Collections.rotate(queue, (int) -Math.floorMod(day, (long) queue.size()));
            }
            List<Program> shown = new ArrayList<>();
            for (Program p : queue) if (!hidden.test(p)) shown.add(p);
            e.setValue(shown);
        }
        List<List<Program>> apps = new ArrayList<>(byApp.values());
        if (turning) Collections.shuffle(apps, new Random(day));
        List<Program> out = new ArrayList<>();
        for (int turn = 0; out.size() < limit; turn++) {
            boolean any = false;
            for (List<Program> queue : apps) {
                if (turn >= queue.size()) continue;
                any = true;
                out.add(queue.get(turn));
                if (out.size() >= limit) break;
            }
            if (!any) break;
        }
        return out;
    }

    /** The day count the row turns by: whole days since 1970 by the TV's clock, a new day starting at 4:00. */
    static long day(long now, TimeZone zone) {
        return Math.floorDiv(now + zone.getOffset(now) - DAY_START_HOUR * 3_600_000L, 86_400_000L);
    }

    /** Blocking (reads the TV provider); call off the main thread. Empty without the permission. */
    static List<Program> read(Context ctx) {
        if (WatchNext.missingPermission(ctx)) return Collections.emptyList();
        ContentResolver resolver = ctx.getContentResolver();
        // Preview channels by id: their App's channels in the order the App created them.
        Map<Long, Boolean> visible = new HashMap<>();
        try (Cursor c = resolver.query(TvContract.Channels.CONTENT_URI, CHANNEL_COLUMNS, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (!TvContract.Channels.TYPE_PREVIEW.equals(c.getString(2))) continue;
                visible.put(c.getLong(0), c.getInt(3) == 1);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not read the preview channels: " + e);
            return Collections.emptyList();
        }
        List<Program> out = new ArrayList<>();
        try (Cursor c = resolver.query(TvContract.PreviewPrograms.CONTENT_URI, PROGRAM_COLUMNS, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String pkg = c.getString(1);
                long channel = c.getLong(2);
                Boolean shown = visible.get(channel);
                if (pkg == null || shown == null) continue;
                String poster = c.getString(7);
                // A higher weight is more relevant to the App; equal weights keep the order the App added them in.
                long order = c.isNull(14) ? c.getLong(0) : -c.getLong(14) * 1_000_000_000L + c.getLong(0);
                out.add(new Program(pkg, channel, shown, channel, order, trim(c.getString(3)),
                        WatchNext.subtitle(c.getString(4), c.getString(5), c.getString(6)),
                        poster != null ? poster : c.getString(8), blankToNull(c.getString(9)),
                        c.isNull(10) ? 0 : c.getLong(10), blankToNull(c.getString(11)), kind(c.getInt(12)),
                        year(c.getString(13))));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not read the preview programs: " + e);
        }
        return out;
    }

    /**
     * What Home loads for the row: up to {@link #RESERVE} titles, selected, the chosen titles' pictures checked. Home
     * shows the first {@link #LIMIT} that are not hidden, so a hide needs no reload. Blocking.
     */
    static List<Program> items(Context ctx, List<WatchItem> watching, Predicate<Program> hidden) {
        List<Program> all = read(ctx);
        long now = System.currentTimeMillis();
        List<Program> row = select(all, watching, pkg -> AppEntries.launchable(ctx.getPackageManager(), pkg),
                hidden, now, RESERVE, day(now, TimeZone.getDefault()));
        List<Program> out = new ArrayList<>();
        for (Program p : row) {
            String art = WatchNext.usable(ctx.getContentResolver(), p.artwork);
            out.add(art == null ? new Program(p.pkg, p.channelId, p.channelVisible, p.channelOrder, p.order, p.title,
                    p.subtitle, null, p.deepLink, p.endTime, p.contentId, p.kind, p.year) : p);
        }
        return out;
    }

    /** The Apps with Empfehlungen the row could show now, before hiding, in the row's order. Blocking. */
    static List<String> feedingApps(Context ctx) {
        List<String> out = new ArrayList<>();
        for (Program p : select(read(ctx), Collections.<WatchItem>emptyList(),
                pkg -> AppEntries.launchable(ctx.getPackageManager(), pkg), p -> false, System.currentTimeMillis(),
                Integer.MAX_VALUE, STATIC_DAY)) {
            if (!out.contains(p.pkg)) out.add(p.pkg);
        }
        return out;
    }

    /** TvContract.PreviewPrograms TYPE_*: a movie is a film; a series, season or episode is a series. */
    static int kind(int type) {
        switch (type) {
            case TvContract.PreviewPrograms.TYPE_MOVIE: return FILM;
            case TvContract.PreviewPrograms.TYPE_TV_SERIES:
            case TvContract.PreviewPrograms.TYPE_TV_SEASON:
            case TvContract.PreviewPrograms.TYPE_TV_EPISODE: return SERIES;
            default: return UNKNOWN;
        }
    }

    /** The year of a release date such as "2019" or "2019-05-01"; 0 when there is none. */
    static int year(String releaseDate) {
        if (releaseDate == null) return 0;
        String s = releaseDate.trim();
        if (s.length() < 4) return 0;
        try {
            int y = Integer.parseInt(s.substring(0, 4));
            return y >= 1880 && y <= 2200 ? y : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
}
