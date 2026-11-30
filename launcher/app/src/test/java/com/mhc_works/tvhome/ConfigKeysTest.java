package com.mhc_works.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The layer order through the table's interface: given four Schichten, what does a key read. */
public class ConfigKeysTest {
    private static <T> T resolve(ConfigKey<T> key, String xml, String profile, String theme, String viewer)
            throws Exception {
        return ConfigKeys.resolve(key, json(xml), json(profile), json(theme), json(viewer));
    }

    private static JSONObject json(String text) throws Exception {
        return text == null ? null : new JSONObject(text);
    }

    /** One value per Schicht for {@code key}; each higher one must win, and missing ones must fall through. */
    private static void assertLayerOrder(ConfigKey<?> key, Object x, Object p, Object t, Object v,
                                         Object[] expected) throws Exception {
        JSONObject xml = new JSONObject().put(key.name, x), profile = new JSONObject().put(key.name, p),
                theme = new JSONObject().put(key.name, t), viewer = new JSONObject().put(key.name, v);
        assertEquals(key.name + " viewer", expected[3], plain(ConfigKeys.resolve(key, xml, profile, theme, viewer)));
        assertEquals(key.name + " theme", expected[2], plain(ConfigKeys.resolve(key, xml, profile, theme, null)));
        assertEquals(key.name + " profile", expected[1], plain(ConfigKeys.resolve(key, xml, profile, null, null)));
        assertEquals(key.name + " xml", expected[0], plain(ConfigKeys.resolve(key, xml, null, null, null)));
        assertEquals(key.name + " none", plain(key.fallback), plain(ConfigKeys.resolve(key, null, null, null, null)));
        // A Schicht without the key lets the one below stand.
        assertEquals(key.name + " gap", expected[1], plain(ConfigKeys.resolve(key, xml, profile, new JSONObject(),
                new JSONObject())));
    }

    private static Object plain(Object value) {
        return value instanceof int[] ? Arrays.toString((int[]) value) : value;
    }

    @Test public void eachHigherSchichtWinsForEveryValueType() throws Exception {
        assertLayerOrder(ConfigKeys.LIVE_TV_PACKAGE, "a", " b ", "c", "d", new Object[]{"a", "b", "c", "d"});
        assertLayerOrder(ConfigKeys.ANIMATIONS, true, false, true, false, new Object[]{true, false, true, false});
        assertLayerOrder(ConfigKeys.COLUMNS, 7, 6, 5, 4, new Object[]{7, 6, 5, 4});
        assertLayerOrder(ConfigKeys.SETTINGS_KEY_KEYCODES, new JSONArray("[1]"), new JSONArray("[2]"),
                new JSONArray("[3, 4]"), new JSONArray("[5]"), new Object[]{"[1]", "[2]", "[3, 4]", "[5]"});
        assertLayerOrder(ConfigKeys.DOCK_APPS, new JSONArray("[\"a\"]"), new JSONArray("[\"b\"]"),
                new JSONArray("[\"c\", \" \"]"), new JSONArray("[\"d\"]"), new Object[]{List.of("a"), List.of("b"),
                        List.of("c"), List.of("d")});
        assertLayerOrder(ConfigKeys.APP_LABELS, new JSONArray("[\"p=A\"]"), new JSONArray("[\"p=B\"]"),
                new JSONArray("[\"p=C\"]"), new JSONArray("[\"p=D\"]"), new Object[]{Map.of("p", "A"),
                        Map.of("p", "B"), Map.of("p", "C"), Map.of("p", "D")});
        // A colour and the structured values have no config.xml form: the xml column falls back.
        assertLayerOrder(ConfigKeys.BACKGROUND_COLOR, "#111111", "#222222", "#333333", "#444444",
                new Object[]{0xFF000000, 0xFF222222, 0xFF333333, 0xFF444444});
        assertLayerOrder(ConfigKeys.WALLPAPER_MOODS, "{\"night\": [\"a.jpg\"]}",
                new JSONObject("{\"night\": [\"b.jpg\"]}"),
                new JSONObject("{\"morning\": [\"c.jpg\"]}"), new JSONObject("{\"evening\": [\"d.jpg\"]}"),
                new Object[]{Map.of("night", Set.of("a.jpg")), Map.of("night", Set.of("b.jpg")),
                        Map.of("morning", Set.of("c.jpg")), Map.of("evening", Set.of("d.jpg"))});
        JSONArray race = new JSONArray("[{\"round\": 7, \"sessions\": [{\"name\": \"RACE\", \"start\": "
                + "\"2026-10-25T19:00:00Z\"}]}]");
        assertEquals(7, ConfigKeys.resolve(ConfigKeys.RACE_CALENDAR, null, null, new JSONObject()
                .put("race_calendar", race), null).get(0).round);
    }

    @Test public void aKeyInASchichtItIsNotAllowedInIsIgnored() throws Exception {
        // The viewer's own row order cannot come from a theme, and a theme cannot move the remote's scancodes.
        assertEquals(List.of(), resolve(ConfigKeys.HOME_ORDER, null, null, "{\"home_order\": [\"recent_tv\"]}", null));
        assertArrayEquals(new int[]{141}, resolve(ConfigKeys.SETTINGS_KEY_SCANCODES, "{\"settings_key_scancodes\":"
                + "[141]}", "{\"settings_key_scancodes\": [1]}", "{\"settings_key_scancodes\": [2]}", null));
        // The viewer's "home_rows" is the legacy form, not the theme's default order.
        assertEquals(List.of("recent_tv"), resolve(ConfigKeys.HOME_ROWS, "{\"home_rows\": [\"recent_tv\"]}", null,
                null, "{\"home_rows\": [\"watchlist\"]}"));
    }

    @Test public void unknownKeysAndBadlyTypedValuesAreIgnored() throws Exception {
        Map<String, Object> values = ConfigKeys.resolve(null, new JSONObject("{\"no_such_key\": 1}"),
                new JSONObject("{\"columns\": \"8\", \"animations\": 1}"), null);
        assertFalse(values.containsKey("no_such_key"));
        assertEquals(7, values.get("columns"));
        assertEquals(true, values.get("animations"));
        assertEquals(5, (int) resolve(ConfigKeys.COLUMNS, null, "{\"columns\": 5}", "{\"columns\": true}", null));
        assertEquals(0xFF000000, (int) resolve(ConfigKeys.BACKGROUND_COLOR, null, null, "{\"background_color\": "
                + "\"#12345\"}", null));
        assertEquals(WallpaperRotation.ORDER_SHUFFLE, resolve(ConfigKeys.WALLPAPER_ORDER, null, null,
                "{\"wallpaper_order\": \"backwards\"}", null));
        // One bad keycode voids the list rather than sending a wrong key.
        assertArrayEquals(new int[]{83}, resolve(ConfigKeys.SETTINGS_KEY_KEYCODES, "{\"settings_key_keycodes\": [83]}",
                null, "{\"settings_key_keycodes\": [83, 0]}", null));
    }

    @Test public void numbersAreClampedToTheKeysBounds() throws Exception {
        assertEquals(8, (int) resolve(ConfigKeys.COLUMNS, null, null, "{\"columns\": 12}", null));
        assertEquals(1, (int) resolve(ConfigKeys.COLUMNS, null, null, null, "{\"columns\": -3}"));
        assertEquals(100, (int) resolve(ConfigKeys.SKY_INTENSITY, "{\"sky_intensity\": 400}", null, null, null));
        assertEquals(90, (int) resolve(ConfigKeys.CLOCK_WALLPAPER_DIM, null, "{\"clock_wallpaper_dim\": 91}", null,
                null));
        // watch_count is not clamped: WatchHistory turns a number Settings never offers into the default.
        assertEquals(20, WatchHistory.validCount(resolve(ConfigKeys.WATCH_COUNT, null, null, null,
                "{\"watch_count\": 5}")));
    }

    @Test public void writesAreTypeCheckedAndClampedByTheKey() throws Exception {
        assertEquals(8, UserSettings.stored(ConfigKeys.COLUMNS, 12));
        assertEquals("[83,176]", UserSettings.stored(ConfigKeys.SETTINGS_KEY_KEYCODES, new int[]{83, 176}).toString());
        JSONObject config = new JSONObject().put("sky_intensity", 20);
        UserSettings.put(config, ConfigKeys.SKY_INTENSITY, 500);
        assertEquals(100, config.getInt("sky_intensity"));
        UserSettings.put(config, ConfigKeys.SKY_INTENSITY, null);
        assertFalse(config.has("sky_intensity"));
        try {
            UserSettings.stored(ConfigKeys.ANIMATIONS, "true");
            throw new AssertionError("a boolean setting took a string");
        } catch (IllegalArgumentException expected) {
            // refused: a boolean setting cannot be stored as a string by mistake
        }
    }

    @Test public void theLegacyHomeRowsKeyIsMigrated() throws Exception {
        // A TV from before the order was kept names only the rows that are on.
        JSONObject user = new JSONObject().put(UserSettings.CONFIG, new JSONObject("{\"home_rows\": [\"recent_tv\"]}"))
                .put(UserSettings.HIDDEN, new JSONArray());
        Config cfg = Config.from(ConfigKeysFilesTest.xmlLayer(), null, null, user, null, null);
        assertTrue(cfg.homeRows.isShown("recent_tv"));
        assertFalse(cfg.homeRows.isShown(HomeRows.RECENT_APPS));
    }

    @Test public void launcherSettingsKeptInPrefsWinOverTheViewersJson() throws Exception {
        JSONObject user = new JSONObject().put(UserSettings.CONFIG, new JSONObject("{\"columns\": 6}"))
                .put(UserSettings.HIDDEN, new JSONArray());
        Config cfg = Config.from(ConfigKeysFilesTest.xmlLayer(), null, null, user,
                Map.of("columns", 5, "animations", false, "dock_apps", "ignored"), null);
        assertEquals(5, (int) cfg.get(ConfigKeys.COLUMNS));
        assertFalse(cfg.get(ConfigKeys.ANIMATIONS));
        // A key not kept in prefs is never read from them.
        assertEquals(ConfigKeys.resolve(ConfigKeys.DOCK_APPS, ConfigKeysFilesTest.xmlLayer(), null, null, null),
                cfg.get(ConfigKeys.DOCK_APPS));
    }

    @Test public void aGeraeteprofilWithTheBewertungenSwitchOffTurnsRatingsOff() throws Exception {
        assertTrue(resolve(ConfigKeys.RATINGS, null, null, null, null));
        assertFalse(resolve(ConfigKeys.RATINGS, null, "{\"ratings\": false}", null, null));
        // The theme and the viewer still win over the profile.
        assertTrue(resolve(ConfigKeys.RATINGS, null, "{\"ratings\": false}", null, "{\"ratings\": true}"));
    }

    @Test public void declineTurnsOffEveryKeyMarkedSendsOnline() throws Exception {
        JSONObject config = new JSONObject();
        OnlineConsent.declined(config);
        Set<String> online = new TreeSet<>();
        for (ConfigKey<?> key : ConfigKeys.all()) {
            if (!key.sendsOnline()) continue;
            online.add(key.name);
            assertEquals(key.name + " is a switch", ConfigKey.Shape.BOOL, key.shape);
            assertEquals(key.name + " stays on after Decline", false,
                    ConfigKeys.resolve(key, null, null, null, config));
        }
        assertEquals(Set.of("online_artwork", "senderlogo", "ratings"), online);
    }

    @Test public void theBackupCarriesExactlyTheKeysItCarriedBefore() {
        // The hand-kept list SettingsBackup had before the table; an old backup must restore unchanged.
        Set<String> before = new TreeSet<>(Arrays.asList("live_tv_package", "live_tv_action", "source_panel_service",
                "source_panel_action", "input_action", "vpn_app", "background_color", "animations", "advanced_effects",
                "shamsi_date", "module_cards", "reduced_motion", "online_artwork", "senderlogo",
                "show_home_settings_shortcut", "show_stats", "app_library", "settings_key_panel", "wallpaper",
                "show_network_pill", "wallpaper_true_color", "ratings", "columns", "sky_intensity",
                "wallpaper_rotation_minutes", "wallpaper_dim", "home_idle_clock_minutes", "watch_max_age_days",
                "watch_count", "dock_apps", "hidden_apps", "app_keys", "home_rows", "home_order", "home_rows_off",
                "app_presets_applied", "settings_key_keycodes", "input_key_keycodes"));
        Set<String> now = new TreeSet<>();
        for (ConfigKey<?> key : SettingsBackup.keys()) now.add(key.name);
        assertEquals(before, now);
    }

    @Test public void theBackupWritesAndRestoresExactlyTheBackedUpKeys() throws Exception {
        JSONObject config = new JSONObject();
        for (ConfigKey<?> key : ConfigKeys.all()) config.put(key.name, sample(key));
        JSONObject root = new JSONObject().put("version", UserSettings.VERSION).put(UserSettings.CONFIG, config)
                .put(UserSettings.HIDDEN, new JSONArray());
        JSONObject written = new JSONObject(SettingsBackup.export(root, Map.of())).getJSONObject("config");
        SettingsBackup.Parsed parsed = SettingsBackup.parse(SettingsBackup.export(root, Map.of()));
        for (ConfigKey<?> key : ConfigKeys.all()) {
            assertEquals(key.name, key.backedUp(), written.has(key.name));
            assertEquals(key.name, key.backedUp(), parsed.config.has(key.name));
        }
        // A key that is no longer backed up is skipped on restore, not written into the TV's settings.
        JSONObject file = new JSONObject().put("kind", SettingsBackup.KIND).put("version", 1)
                .put("config", new JSONObject().put("wallpaper_choice", "none").put("columns", 5));
        SettingsBackup.Parsed old = SettingsBackup.parse(file.toString());
        assertEquals(List.of("wallpaper_choice"), old.skipped);
        assertEquals(5, old.config.getInt("columns"));
    }

    private static Object sample(ConfigKey<?> key) throws Exception {
        switch (key.shape) {
            case BOOL: return true;
            case INT: return key.min;
            case STRINGS: return new JSONArray("[\"x\"]");
            case INTS: return new JSONArray("[1]");
            case OBJECT: return new JSONObject();
            case OBJECTS: return new JSONArray("[{}]");
            default: return key == ConfigKeys.BACKGROUND_COLOR ? "#000000" : "x";
        }
    }

    @Test public void aKeyKeptInPrefsHasAShapeSharedPreferencesCanHold() {
        // UserSettings.put writes a prefs key as a boolean, an int or a string; a backup restores it the same way.
        for (ConfigKey<?> key : ConfigKeys.all()) {
            if (!key.inPrefs()) continue;
            assertTrue(key.name, key.shape == ConfigKey.Shape.BOOL || key.shape == ConfigKey.Shape.INT
                    || key.shape == ConfigKey.Shape.STRING);
        }
    }
}
