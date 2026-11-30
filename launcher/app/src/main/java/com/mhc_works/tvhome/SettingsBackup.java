package com.mhc_works.tvhome;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * A file with the choices made on the TV: {@code {"kind": "tvhome-settings", "version": 1, "config": {...},
 * "hidden": [...], "watchlist": [...]}}. "config" carries the remote button mappings too (app_keys,
 * settings_key_keycodes, input_key_keycodes). Only the keys {@link ConfigKeys} marks backed up are written or read
 * back, so nothing else the launcher keeps can end up in a backup.
 */
final class SettingsBackup {
    static final String KIND = "tvhome-settings";
    static final int VERSION = 1;
    static final String FILE_NAME = "launcher-settings.json";
    static final int MAX_BYTES = 256 * 1024;

    private SettingsBackup() { }

    /** Why a file was refused. */
    static final class Invalid extends Exception {
        final boolean newer;

        Invalid(String message, boolean newer) {
            super(message);
            this.newer = newer;
        }
    }

    /** What a backup would set: the config keys it holds and the hidden items. */
    static final class Parsed {
        final JSONObject config = new JSONObject();
        final List<HiddenItems.Item> hidden = new ArrayList<>();
        /** The Merkliste in the file, newest first. */
        final List<Merkliste.Entry> watchlist = new ArrayList<>();
        /** Config keys in the file that were unknown or had the wrong type. */
        final List<String> skipped = new ArrayList<>();
    }

    /** What applying a backup changes on this TV. */
    static final class Preview {
        final List<String> changedKeys = new ArrayList<>();
        int newHidden;
        int newWatchlist;

        boolean isEmpty() {
            return changedKeys.isEmpty() && newHidden == 0 && newWatchlist == 0;
        }
    }

    static String export(JSONObject userRoot) throws JSONException {
        JSONObject root = UserSettings.migrate(userRoot);
        JSONObject config = new JSONObject();
        JSONObject have = root.getJSONObject(UserSettings.CONFIG);
        for (ConfigKey<?> key : keys()) {
            Object value = have.opt(key.name);
            if (value != null && ConfigKeys.fits(key, value)) config.put(key.name, value);
        }
        return new JSONObject().put("kind", KIND).put("version", VERSION).put("config", config)
                .put("hidden", HiddenItems.encode(HiddenItems.decode(root.getJSONArray(UserSettings.HIDDEN))))
                .put("watchlist", Merkliste.encode(Merkliste.decode(root.optJSONArray(UserSettings.WATCHLIST))))
                .toString(2);
    }

    static Parsed parse(String text) throws Invalid {
        JSONObject root;
        try {
            if (!text.isEmpty() && text.charAt(0) == 0xFEFF) text = text.substring(1);
            root = new JSONObject(text);
        } catch (JSONException e) {
            throw new Invalid("not JSON", false);
        }
        if (!KIND.equals(root.optString("kind"))) throw new Invalid("not a settings backup", false);
        int version = root.optInt("version", 0);
        if (version > VERSION) throw new Invalid("newer version " + version, true);
        if (version < 1) throw new Invalid("no version", false);
        Parsed out = new Parsed();
        JSONObject config = root.optJSONObject("config");
        for (Iterator<String> it = config == null ? new JSONObject().keys() : config.keys(); it.hasNext(); ) {
            String key = it.next();
            ConfigKey<?> type = ConfigKeys.named(key);
            Object value = config.opt(key);
            if (type == null || !type.backedUp() || !ConfigKeys.fits(type, value)) {
                out.skipped.add(key);
                continue;
            }
            try {
                out.config.put(key, value);
            } catch (JSONException e) {
                out.skipped.add(key);
            }
        }
        out.hidden.addAll(HiddenItems.decode(root.optJSONArray("hidden")));
        out.watchlist.addAll(Merkliste.decode(root.optJSONArray("watchlist")));
        return out;
    }

    static Preview preview(JSONObject userRoot, Parsed backup) throws JSONException {
        JSONObject root = UserSettings.migrate(userRoot);
        JSONObject have = root.getJSONObject(UserSettings.CONFIG);
        Preview out = new Preview();
        for (Iterator<String> it = backup.config.keys(); it.hasNext(); ) {
            String key = it.next();
            if (!String.valueOf(have.opt(key)).equals(String.valueOf(backup.config.opt(key)))) out.changedKeys.add(key);
        }
        Collections.sort(out.changedKeys);
        Set<String> known = HiddenItems.keys(HiddenItems.decode(root.getJSONArray(UserSettings.HIDDEN)));
        for (HiddenItems.Item item : backup.hidden) if (!known.contains(item.key)) out.newHidden++;
        List<Merkliste.Entry> watchlist = Merkliste.decode(root.optJSONArray(UserSettings.WATCHLIST));
        for (Merkliste.Entry e : backup.watchlist) if (!Merkliste.contains(watchlist, e)) out.newWatchlist++;
        return out;
    }

    /** The backup's keys win over this TV's; what the file does not mention stays, and hidden items are added. */
    static void apply(JSONObject userRoot, Parsed backup) throws JSONException {
        JSONObject config = userRoot.getJSONObject(UserSettings.CONFIG);
        for (Iterator<String> it = backup.config.keys(); it.hasNext(); ) {
            String key = it.next();
            config.put(key, backup.config.get(key));
        }
        // A file from before the order was kept names only the rows that are on; it replaces this TV's newer choice.
        if (backup.config.has(HomeRows.LEGACY_KEY) && !backup.config.has(HomeRows.ORDER_KEY)
                && !backup.config.has(HomeRows.OFF_KEY)) {
            config.remove(HomeRows.ORDER_KEY);
            config.remove(HomeRows.OFF_KEY);
        }
        List<HiddenItems.Item> hidden = HiddenItems.decode(userRoot.getJSONArray(UserSettings.HIDDEN));
        for (HiddenItems.Item item : backup.hidden) {
            boolean present = false;
            for (HiddenItems.Item h : hidden) present |= h.key.equals(item.key);
            if (!present) hidden = HiddenItems.add(hidden, item.key, item.label);
        }
        userRoot.put(UserSettings.HIDDEN, HiddenItems.encode(hidden));
        // Entries this TV lacks go behind its own, in the file's order (so on a TV with its own entries the file's
        // order is kept among the new ones only); titles it has stay where they are.
        List<Merkliste.Entry> watchlist = Merkliste.decode(userRoot.optJSONArray(UserSettings.WATCHLIST));
        for (Merkliste.Entry e : backup.watchlist) if (!Merkliste.contains(watchlist, e)) watchlist.add(e);
        userRoot.put(UserSettings.WATCHLIST, Merkliste.encode(watchlist));
    }

    /** The keys a backup carries, from the table. */
    static List<ConfigKey<?>> keys() {
        List<ConfigKey<?>> out = new ArrayList<>();
        for (ConfigKey<?> key : ConfigKeys.all()) if (key.backedUp()) out.add(key);
        return out;
    }
}
