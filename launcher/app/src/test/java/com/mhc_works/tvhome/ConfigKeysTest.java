package com.mhc_works.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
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
        assertLayerOrder(ConfigKeys.WALLPAPER_MOODS, "{\"night\": [\"a.jpg\"]}", new JSONObject("{\"night\": [\"b.jpg\"]}"),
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
        assertEquals(30, (int) resolve(ConfigKeys.WATCH_COUNT, null, null, null, "{\"watch_count\": 50}"));
    }

    @Test public void writesAreTypeCheckedAndClampedByTheKey() throws Exception {
        assertEquals(8, UserSettings.stored(ConfigKeys.COLUMNS, 12));
        assertEquals("[83,176]", UserSettings.stored(ConfigKeys.SETTINGS_KEY_KEYCODES, new int[]{83, 176}).toString());
        JSONObject config = new JSONObject().put("watch_count", 20);
        UserSettings.put(config, ConfigKeys.WATCH_COUNT, 5);
        assertEquals(10, config.getInt("watch_count"));
        UserSettings.put(config, ConfigKeys.WATCH_COUNT, null);
        assertFalse(config.has("watch_count"));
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
            assertEquals(key.name + " stays on after Decline", false, ConfigKeys.resolve(key, null, null, null, config));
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
        JSONObject written = new JSONObject(SettingsBackup.export(root)).getJSONObject("config");
        SettingsBackup.Parsed parsed = SettingsBackup.parse(SettingsBackup.export(root));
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

    // The fields Config had before the table: each must read what get(key) reads for the same Schichten. Removed
    // with the fields.
    @Test public void getEqualsTodaysFieldForTheSameSchichten() throws Exception {
        JSONObject xml = ConfigKeysFilesTest.xmlLayer();
        JSONObject profile = Config.profile("Philips Google TV TA5",
                name -> new FileInputStream("src/main/assets/profiles/" + name));
        JSONObject theme = new JSONObject("{\"columns\": 6, \"animations\": false, \"sky_intensity\": 40,"
                + "\"dock_apps\": [\"a\", \"b\"], \"app_labels\": [\"a=A\"], \"background_color\": \"#102030\","
                + "\"wallpaper\": false, \"wallpaper_dim\": 30, \"wallpaper_rotation_minutes\": 15,"
                + "\"wallpaper_order\": \"sequential\", \"wallpaper_moods\": {\"night\": [\"n.jpg\"]},"
                + "\"festival\": \"diwali\", \"festival_until\": \"2026-11-30\", \"greeting\": \"Hi\","
                + "\"accent_color\": \"#FFAA00\", \"home_rows\": [\"recent_tv\", \"watchlist\"],"
                + "\"race_calendar\": [{\"round\": 3, \"name\": \"GP\", \"sessions\": [{\"name\": \"RACE\","
                + "\"start\": \"2026-10-25T19:00:00Z\"}]}], \"input_sources\": [\"HW5=23\"],"
                + "\"settings_key_keycodes\": [83, 176], \"home_idle_clock_minutes\": 10, \"clock_wallpaper_dim\": 70}");
        JSONObject user = new JSONObject().put(UserSettings.CONFIG, new JSONObject("{\"show_stats\": true,"
                + "\"live_tv_input_id\": \"tuner\", \"app_keys\": [\"190:p\"], \"home_order\": [\"watchlist\"]}"))
                .put(UserSettings.HIDDEN, new JSONArray());
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("columns", 5);
        prefs.put("advanced_effects", true);
        for (Object[] layers : new Object[][]{{null, null, null, null}, {profile, null, null, null},
                {profile, theme, user, prefs}, {null, theme, null, null}}) {
            @SuppressWarnings("unchecked")
            Config cfg = Config.from(xml, (JSONObject) layers[0], (JSONObject) layers[1], (JSONObject) layers[2],
                    (Map<String, ?>) layers[3], null);
            assertSame(cfg);
        }
    }

    private static void assertSame(Config c) {
        assertEquals(c.dockApps, c.get(ConfigKeys.DOCK_APPS));
        assertEquals(c.hiddenApps, c.get(ConfigKeys.HIDDEN_APPS));
        assertEquals(c.liveTvPackage, c.get(ConfigKeys.LIVE_TV_PACKAGE));
        assertEquals(c.liveTvAction, c.get(ConfigKeys.LIVE_TV_ACTION));
        assertEquals(c.liveTvInputId, c.get(ConfigKeys.LIVE_TV_INPUT_ID));
        assertEquals(c.liveTvBanner, c.get(ConfigKeys.LIVE_TV_BANNER));
        assertEquals(c.liveTvChannelList, c.get(ConfigKeys.LIVE_TV_CHANNEL_LIST));
        assertEquals(c.launchActions, c.get(ConfigKeys.LAUNCH_ACTIONS));
        assertEquals(c.appLabels, c.get(ConfigKeys.APP_LABELS));
        assertEquals(c.appBanners, c.get(ConfigKeys.APP_BANNERS));
        assertEquals(c.sourcePanelService, c.get(ConfigKeys.SOURCE_PANEL_SERVICE));
        assertEquals(c.sourcePanelAction, c.get(ConfigKeys.SOURCE_PANEL_ACTION));
        assertEquals(c.sourcePanelExtra, c.get(ConfigKeys.SOURCE_PANEL_EXTRA));
        assertEquals(c.coocaaSources, c.get(ConfigKeys.COOCAA_SOURCES));
        assertEquals(c.inputAction, c.get(ConfigKeys.INPUT_ACTION));
        assertEquals(c.inputUriScheme, c.get(ConfigKeys.INPUT_URI_SCHEME));
        assertEquals(c.columns, (int) c.get(ConfigKeys.COLUMNS));
        assertEquals(c.animations, c.get(ConfigKeys.ANIMATIONS));
        assertEquals(c.advancedEffects, c.get(ConfigKeys.ADVANCED_EFFECTS));
        assertEquals(c.shamsiDate, c.get(ConfigKeys.SHAMSI_DATE));
        assertEquals(c.moduleCards, c.get(ConfigKeys.MODULE_CARDS));
        assertEquals(c.reducedMotion, c.get(ConfigKeys.REDUCED_MOTION));
        assertEquals(c.bootToLiveTv, c.get(ConfigKeys.BOOT_TO_LIVE_TV));
        assertEquals(c.openOnStartChoice, c.get(ConfigKeys.OPEN_ON_START_CHOICE));
        assertEquals(c.onlineArtwork, c.get(ConfigKeys.ONLINE_ARTWORK));
        assertEquals(c.senderlogo, c.get(ConfigKeys.SENDERLOGO));
        assertEquals(c.showNetworkPill, c.get(ConfigKeys.SHOW_NETWORK_PILL));
        assertEquals(c.wallpaperTrueColor, c.get(ConfigKeys.WALLPAPER_TRUE_COLOR));
        assertEquals(c.vpnApp, c.get(ConfigKeys.VPN_APP));
        assertEquals(c.showHomeSettingsShortcut, c.get(ConfigKeys.SHOW_HOME_SETTINGS_SHORTCUT));
        assertEquals(c.showStats, c.get(ConfigKeys.SHOW_STATS));
        assertEquals(c.appLibrary, c.get(ConfigKeys.APP_LIBRARY));
        assertEquals(c.appLibrarySelection, c.get(ConfigKeys.APP_LIBRARY_SELECTION));
        assertEquals(c.libraryOkOpens, c.get(ConfigKeys.LIBRARY_OK_OPENS));
        assertEquals(c.backgroundColor, (int) c.get(ConfigKeys.BACKGROUND_COLOR));
        assertEquals(c.skyIntensity, (int) c.get(ConfigKeys.SKY_INTENSITY));
        assertArrayEquals(c.settingsKeycodes, c.get(ConfigKeys.SETTINGS_KEY_KEYCODES));
        assertArrayEquals(c.inputKeycodes, c.get(ConfigKeys.INPUT_KEY_KEYCODES));
        assertEquals(c.appKeys, c.get(ConfigKeys.APP_KEYS));
        assertEquals(Arrays.asList(c.inputSources), c.get(ConfigKeys.INPUT_SOURCES));
        assertEquals(c.appButtonScancode, (int) c.get(ConfigKeys.APP_BUTTON_SCANCODE));
        assertEquals(c.keyFilter, c.get(ConfigKeys.KEY_FILTER));
        assertEquals(c.gamepadPassthrough, c.get(ConfigKeys.GAMEPAD_PASSTHROUGH));
        assertEquals(c.consumeVolumeKeys, c.get(ConfigKeys.CONSUME_VOLUME_KEYS));
        assertEquals(c.stockHomeRedirect, c.get(ConfigKeys.STOCK_HOME_REDIRECT));
        assertEquals(c.powerOnHome, c.get(ConfigKeys.POWER_ON_HOME));
        assertEquals(c.settingsKeyPanel, c.get(ConfigKeys.SETTINGS_KEY_PANEL));
        assertEquals(c.wallpaperRotationMinutes, (int) c.get(ConfigKeys.WALLPAPER_ROTATION_MINUTES));
        assertEquals(c.wallpaperDim, (int) c.get(ConfigKeys.WALLPAPER_DIM));
        assertEquals(c.wallpaperOrder, c.get(ConfigKeys.WALLPAPER_ORDER));
        assertEquals(c.homeIdleClockMinutes, (int) c.get(ConfigKeys.HOME_IDLE_CLOCK_MINUTES));
        assertEquals(c.wallpaperMoods, c.get(ConfigKeys.WALLPAPER_MOODS));
        assertEquals(c.wallpaperCaptions, c.get(ConfigKeys.WALLPAPER_CAPTIONS));
        assertEquals(c.handleViewInputs, c.get(ConfigKeys.HANDLE_VIEW_INPUTS));
        assertEquals(c.tileMenu, c.get(ConfigKeys.TILE_MENU));
        assertEquals(c.clockWallpaper, c.get(ConfigKeys.CLOCK_WALLPAPER));
        assertEquals(c.clockWallpaperDim, (int) c.get(ConfigKeys.CLOCK_WALLPAPER_DIM));
        assertEquals(c.clockGlow, c.get(ConfigKeys.CLOCK_GLOW));
        assertEquals(c.wallpaperEnabled, c.get(ConfigKeys.WALLPAPER));
        assertEquals(c.homeRowsDefault.order(), HomeRows.defaults(c.get(ConfigKeys.HOME_ROWS)).order());
        Festival f = Festival.parse(c.get(ConfigKeys.FESTIVAL), c.get(ConfigKeys.FESTIVAL_UNTIL),
                c.get(ConfigKeys.GREETING), c.get(ConfigKeys.ACCENT_COLOR));
        assertEquals(c.festival.name, f.name);
        assertEquals(c.festival.until, f.until);
        assertEquals(c.festival.greeting, f.greeting);
        assertEquals(c.festival.accent, f.accent);
        List<Integer> rounds = new ArrayList<>(), got = new ArrayList<>();
        for (RaceWeekend.Race r : c.raceCalendar) rounds.add(r.round);
        for (RaceWeekend.Race r : c.get(ConfigKeys.RACE_CALENDAR)) got.add(r.round);
        assertEquals(rounds, got);
    }
}
