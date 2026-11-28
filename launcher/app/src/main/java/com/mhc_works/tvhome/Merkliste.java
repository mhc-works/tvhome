package com.mhc_works.tvhome;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * The Merkliste: titles the viewer wants to watch later, kept on the TV in {@link UserSettings} under
 * {@link UserSettings#WATCHLIST}, newest first and without a limit. It is independent of {@link HiddenItems}, and the
 * Apps' own lists are never read. The list functions are pure; {@link #list}, {@link #save}, {@link #forget} and
 * {@link #forgetStarted} are the only ones that touch the store, and every write goes through
 * {@link UserSettings#edit}, which is synchronized, so the loader thread and a menu action never lose each other's
 * write.
 */
final class Merkliste {
    private Merkliste() { }

    /** One gemerkt title: of an App, with the link into it when the App gives one. */
    static final class Entry {
        final String pkg;
        /** The App's content id; null or empty when it sets none. */
        final String id;
        final String title;
        /** A file path or a remote URI; null when there is no picture. */
        final String artwork;
        /** Null when the App gives no link: the card then opens the App. */
        final String deepLink;
        /** {@link Recommendations#FILM}, SERIES or UNKNOWN, and the release year (0: unknown), for Bewertungen. */
        final int kind, year;
        /** The App's name when it was gemerkt, for the card of an App that is gone; may be null. */
        final String appLabel;

        Entry(String pkg, String id, String title, String artwork, String deepLink, int kind, int year) {
            this(pkg, id, title, artwork, deepLink, kind, year, null);
        }

        private Entry(String pkg, String id, String title, String artwork, String deepLink, int kind, int year,
                String appLabel) {
            this.pkg = pkg;
            this.id = id;
            this.title = title;
            this.artwork = artwork;
            this.deepLink = deepLink;
            this.kind = kind;
            this.year = year;
            this.appLabel = appLabel;
        }

        Entry withAppLabel(String label) {
            return new Entry(pkg, id, title, artwork, deepLink, kind, year, label);
        }

        /** The Weiterschauen or Empfehlung card as it is gemerkt; the episode and the progress are not kept. */
        static Entry of(WatchItem card) {
            return new Entry(card.pkg, card.id, card.title, card.artwork, card.deepLink, card.kind, card.year);
        }

        /** The entry as a card, for the row. */
        WatchItem card() {
            WatchItem w = new WatchItem(pkg, id, title, null, artwork, deepLink, 0, -1f);
            w.kind = kind;
            w.year = year;
            return w;
        }
    }

    /**
     * Two cards are the same title from the same App with the same id, else with the same title text. With ids on
     * only some entries this is not transitive; the lists only use it to skip repeats, where that does not matter.
     */
    static boolean same(Entry a, Entry b) {
        if (a.pkg == null || !a.pkg.equals(b.pkg)) return false;
        if (!blank(a.id) && !blank(b.id)) return a.id.trim().equals(b.id.trim());
        return norm(a.title).equals(norm(b.title));
    }

    static boolean contains(List<Entry> list, Entry entry) {
        for (Entry e : list) if (same(e, entry)) return true;
        return false;
    }

    /** The entry first; a title already on the list leaves the list as it is. */
    static List<Entry> add(List<Entry> list, Entry entry) {
        if (contains(list, entry)) return new ArrayList<>(list);
        List<Entry> out = new ArrayList<>(list.size() + 1);
        out.add(entry);
        out.addAll(list);
        return out;
    }

    static List<Entry> remove(List<Entry> list, Entry entry) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : list) if (!same(e, entry)) out.add(e);
        return out;
    }

    static JSONArray encode(List<Entry> list) throws JSONException {
        JSONArray a = new JSONArray();
        for (Entry e : list) {
            JSONObject o = new JSONObject().put("pkg", e.pkg);
            if (!blank(e.id)) o.put("id", e.id);
            if (e.title != null) o.put("title", e.title);
            if (e.artwork != null) o.put("artwork", e.artwork);
            if (e.deepLink != null) o.put("link", e.deepLink);
            if (e.kind != Recommendations.UNKNOWN) o.put("kind", e.kind);
            if (e.year > 0) o.put("year", e.year);
            if (!blank(e.appLabel)) o.put("app", e.appLabel);
            a.put(o);
        }
        return a;
    }

    /** Skips malformed entries and repeats rather than dropping the whole list. */
    static List<Entry> decode(JSONArray a) {
        List<Entry> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            String pkg = o == null ? null : o.optString("pkg", null);
            String title = o == null ? null : o.optString("title", null);
            if (blank(pkg) || blank(title)) continue;
            Entry e = new Entry(pkg, o.optString("id", null), title, o.optString("artwork", null),
                    o.optString("link", null), o.optInt("kind", Recommendations.UNKNOWN), o.optInt("year", 0))
                    .withAppLabel(o.optString("app", null));
            if (!contains(out, e)) out.add(e);
        }
        return out;
    }

    /** Newest first. */
    static List<Entry> list(Context ctx) {
        return decode(UserSettings.read(ctx).optJSONArray(UserSettings.WATCHLIST));
    }

    /** Rewrites the stored list from the list as it is stored now. */
    private static boolean update(Context ctx, UnaryOperator<List<Entry>> change) {
        return UserSettings.edit(ctx, root -> root.put(UserSettings.WATCHLIST,
                encode(change.apply(decode(root.optJSONArray(UserSettings.WATCHLIST))))));
    }

    static boolean save(Context ctx, Entry entry) {
        return update(ctx, list -> add(list, entry));
    }

    static boolean forget(Context ctx, Entry entry) {
        return update(ctx, list -> remove(list, entry));
    }

    /** The cards as entries, in the same order. */
    static List<Entry> entriesOf(List<HomeCards.Watch> cards) {
        List<Entry> out = new ArrayList<>(cards.size());
        for (HomeCards.Watch c : cards) out.add(Entry.of(c.item));
        return out;
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    // ---- Nicht verfügbar ----

    /**
     * Whether the title is Nicht verfügbar: its App is not installed, or its link no longer opens. An entry
     * without a link only needs its App; a title that expired inside a working App is not recognised.
     */
    static boolean unavailable(Entry entry, Predicate<String> launchable, Predicate<Entry> linkOpens) {
        if (!launchable.test(entry.pkg)) return true;
        return !blank(entry.deepLink) && !linkOpens.test(entry);
    }

    // --- Weiterschauen removes a title from the Merkliste ---

    /** The list without the titles that are in Weiterschauen: the viewer has started them. */
    static List<Entry> withoutStarted(List<Entry> list, List<Entry> started) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : list) if (!contains(started, e)) out.add(e);
        return out;
    }

    /**
     * Takes the Weiterschauen cards off the stored list; a card without a title is no title and matches nothing.
     * Every card counts, also one the viewer hid from Weiterschauen: the title was started either way.
     */
    static void forgetStarted(Context ctx, List<WatchItem> watching) {
        List<Entry> started = new ArrayList<>();
        for (WatchItem w : watching) if (w.title != null) started.add(Entry.of(w));
        if (started.isEmpty()) return;
        List<Entry> now = list(ctx);
        if (withoutStarted(now, started).size() == now.size()) return;
        update(ctx, stored -> withoutStarted(stored, started));
    }
}
