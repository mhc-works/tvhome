package com.mhc_works.tvhome;

import static com.mhc_works.tvhome.ConfigKey.ALL;
import static com.mhc_works.tvhome.ConfigKey.BACKED_UP;
import static com.mhc_works.tvhome.ConfigKey.PREFS;
import static com.mhc_works.tvhome.ConfigKey.PROFILE;
import static com.mhc_works.tvhome.ConfigKey.SENDS_ONLINE;
import static com.mhc_works.tvhome.ConfigKey.THEME;
import static com.mhc_works.tvhome.ConfigKey.VIEWER;
import static com.mhc_works.tvhome.ConfigKey.XML;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every Schlüssel, and the one resolution that lays the Schichten over each other: config.xml &lt; Geräteprofil &lt;
 * theme &lt; viewer. A key in a Schicht it is not allowed in, an unknown key and a value that does not fit are ignored,
 * so the Schicht below stands; numbers are clamped to the key's bounds. Plain Java: only {@link Config} reads the
 * Schichten from Android.
 *
 * A new setting is one entry here, its default in res/values/config.xml (unless no config.xml sets it) and its row in
 * themes/README.md (unless only the viewer sets it); ConfigKeysFilesTest checks all three.
 */
final class ConfigKeys {
    private static final Map<String, ConfigKey<?>> BY_NAME = new LinkedHashMap<>();
    private static final int TV = ALL | BACKED_UP;
    private static final int PROFILE_THEME_VIEWER = PROFILE | THEME | VIEWER;

    // The Dock and the apps.
    static final ConfigKey<List<String>> DOCK_APPS = strings("dock_apps", R.array.dock_apps, TV);
    static final ConfigKey<List<String>> HIDDEN_APPS = strings("hidden_apps", R.array.hidden_apps, TV);
    static final ConfigKey<Map<String, String>> LAUNCH_ACTIONS = packageMap("launch_actions", R.array.launch_actions);
    static final ConfigKey<Map<String, String>> APP_LABELS = packageMap("app_labels", R.array.app_labels);
    static final ConfigKey<Map<String, String>> APP_BANNERS = packageMap("app_banners", R.array.app_banners);
    static final ConfigKey<Boolean> APP_LIBRARY = bool("app_library", R.bool.app_library, false, TV);
    static final ConfigKey<Boolean> APP_LIBRARY_SELECTION =
            bool("app_library_selection", R.bool.app_library_selection, false, ALL);
    static final ConfigKey<Boolean> LIBRARY_OK_OPENS = bool("library_ok_opens", R.bool.library_ok_opens, false, ALL);
    static final ConfigKey<Boolean> TILE_MENU = bool("tile_menu", R.bool.tile_menu, true, ALL);
    static final ConfigKey<Boolean> SHOW_HOME_SETTINGS_SHORTCUT =
            bool("show_home_settings_shortcut", R.bool.show_home_settings_shortcut, false, TV);
    /** Theme presets: Apps that start unchecked in a row's Apps list, each set once (AppChoices). */
    static final ConfigKey<List<String>> CONTINUE_WATCHING_HIDDEN_APPS =
            strings("continue_watching_hidden_apps", 0, PROFILE | THEME);
    static final ConfigKey<List<String>> RECOMMENDATIONS_HIDDEN_APPS =
            strings("recommendations_hidden_apps", 0, PROFILE | THEME);
    /** Ausgeblendet keys a theme preset has already set (AppChoices#PRESETS_APPLIED). */
    static final ConfigKey<List<String>> APP_PRESETS_APPLIED =
            strings("app_presets_applied", 0, VIEWER | BACKED_UP);

    // Live TV and the inputs.
    static final ConfigKey<String> LIVE_TV_PACKAGE = string("live_tv_package", R.string.live_tv_package, TV);
    static final ConfigKey<String> LIVE_TV_ACTION = string("live_tv_action", R.string.live_tv_action, TV);
    static final ConfigKey<String> LIVE_TV_INPUT_ID = string("live_tv_input_id", R.string.live_tv_input_id, ALL);
    static final ConfigKey<String> LIVE_TV_BANNER = string("live_tv_banner", R.string.live_tv_banner, ALL);
    static final ConfigKey<String> LIVE_TV_CHANNEL_LIST =
            string("live_tv_channel_list", R.string.live_tv_channel_list, ALL);
    static final ConfigKey<Boolean> BOOT_TO_LIVE_TV = bool("boot_to_live_tv", R.bool.boot_to_live_tv, false, ALL);
    static final ConfigKey<Boolean> POWER_ON_HOME = bool("power_on_home", R.bool.power_on_home, false, ALL);
    static final ConfigKey<String> SOURCE_PANEL_SERVICE =
            string("source_panel_service", R.string.source_panel_service, TV);
    static final ConfigKey<String> SOURCE_PANEL_ACTION =
            string("source_panel_action", R.string.source_panel_action, TV);
    static final ConfigKey<String> SOURCE_PANEL_EXTRA = string("source_panel_extra", R.string.source_panel_extra, ALL);
    static final ConfigKey<Boolean> COOCAA_SOURCES = bool("coocaa_sources", R.bool.coocaa_sources, false, ALL);
    static final ConfigKey<String> INPUT_ACTION = string("input_action", R.string.input_action, TV);
    static final ConfigKey<String> INPUT_URI_SCHEME = string("input_uri_scheme", R.string.input_uri_scheme, ALL);
    static final ConfigKey<List<String>> INPUT_SOURCES = strings("input_sources", R.array.input_sources, ALL);
    static final ConfigKey<Boolean> HANDLE_VIEW_INPUTS =
            bool("handle_view_inputs", R.bool.handle_view_inputs, false, ALL);
    static final ConfigKey<String> STOCK_HOME_REDIRECT =
            string("stock_home_redirect", R.string.stock_home_redirect, ALL);

    // The remote.
    static final ConfigKey<int[]> SETTINGS_KEY_KEYCODES =
            ints("settings_key_keycodes", R.array.settings_key_keycodes, TV);
    /** Scancodes are a build's business: a theme cannot know the remote (config.xml only). */
    static final ConfigKey<int[]> SETTINGS_KEY_SCANCODES =
            ints("settings_key_scancodes", R.array.settings_key_scancodes, XML);
    static final ConfigKey<Boolean> SETTINGS_KEY_PANEL =
            bool("settings_key_panel", R.bool.settings_key_panel, true, TV);
    /** Vendor Settings screens tried when nothing answers the standard action; each needs a manifest query. */
    static final ConfigKey<List<String>> SETTINGS_FALLBACK_COMPONENTS =
            strings("settings_fallback_components", R.array.settings_fallback_components, XML);
    static final ConfigKey<int[]> INPUT_KEY_KEYCODES = ints("input_key_keycodes", R.array.input_key_keycodes, TV);
    static final ConfigKey<List<String>> APP_KEYS = strings("app_keys", R.array.app_keys, TV);
    static final ConfigKey<Integer> APP_BUTTON_SCANCODE =
            integer("app_button_scancode", R.integer.app_button_scancode, 801, 1, 1000, ALL);
    static final ConfigKey<Boolean> KEY_FILTER = bool("key_filter", R.bool.key_filter, true, ALL);
    static final ConfigKey<Boolean> GAMEPAD_PASSTHROUGH =
            bool("gamepad_passthrough", R.bool.gamepad_passthrough, false, ALL);
    static final ConfigKey<Boolean> CONSUME_VOLUME_KEYS =
            bool("consume_volume_keys", R.bool.consume_volume_keys, false, ALL);

    // Home's look and motion.
    static final ConfigKey<Integer> COLUMNS = integer("columns", R.integer.columns, 7, 1, 8, TV | PREFS);
    static final ConfigKey<Boolean> ANIMATIONS = bool("animations", R.bool.animations, true, TV | PREFS);
    static final ConfigKey<Boolean> ADVANCED_EFFECTS =
            bool("advanced_effects", R.bool.advanced_effects, false, TV | PREFS);
    static final ConfigKey<Boolean> REDUCED_MOTION = bool("reduced_motion", R.bool.reduced_motion, false, TV);
    static final ConfigKey<Boolean> SHAMSI_DATE = bool("shamsi_date", R.bool.shamsi_date, false, TV);
    static final ConfigKey<Boolean> MODULE_CARDS = bool("module_cards", R.bool.module_cards, true, TV);
    static final ConfigKey<Boolean> SHOW_NETWORK_PILL = bool("show_network_pill", R.bool.show_network_pill, true, TV);
    static final ConfigKey<String> VPN_APP = string("vpn_app", R.string.vpn_app, TV);
    static final ConfigKey<Boolean> SHOW_STATS = bool("show_stats", R.bool.show_stats, false, TV);
    static final ConfigKey<Integer> BACKGROUND_COLOR = add(new ConfigKey<>("background_color",
            ConfigKey.Shape.STRING, 0, 0xFF000000, 0, 0, PROFILE_THEME_VIEWER | BACKED_UP, ConfigKeys::color));
    static final ConfigKey<Integer> SKY_INTENSITY = integer("sky_intensity", R.integer.sky_intensity, 0, 0, 100, TV);
    static final ConfigKey<Boolean> OPEN_ON_START_CHOICE =
            bool("open_on_start_choice", R.bool.open_on_start_choice, false, ALL);
    /** The app the first Home after a start opens, picked in Launcher settings; empty for none (OpenOnStart). */
    static final ConfigKey<String> OPEN_ON_START = string("open_on_start", 0, VIEWER | PREFS);

    // Home's rows.
    /** Fork Home's data rows from config.xml, profile and theme. The viewer's own order is HOME_ORDER and
     *  HOME_ROWS_OFF; a viewer's "home_rows" is the legacy form HomeRows#fromUser migrates (and backs up). */
    static final ConfigKey<List<String>> HOME_ROWS =
            strings("home_rows", R.array.home_rows, XML | PROFILE | THEME | BACKED_UP);
    static final ConfigKey<List<String>> HOME_ORDER = strings("home_order", 0, VIEWER | BACKED_UP);
    static final ConfigKey<List<String>> HOME_ROWS_OFF = strings("home_rows_off", 0, VIEWER | BACKED_UP);
    /** 10, 20 or 30; any other stored number gives the default (WatchHistory#validCount), so no clamping here. */
    static final ConfigKey<Integer> WATCH_COUNT =
            integer("watch_count", 0, 20, Integer.MIN_VALUE, Integer.MAX_VALUE, VIEWER | BACKED_UP);
    static final ConfigKey<Integer> WATCH_MAX_AGE_DAYS =
            integer("watch_max_age_days", 0, 0, 0, 3650, VIEWER | BACKED_UP);

    // Online: each of these sends, so Decline turns it off.
    static final ConfigKey<Boolean> ONLINE_ARTWORK =
            bool("online_artwork", R.bool.online_artwork, true, TV | SENDS_ONLINE);
    static final ConfigKey<Boolean> SENDERLOGO = bool("senderlogo", R.bool.senderlogo, true, TV | SENDS_ONLINE);
    /** The Bewertungen (OMDb) switch. */
    static final ConfigKey<Boolean> RATINGS = bool("ratings", 0, true, PROFILE_THEME_VIEWER | BACKED_UP | SENDS_ONLINE);

    // Wallpaper.
    static final ConfigKey<Boolean> WALLPAPER = bool("wallpaper", 0, true, PROFILE_THEME_VIEWER | BACKED_UP);
    static final ConfigKey<Boolean> WALLPAPER_TRUE_COLOR =
            bool("wallpaper_true_color", R.bool.wallpaper_true_color, false, TV);
    static final ConfigKey<Integer> WALLPAPER_ROTATION_MINUTES =
            integer("wallpaper_rotation_minutes", 0, 0, 0, 1440, PROFILE_THEME_VIEWER | BACKED_UP);
    static final ConfigKey<Integer> WALLPAPER_DIM =
            integer("wallpaper_dim", 0, 0, 0, 90, PROFILE_THEME_VIEWER | BACKED_UP);
    static final ConfigKey<String> WALLPAPER_ORDER = add(new ConfigKey<>("wallpaper_order", ConfigKey.Shape.STRING, 0,
            WallpaperRotation.ORDER_SHUFFLE, 0, 0, PROFILE_THEME_VIEWER, raw -> {
                // An unknown order must not silently change how an existing collection rotates.
                String order = string(raw);
                return order != null && WallpaperRotation.validOrder(order) ? order : null;
            }));
    static final ConfigKey<Boolean> WALLPAPER_CAPTIONS =
            bool("wallpaper_captions", R.bool.wallpaper_captions, false, ALL);
    static final ConfigKey<Map<String, Set<String>>> WALLPAPER_MOODS = add(new ConfigKey<>("wallpaper_moods",
            ConfigKey.Shape.OBJECT, R.string.wallpaper_moods, Collections.emptyMap(), 0, 0, ALL, ConfigKeys::moods));
    /** The viewer's wallpaper pick, a file of the collection or "none"; empty lets the theme decide. */
    static final ConfigKey<String> WALLPAPER_CHOICE = string("wallpaper_choice", 0, VIEWER | PREFS);

    // The clock screensaver.
    static final ConfigKey<Integer> HOME_IDLE_CLOCK_MINUTES =
            integer("home_idle_clock_minutes", R.integer.home_idle_clock_minutes, 0, 0, 1440, TV);
    static final ConfigKey<Boolean> CLOCK_WALLPAPER = bool("clock_wallpaper", R.bool.clock_wallpaper, false, ALL);
    static final ConfigKey<Integer> CLOCK_WALLPAPER_DIM =
            integer("clock_wallpaper_dim", R.integer.clock_wallpaper_dim, 50, 0, 90, ALL);
    static final ConfigKey<Boolean> CLOCK_GLOW = bool("clock_glow", R.bool.clock_glow, true, ALL);

    // A theme's festive skin and race weekends.
    static final ConfigKey<String> FESTIVAL = string("festival", 0, PROFILE_THEME_VIEWER);
    static final ConfigKey<String> FESTIVAL_UNTIL = string("festival_until", 0, PROFILE_THEME_VIEWER);
    static final ConfigKey<String> GREETING = string("greeting", 0, PROFILE_THEME_VIEWER);
    static final ConfigKey<String> ACCENT_COLOR = string("accent_color", 0, PROFILE_THEME_VIEWER);
    static final ConfigKey<List<RaceWeekend.Race>> RACE_CALENDAR = add(new ConfigKey<>("race_calendar",
            ConfigKey.Shape.OBJECTS, 0, Collections.emptyList(), 0, 0, PROFILE_THEME_VIEWER, ConfigKeys::races));

    private ConfigKeys() { }

    /** Every key, in table order. */
    static List<ConfigKey<?>> all() {
        return new ArrayList<>(BY_NAME.values());
    }

    /** The key named {@code name}, or null. */
    static ConfigKey<?> named(String name) {
        return BY_NAME.get(name);
    }

    /** Every key's value through the four Schichten, by name. Any Schicht may be null. */
    static Map<String, Object> resolve(JSONObject xml, JSONObject profile, JSONObject theme, JSONObject viewer) {
        Map<String, Object> out = new HashMap<>();
        for (ConfigKey<?> key : BY_NAME.values()) out.put(key.name, resolve(key, xml, profile, theme, viewer));
        return out;
    }

    /** One key through the four Schichten: the highest Schicht that is allowed and fits wins. */
    static <T> T resolve(ConfigKey<T> key, JSONObject xml, JSONObject profile, JSONObject theme, JSONObject viewer) {
        T value = key.fallback;
        value = over(key, XML, xml, value);
        value = over(key, PROFILE, profile, value);
        value = over(key, THEME, theme, value);
        return over(key, VIEWER, viewer, value);
    }

    private static <T> T over(ConfigKey<T> key, int layer, JSONObject json, T below) {
        if (json == null || !key.allowedIn(layer)) return below;
        T value = key.parse(json.opt(key.name));
        return value == null ? below : value;
    }

    /** Whether {@code raw} has the JSON shape {@code key} is written in (a backup or a write is checked with it). */
    static boolean fits(ConfigKey<?> key, Object raw) {
        switch (key.shape) {
            case STRING: return raw instanceof String;
            case BOOL: return raw instanceof Boolean;
            case INT: return raw instanceof Integer || raw instanceof Long;
            case STRINGS: return all(raw, String.class);
            case INTS: return all(raw, Number.class);
            case OBJECT: return raw instanceof JSONObject;
            default: return all(raw, JSONObject.class);
        }
    }

    private static boolean all(Object raw, Class<?> type) {
        if (!(raw instanceof JSONArray)) return false;
        JSONArray a = (JSONArray) raw;
        for (int i = 0; i < a.length(); i++) if (!type.isInstance(a.opt(i))) return false;
        return true;
    }

    private static <T> ConfigKey<T> add(ConfigKey<T> key) {
        if (BY_NAME.put(key.name, key) != null) throw new IllegalStateException("two keys named " + key.name);
        return key;
    }

    private static ConfigKey<String> string(String name, int xmlRes, int flags) {
        return add(new ConfigKey<>(name, ConfigKey.Shape.STRING, xmlRes, "", 0, 0, flags, ConfigKeys::string));
    }

    private static ConfigKey<Boolean> bool(String name, int xmlRes, boolean fallback, int flags) {
        return add(new ConfigKey<>(name, ConfigKey.Shape.BOOL, xmlRes, fallback, 0, 0, flags,
                raw -> raw instanceof Boolean ? (Boolean) raw : null));
    }

    private static ConfigKey<Integer> integer(String name, int xmlRes, int fallback, int min, int max, int flags) {
        return add(new ConfigKey<>(name, ConfigKey.Shape.INT, xmlRes, fallback, min, max, flags,
                raw -> raw instanceof Number ? Math.max(min, Math.min(max, ((Number) raw).intValue())) : null));
    }

    private static ConfigKey<List<String>> strings(String name, int xmlRes, int flags) {
        return add(new ConfigKey<>(name, ConfigKey.Shape.STRINGS, xmlRes, Collections.emptyList(), 0, 0, flags,
                ConfigKeys::strings));
    }

    private static ConfigKey<int[]> ints(String name, int xmlRes, int flags) {
        return add(new ConfigKey<>(name, ConfigKey.Shape.INTS, xmlRes, new int[0], 0, 0, flags, ConfigKeys::ints));
    }

    /** "package=value" entries as a map (see {@link Config#packageMap}). */
    private static ConfigKey<Map<String, String>> packageMap(String name, int xmlRes) {
        return add(new ConfigKey<>(name, ConfigKey.Shape.STRINGS, xmlRes, Collections.emptyMap(), 0, 0, ALL, raw -> {
            List<String> entries = strings(raw);
            return entries == null ? null : Collections.unmodifiableMap(Config.packageMap(entries));
        }));
    }

    private static String string(Object raw) {
        return raw instanceof String ? ((String) raw).trim() : null;
    }

    /** The strings of a JSON array, trimmed, blanks and non-strings left out. */
    private static List<String> strings(Object raw) {
        if (!(raw instanceof JSONArray)) return null;
        JSONArray a = (JSONArray) raw;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Object item = a.opt(i);
            if (item instanceof String && !((String) item).trim().isEmpty()) out.add(((String) item).trim());
        }
        return Collections.unmodifiableList(out);
    }

    /** Positive keycodes only (vendor remotes use codes in the thousands); anything else voids the whole list. */
    private static int[] ints(Object raw) {
        if (!(raw instanceof JSONArray)) return null;
        JSONArray a = (JSONArray) raw;
        int[] out = new int[a.length()];
        for (int i = 0; i < a.length(); i++) {
            Object item = a.opt(i);
            if (!(item instanceof Number) || ((Number) item).intValue() < 1) return null;
            out[i] = ((Number) item).intValue();
        }
        return out;
    }

    // shortcut: #RRGGBB and #AARRGGBB only, not the colour names android.graphics.Color knows; themes/README.md
    // documents #RRGGBB, so add names only if a theme needs one.
    /** "#RRGGBB" as an opaque colour: the window behind is black anyway. */
    static Integer color(Object raw) {
        String s = string(raw);
        if (s == null || !s.startsWith("#") || (s.length() != 7 && s.length() != 9)) return null;
        try {
            return (int) Long.parseLong(s.substring(1), 16) | 0xFF000000;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** {"night": ["03-moon-lake.jpg", ...], ...}, as JSON or as JSON text (config.xml); empty text is no groups. */
    private static Map<String, Set<String>> moods(Object raw) {
        JSONObject o;
        if (raw instanceof JSONObject) {
            o = (JSONObject) raw;
        } else if (raw instanceof String) {
            if (((String) raw).trim().isEmpty()) return Collections.emptyMap();
            try {
                o = new JSONObject((String) raw);
            } catch (JSONException e) {
                return null;
            }
        } else {
            return null;
        }
        Map<String, Set<String>> groups = new HashMap<>();
        for (String mood : WallpaperMood.ALL) {
            JSONArray names = o.optJSONArray(mood);
            if (names == null) continue;
            Set<String> group = new HashSet<>();
            for (int i = 0; i < names.length(); i++) {
                String name = names.optString(i, "").trim();
                if (ThemeFiles.collectionImage(name)) group.add(name);
            }
            if (!group.isEmpty()) groups.put(mood, Collections.unmodifiableSet(group));
        }
        return Collections.unmodifiableMap(groups);
    }

    /**
     * {@code [{"round": 18, "name": "United States Grand Prix", "place": "Austin",
     * "sessions": [{"name": "FP1", "start": "2026-10-23T17:30:00Z"}, ...]}, ...]}. A race or session that does
     * not parse is left out on its own; the rest of the calendar still counts.
     */
    private static List<RaceWeekend.Race> races(Object raw) {
        if (!(raw instanceof JSONArray)) return null;
        JSONArray list = (JSONArray) raw;
        List<RaceWeekend.Race> races = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject r = list.optJSONObject(i);
            JSONArray sessions = r == null ? null : r.optJSONArray("sessions");
            if (sessions == null) continue;
            List<RaceWeekend.Session> parsed = new ArrayList<>();
            for (int j = 0; j < sessions.length(); j++) {
                JSONObject s = sessions.optJSONObject(j);
                if (s == null) continue;
                String name = s.optString("name", "").trim();
                try {
                    if (!name.isEmpty()) {
                        parsed.add(new RaceWeekend.Session(name, Instant.parse(s.optString("start", ""))));
                    }
                } catch (DateTimeParseException ignored) {
                    // a session without a readable start time cannot be counted down
                }
            }
            if (!parsed.isEmpty()) races.add(new RaceWeekend.Race(r.optInt("round", 0),
                    r.optString("name", "Grand Prix").trim(), r.optString("place", "").trim(), parsed));
        }
        return Collections.unmodifiableList(races);
    }
}
