package com.mhc_works.tvhome;

import java.util.List;

/**
 * live_tv_banner: the station the Live TV app names in its own banner after a channel change, so Recent TV also
 * knows stations picked inside that app (docs/adr/0006-recent-tv-reads-the-live-tv-banner.md). Pure; InputKeyService
 * reads the two texts.
 */
final class LiveTvBanner {
    /**
     * The same banner counts again once the Live TV app sent no event showing it for this long: the viewer came back
     * to that station. shortcut: a banner that stays on screen without redrawing for a minute counts again too, which
     * only records the same station twice; track the banner leaving the screen if that ever reorders the row.
     */
    static final long GONE_MS = 60_000;

    private LiveTvBanner() { }

    /** The banner's two views by their full ids. */
    static final class Ids {
        final String number;
        final String name;

        Ids(String number, String name) {
            this.number = number;
            this.name = name;
        }
    }

    /** The views named by the key's value, "number_id,name_id"; null when the value or the package is unset. */
    static Ids ids(String value, String pkg) {
        String[] parts = value.split(",");
        if (pkg.isEmpty() || parts.length != 2) return null;
        String number = parts[0].trim(), name = parts[1].trim();
        if (number.isEmpty() || name.isEmpty()) return null;
        return new Ids(pkg + ":id/" + number, pkg + ":id/" + name);
    }

    /** A banner to count: another station than the one read last, or the same one after it was gone. */
    static boolean fresh(String seen, String last, long sinceLastMs) {
        return !seen.equals(last) || sinceLastMs > GONE_MS;
    }

    /** The station with this name and number, else the only one with this name; null rather than a guess. */
    static TvChannels.Channel match(String number, String name, List<TvChannels.Channel> channels) {
        if (name == null || name.trim().isEmpty()) return null;
        String num = number == null ? "" : number.trim();
        TvChannels.Channel byName = null;
        int named = 0;
        for (TvChannels.Channel c : channels) {
            if (!c.name.trim().equalsIgnoreCase(name.trim())) continue;
            if (c.number.trim().equals(num)) return c;
            byName = c;
            named++;
        }
        return named == 1 ? byName : null;
    }
}
