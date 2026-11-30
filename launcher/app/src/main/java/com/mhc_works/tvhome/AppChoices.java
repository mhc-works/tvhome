package com.mhc_works.tvhome;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which Apps may appear in Weiterschauen and in Empfehlungen, for the checkmark lists in Launcher settings. An App
 * without its checkmark is Ausgeblendet for that row: the same key as "hide all of this App" by holding OK, so there is
 * one state, changed from two places. An App seen for the first time is checked.
 */
final class AppChoices {
    /** A row whose Apps can be chosen; {@link #id} is its home_rows id. */
    enum Row {
        WATCH(HomeRows.CONTINUE_WATCHING, HiddenItems.WATCH_APP, ConfigKeys.CONTINUE_WATCHING_HIDDEN_APPS),
        RECOMMENDED(HomeRows.RECOMMENDATIONS, HiddenItems.RECOMMENDED_APP, ConfigKeys.RECOMMENDATIONS_HIDDEN_APPS);

        final String id;
        /** Prefix of the key that hides all of one App's titles in this row. */
        final String appPrefix;
        /** The theme's or Geräteprofil's packages that start unchecked. */
        final ConfigKey<List<String>> presets;

        Row(String id, String appPrefix, ConfigKey<List<String>> presets) {
            this.id = id;
            this.appPrefix = appPrefix;
            this.presets = presets;
        }
    }

    /** Ausgeblendet keys a theme preset has already set, so a change on the TV is never undone by it. */
    static final String PRESETS_APPLIED = ConfigKeys.APP_PRESETS_APPLIED.name;

    private AppChoices() { }

    static final class Choice {
        final String pkg;
        final boolean checked;

        Choice(String pkg, boolean checked) {
            this.pkg = pkg;
            this.checked = checked;
        }
    }

    /** The key that hides every title of {@code pkg} in {@code row}. */
    static String key(Row row, String pkg) {
        return row.appPrefix + pkg;
    }

    /**
     * The Apps that feed {@code row} now, in the given order, then every App Ausgeblendet for it that feeds nothing
     * now; checked unless Ausgeblendet.
     */
    static List<Choice> choices(Row row, Collection<String> feeding, Collection<String> hidden) {
        Set<String> pkgs = new LinkedHashSet<>(feeding);
        for (String key : hidden) if (key.startsWith(row.appPrefix)) pkgs.add(key.substring(row.appPrefix.length()));
        List<Choice> out = new ArrayList<>();
        for (String pkg : pkgs) out.add(new Choice(pkg, !hidden.contains(key(row, pkg))));
        return out;
    }

    /** A checkmark set or removed: the App is shown again, or Ausgeblendet as if hidden by holding OK. */
    static List<HiddenItems.Item> check(List<HiddenItems.Item> items, Row row, String pkg, String label,
                                        boolean checked) {
        String key = key(row, pkg);
        return checked ? HiddenItems.remove(items, key) : HiddenItems.add(items, key, label);
    }

    static boolean check(Context ctx, Row row, String pkg, String label, boolean checked) {
        return checked ? HiddenItems.unhide(ctx, key(row, pkg)) : HiddenItems.hide(ctx, key(row, pkg), label);
    }

    /** The titles Ausgeblendet one by one in {@code row}. */
    static List<HiddenItems.Item> hiddenTitles(List<HiddenItems.Item> items, Row row) {
        List<HiddenItems.Item> out = new ArrayList<>();
        for (HiddenItems.Item item : items) if (isTitle(row, item.key)) out.add(item);
        return out;
    }

    private static boolean isTitle(Row row, String key) {
        if (row == Row.WATCH) return key.startsWith(HiddenItems.ENTRY) || key.startsWith(HiddenItems.WATCH);
        return key.startsWith(HiddenItems.RECOMMENDED);
    }

    /**
     * The theme's presets for one row, as keys to hide now: each package once, never again after the first time, so
     * what the viewer changes on the TV wins.
     */
    static List<String> presets(Row row, List<String> preset, Collection<String> applied) {
        List<String> out = new ArrayList<>();
        for (String pkg : preset) {
            String key = key(row, pkg.trim());
            if (!pkg.trim().isEmpty() && !applied.contains(key) && !out.contains(key)) out.add(key);
        }
        return out;
    }

    /** Hides what the theme presets and has not been preset before; saves only when there is something new. */
    static void applyPresets(Context ctx) {
        JSONObject profile = Config.profile(ctx), theme = Config.theme(ctx);
        if (profile == null && theme == null) return;
        List<String> applied = Config.read(ctx, ConfigKeys.APP_PRESETS_APPLIED);
        List<String> add = new ArrayList<>();
        for (Row row : Row.values()) {
            add.addAll(presets(row, ConfigKeys.resolve(row.presets, null, profile, theme, null), applied));
        }
        if (add.isEmpty()) return;
        UserSettings.edit(ctx, root -> {
            List<HiddenItems.Item> items = HiddenItems.decode(root.optJSONArray(UserSettings.HIDDEN));
            JSONObject config = root.getJSONObject(UserSettings.CONFIG);
            List<String> done = strings(config.optJSONArray(PRESETS_APPLIED));
            for (String key : add) {
                if (done.contains(key)) continue;
                items = HiddenItems.add(items, key, null);
                done.add(key);
            }
            root.put(UserSettings.HIDDEN, HiddenItems.encode(items));
            UserSettings.put(config, ConfigKeys.APP_PRESETS_APPLIED, done);
        });
    }

    private static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            String s = a.optString(i, null);
            if (s != null) out.add(s);
        }
        return out;
    }
}
