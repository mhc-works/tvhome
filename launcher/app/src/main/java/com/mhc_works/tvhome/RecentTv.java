package com.mhc_works.tvhome;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

/** Inputs and channels opened from the launcher, newest first. The system's watched-programs table needs a
 *  privileged permission, so the launcher keeps its own list in filesDir. */
final class RecentTv {
    private static final String TAG = "TvHome.RecentTv";
    static final String INPUT = "input";
    static final String CHANNEL = "channel";
    static final int MAX_ENTRIES = 20;
    static final long MAX_AGE_MS = 60L * Usage.DAY_MS;
    private static final int MAX_BYTES = 64 * 1024;

    private RecentTv() { }

    static final class Entry {
        final String kind;
        final String id;
        final long timestamp;

        Entry(String kind, String id, long timestamp) {
            this.kind = kind;
            this.id = id;
            this.timestamp = timestamp;
        }

        String key() { return RecentTv.key(kind, id); }
    }

    /** Hidden-item key, "tv:input:<id>" or "tv:channel:<id>". */
    static String key(String kind, String id) {
        return "tv:" + kind + ":" + id;
    }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "recent_tv.json");
    }

    static synchronized void record(Context ctx, String kind, String id) {
        write(ctx, merge(read(ctx), new Entry(kind, id, System.currentTimeMillis()), System.currentTimeMillis()));
    }

    /** Newest first, without entries whose input or channel is gone. Channels are kept when they cannot be
     *  checked (no listings permission). Blocking: reads the channel table. */
    static synchronized List<Entry> list(Context ctx) {
        List<Entry> entries = read(ctx);
        boolean moved = false;
        Set<String> inputs = new HashSet<>();
        for (TvInputs.Input i : TvInputs.list(ctx)) inputs.add(i.id);
        Set<String> channels = null;
        if (!WatchNext.missingPermission(ctx)) {
            channels = new HashSet<>();
            List<TvChannels.Channel> listed = TvChannels.list(ctx);
            for (TvChannels.Channel c : listed) channels.add(String.valueOf(c.id));
            String wanted = Config.load(ctx).get(ConfigKeys.LIVE_TV_CHANNEL_LIST);
            if (!wanted.isEmpty()) {
                List<Entry> homed = rehome(entries, channels,
                        id -> TvChannels.sameStation(ctx, id, wanted, listed));
                moved = homed != entries;
                entries = homed;
            }
        }
        List<Entry> kept = prune(entries, inputs, channels);
        if (moved || kept.size() != entries.size()) write(ctx, kept);
        return kept;
    }

    static synchronized String lastInput(Context ctx) {
        for (Entry e : read(ctx)) if (INPUT.equals(e.kind)) return e.id;
        return null;
    }

    /** Only the station entries, in the given order: Home shows no input as a card.
     *  shortcut: input entries take places of the MAX_ENTRIES cap, so the row shows fewer stations; fine for a
     *  handful of inputs, count the kinds apart if that grows. */
    static List<Entry> stations(List<Entry> entries) {
        List<Entry> stations = new ArrayList<>();
        for (Entry e : entries) if (CHANNEL.equals(e.kind)) stations.add(e);
        return stations;
    }

    /** Puts the entry first, replaces an older one for the same target, drops stale ones, caps the list. */
    static List<Entry> merge(List<Entry> entries, Entry entry, long now) {
        List<Entry> next = new ArrayList<>();
        next.add(entry);
        for (Entry e : entries) {
            if (!e.key().equals(entry.key()) && now - e.timestamp <= MAX_AGE_MS) next.add(e);
        }
        next.sort((a, b) -> Long.compare(b.timestamp, a.timestamp));
        return next.size() > MAX_ENTRIES ? new ArrayList<>(next.subList(0, MAX_ENTRIES)) : next;
    }

    /**
     * A channel entry whose id is not offered takes the id newId gives for it: the same station in the channel
     * list in use (live_tv_channel_list). Null from newId leaves it to prune. One entry per target, the first,
     * which is the newest in a list read newest first. Returns entries itself when nothing moved.
     */
    static List<Entry> rehome(List<Entry> entries, Set<String> channelIds, UnaryOperator<String> newId) {
        List<Entry> out = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        boolean moved = false;
        for (Entry e : entries) {
            String id = CHANNEL.equals(e.kind) && !channelIds.contains(e.id) ? newId.apply(e.id) : null;
            Entry next = id == null ? e : new Entry(CHANNEL, id, e.timestamp);
            moved |= id != null;
            if (keys.add(next.key())) out.add(next);
        }
        return moved ? out : entries;
    }

    /** A null id set means that kind cannot be checked, so its entries stay. */
    static List<Entry> prune(List<Entry> entries, Set<String> inputIds, Set<String> channelIds) {
        List<Entry> kept = new ArrayList<>();
        for (Entry e : entries) {
            Set<String> known = INPUT.equals(e.kind) ? inputIds : CHANNEL.equals(e.kind) ? channelIds : Set.of();
            if (known == null || known.contains(e.id)) kept.add(e);
        }
        kept.sort((a, b) -> Long.compare(b.timestamp, a.timestamp));
        return kept;
    }

    static String encode(List<Entry> entries) throws JSONException {
        JSONArray array = new JSONArray();
        for (Entry e : entries) {
            array.put(new JSONObject().put("kind", e.kind).put("id", e.id).put("ts", e.timestamp));
        }
        return new JSONObject().put("entries", array).toString();
    }

    static List<Entry> decode(String text) throws JSONException {
        List<Entry> entries = new ArrayList<>();
        JSONArray array = new JSONObject(text).optJSONArray("entries");
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            entries.add(new Entry(o.getString("kind"), o.getString("id"), o.optLong("ts")));
        }
        return entries;
    }

    private static List<Entry> read(Context ctx) {
        try {
            String text = StoredText.read(file(ctx), MAX_BYTES);
            return text == null ? new ArrayList<>() : decode(text);
        } catch (IOException | JSONException | RuntimeException e) {
            Log.w(TAG, "Could not read recent TV", e);
            return new ArrayList<>();
        }
    }

    private static void write(Context ctx, List<Entry> entries) {
        try {
            StoredText.write(file(ctx), encode(entries));
        } catch (IOException | JSONException | RuntimeException e) {
            Log.w(TAG, "Could not save recent TV", e);
        }
    }
}
