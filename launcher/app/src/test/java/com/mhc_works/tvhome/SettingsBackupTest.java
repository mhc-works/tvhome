package com.mhc_works.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class SettingsBackupTest {
    private static final Map<String, Object> NO_PREFS = Collections.emptyMap();

    /** What Launcher settings' prefs hold after a restore wrote {@link SettingsBackup#prefsValues} into them. */
    private static Map<String, Object> restoredPrefs(Map<String, Object> prefs, SettingsBackup.Parsed parsed) {
        Map<String, Object> out = new HashMap<>(prefs);
        for (Map.Entry<ConfigKey<?>, Object> e : SettingsBackup.prefsValues(parsed).entrySet()) {
            out.put(e.getKey().name, e.getValue());
        }
        return out;
    }
    private static JSONObject root() throws Exception {
        JSONObject root = UserSettings.decode("");
        root.getJSONObject("config").put("live_tv_package", "com.example.tv").put("columns", 6)
                .put(ConfigKeys.WATCH_MAX_AGE_DAYS.name, 14).put(ConfigKeys.WATCH_COUNT.name, 30)
                .put("app_keys", UserSettings.json(Arrays.asList("190:com.example.tube")))
                .put("settings_key_keycodes", UserSettings.json(new int[]{176}))
                .put("adb_private_key", "SECRET").put("client_cert", "SECRET");
        root.getJSONArray("hidden").put(new JSONObject().put("key", "app:com.example.a").put("label", "A"));
        return root;
    }

    @Test public void exportKeepsKnownKeysAndNothingElse() throws Exception {
        String text = SettingsBackup.export(root(), NO_PREFS);
        assertFalse(text.contains("SECRET"));
        assertFalse(text.contains("adb_private_key"));
        JSONObject out = new JSONObject(text);
        assertEquals(SettingsBackup.KIND, out.getString("kind"));
        assertEquals(6, out.getJSONObject("config").getInt("columns"));
        assertEquals(14, out.getJSONObject("config").getInt(ConfigKeys.WATCH_MAX_AGE_DAYS.name));
        assertEquals(30, out.getJSONObject("config").getInt(ConfigKeys.WATCH_COUNT.name));
        assertEquals("190:com.example.tube", out.getJSONObject("config").getJSONArray("app_keys").getString(0));
        assertEquals("app:com.example.a", out.getJSONArray("hidden").getJSONObject(0).getString("key"));
    }

    @Test public void keyActionsSurviveExportAndImport() throws Exception {
        java.util.List<String> keys = Arrays.asList("scan:141:launcher", "194:back", "scan:772:input:com.tv/.Hdmi/HW2",
                "hold:KEYCODE_BUTTON_8:org.x", "scan: x:y");
        JSONObject root = UserSettings.decode("");
        root.getJSONObject("config").put("app_keys", UserSettings.json(keys));
        SettingsBackup.Parsed parsed = SettingsBackup.parse(SettingsBackup.export(root, NO_PREFS));
        assertTrue(parsed.skipped.isEmpty());
        JSONArray back = parsed.config.getJSONArray("app_keys");
        for (int i = 0; i < keys.size(); i++) assertEquals(keys.get(i), back.getString(i));
    }

    @Test public void exportThenParseRoundTrips() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse(SettingsBackup.export(root(), NO_PREFS));
        assertTrue(parsed.skipped.isEmpty());
        assertEquals("com.example.tv", parsed.config.getString("live_tv_package"));
        assertEquals(176, parsed.config.getJSONArray("settings_key_keycodes").getInt(0));
        assertEquals(30, parsed.config.getInt(ConfigKeys.WATCH_COUNT.name));
        assertEquals(1, parsed.hidden.size());
    }

    @Test public void appChoicesAndTheirPresetsRoundTrip() throws Exception {
        JSONObject root = UserSettings.decode("");
        String key = AppChoices.key(AppChoices.Row.WATCH, "com.example.tube");
        root.getJSONObject("config").put(AppChoices.PRESETS_APPLIED, UserSettings.json(Arrays.asList(key)));
        root.getJSONArray("hidden").put(new JSONObject().put("key", key).put("label", "Tube"));
        SettingsBackup.Parsed parsed = SettingsBackup.parse(SettingsBackup.export(root, NO_PREFS));
        assertTrue(parsed.skipped.isEmpty());
        assertEquals(key, parsed.config.getJSONArray(AppChoices.PRESETS_APPLIED).getString(0));
        assertEquals(key, parsed.hidden.get(0).key);
        JSONObject restored = UserSettings.decode("");
        SettingsBackup.apply(restored, parsed);
        assertEquals(key, restored.getJSONArray("hidden").getJSONObject(0).getString("key"));
        assertEquals(key, restored.getJSONObject("config").getJSONArray(AppChoices.PRESETS_APPLIED).getString(0));
    }

    @Test public void parseRejectsOtherFilesAndNewerVersions() {
        for (String bad : new String[]{"nope", "{}", "{\"kind\":\"other\",\"version\":1}",
                "{\"kind\":\"tvhome-settings\"}"}) {
            try {
                SettingsBackup.parse(bad);
                fail(bad);
            } catch (SettingsBackup.Invalid e) {
                assertFalse(e.newer);
            }
        }
        try {
            SettingsBackup.parse("{\"kind\":\"tvhome-settings\",\"version\":2}");
            fail();
        } catch (SettingsBackup.Invalid e) {
            assertTrue(e.newer);
        }
    }

    @Test public void parseSkipsUnknownAndBadlyTypedKeys() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse("{\"kind\":\"tvhome-settings\",\"version\":1,\"config\":"
                + "{\"columns\":\"six\",\"adb_private_key\":\"x\",\"settings_key_keycodes\":[1,\"a\"],\"animations\":false}}");
        assertEquals(1, parsed.config.length());
        assertFalse(parsed.config.getBoolean("animations"));
        assertEquals(3, parsed.skipped.size());
    }

    @Test public void previewListsOnlyWhatDiffers() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse("{\"kind\":\"tvhome-settings\",\"version\":1,\"config\":"
                + "{\"columns\":6,\"animations\":false,\"app_keys\":[\"190:com.example.tube\"]},\"hidden\":["
                + "{\"key\":\"app:com.example.a\"},{\"key\":\"game:4\",\"label\":\"G\"}]}");
        SettingsBackup.Preview preview = SettingsBackup.preview(root(), NO_PREFS, parsed);
        assertEquals(Arrays.asList("animations"), preview.changedKeys);
        assertEquals(1, preview.newHidden);
        assertFalse(preview.isEmpty());
        JSONObject same = root();
        SettingsBackup.apply(same, parsed);
        assertTrue(SettingsBackup.preview(same, restoredPrefs(NO_PREFS, parsed), parsed).isEmpty());
    }

    @Test public void applyMergesIntoWhatTheTvHas() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse("{\"kind\":\"tvhome-settings\",\"version\":1,\"config\":"
                + "{\"columns\":4},\"hidden\":[{\"key\":\"game:4\",\"label\":\"G\"}]}");
        JSONObject target = root();
        SettingsBackup.apply(target, parsed);
        JSONObject config = target.getJSONObject("config");
        // columns is kept in Launcher settings' prefs: the restore writes it there, and the file's old copy goes.
        assertFalse(config.has("columns"));
        assertEquals(4, SettingsBackup.prefsValues(parsed).get(ConfigKeys.COLUMNS));
        assertEquals("com.example.tv", config.getString("live_tv_package"));
        JSONArray hidden = target.getJSONArray("hidden");
        assertEquals(2, hidden.length());
        assertEquals("game:4", hidden.getJSONObject(1).getString("key"));
    }

    @Test public void anOldBackupThatNamesGamesKeysIsReadAndTheKeysAreSkipped() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse("{\"kind\":\"tvhome-settings\",\"version\":1,\"config\":"
                + "{\"columns\":4,\"gamestream_host\":\"192.0.2.10\",\"moonlight_host_uuid\":\"u\","
                + "\"home_rows\":[\"games\",\"recent_apps\"]},\"hidden\":[]}");
        assertEquals(4, parsed.config.getInt("columns"));
        assertFalse(parsed.config.has("gamestream_host"));
        assertTrue(parsed.skipped.contains("gamestream_host"));
        assertTrue(parsed.skipped.contains("moonlight_host_uuid"));
        JSONObject target = root();
        SettingsBackup.apply(target, parsed);
        assertFalse(target.getJSONObject("config").has("gamestream_host"));
    }

    @Test public void theOrderOfTheHomeRowsAndTheOnesSwitchedOffSurviveABackup() throws Exception {
        JSONObject source = UserSettings.decode("");
        source.getJSONObject("config")
                .put("home_order", UserSettings.json(Arrays.asList("recent_tv", "watchlist", "continue_watching",
                        "recommendations", "recent_apps")))
                .put("home_rows_off", UserSettings.json(Arrays.asList("watchlist")));
        SettingsBackup.Parsed parsed = SettingsBackup.parse(SettingsBackup.export(source, NO_PREFS));
        JSONObject restored = UserSettings.decode("");
        SettingsBackup.apply(restored, parsed);
        HomeRows.State state = HomeRows.fromUser(HomeRows.defaults(HomeRows.ALL), restored.getJSONObject("config"));
        assertEquals(Arrays.asList("recent_tv", "watchlist", "continue_watching", "recommendations", "recent_apps"),
                state.order());
        assertEquals(Arrays.asList("watchlist"), state.off());
    }

    @Test public void aBackupFromBeforeTheOrderWasKeptRestoresWhichRowsAreOn() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse("{\"kind\":\"tvhome-settings\",\"version\":1,\"config\":"
                + "{\"home_rows\":[\"continue_watching\",\"recent_tv\"]},\"hidden\":[]}");
        JSONObject target = UserSettings.decode("");
        target.getJSONObject("config").put("home_order", UserSettings.json(HomeRows.ALL))
                .put("home_rows_off", UserSettings.json(Arrays.asList("recent_tv")));
        SettingsBackup.apply(target, parsed);
        HomeRows.State state = HomeRows.fromUser(HomeRows.defaults(HomeRows.ALL), target.getJSONObject("config"));
        List<String> shown = new ArrayList<>(state.order());
        shown.removeAll(state.off());
        assertEquals(Arrays.asList("continue_watching", "recent_tv"), shown);
    }

    private static Merkliste.Entry entry(String id, String title) {
        return new Merkliste.Entry("com.example.tube", id, title, null, null, Recommendations.UNKNOWN, 0);
    }

    private static JSONObject withWatchlist(Merkliste.Entry... entries) throws Exception {
        JSONObject root = UserSettings.decode("");
        root.put(UserSettings.WATCHLIST, Merkliste.encode(Arrays.asList(entries)));
        return root;
    }

    @Test public void theMerklisteRoundTripsInTheSameOrder() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse(
                SettingsBackup.export(withWatchlist(entry("3", "C"), entry("2", "B"), entry("1", "A")), NO_PREFS));
        JSONObject restored = UserSettings.decode("");
        SettingsBackup.apply(restored, parsed);
        java.util.List<Merkliste.Entry> list = Merkliste.decode(restored.getJSONArray(UserSettings.WATCHLIST));
        assertEquals(3, list.size());
        assertEquals("C", list.get(0).title);
        assertEquals("B", list.get(1).title);
        assertEquals("A", list.get(2).title);
    }

    @Test public void restoringTheMerklisteTwiceOrOverTitlesAlreadyThereAddsNoDuplicates() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse(
                SettingsBackup.export(withWatchlist(entry("2", "B"), entry("1", "A")), NO_PREFS));
        JSONObject target = withWatchlist(entry("9", "Z"), entry("1", "A"));
        SettingsBackup.apply(target, parsed);
        SettingsBackup.apply(target, parsed);
        java.util.List<Merkliste.Entry> list = Merkliste.decode(target.getJSONArray(UserSettings.WATCHLIST));
        assertEquals(3, list.size());
        assertEquals("Z", list.get(0).title);
        assertEquals("A", list.get(1).title);
        assertEquals("B", list.get(2).title);
    }

    @Test public void previewCountsOnlyNewMerklisteEntries() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse(
                SettingsBackup.export(withWatchlist(entry("2", "B"), entry("1", "A")), NO_PREFS));
        SettingsBackup.Preview preview = SettingsBackup.preview(withWatchlist(entry("1", "A")), NO_PREFS, parsed);
        assertEquals(1, preview.newWatchlist);
        assertFalse(preview.isEmpty());
        JSONObject same = withWatchlist(entry("1", "A"));
        SettingsBackup.apply(same, parsed);
        assertTrue(SettingsBackup.preview(same, NO_PREFS, parsed).isEmpty());
    }

    @Test public void aBackupWithoutAMerklisteLeavesTheTvsAlone() throws Exception {
        SettingsBackup.Parsed parsed = SettingsBackup.parse("{\"kind\":\"tvhome-settings\",\"version\":1}");
        JSONObject target = withWatchlist(entry("1", "A"));
        SettingsBackup.apply(target, parsed);
        assertEquals(1, target.getJSONArray(UserSettings.WATCHLIST).length());
    }

    @Test public void whatLauncherSettingsKeepsInItsPrefsIsExportedAndRestoredThere() throws Exception {
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("columns", 5);
        prefs.put("animations", false);
        prefs.put("advanced_effects", true);
        prefs.put("wallpaper_choice", "none");
        JSONObject config = new JSONObject(SettingsBackup.export(root(), prefs)).getJSONObject("config");
        assertEquals(5, config.getInt("columns"));
        assertFalse(config.getBoolean("animations"));
        assertTrue(config.getBoolean("advanced_effects"));
        assertFalse(config.has("wallpaper_choice"));

        SettingsBackup.Parsed parsed = SettingsBackup.parse(SettingsBackup.export(root(), prefs));
        Map<String, Object> tvPrefs = new HashMap<>();
        tvPrefs.put("columns", 7);
        JSONObject tv = root();
        assertEquals(Arrays.asList("advanced_effects", "animations", "columns"),
                SettingsBackup.preview(tv, tvPrefs, parsed).changedKeys);
        SettingsBackup.apply(tv, parsed);
        Map<String, Object> after = restoredPrefs(tvPrefs, parsed);
        JSONObject read = Config.viewer(tv.getJSONObject("config"), after);
        assertEquals(5, read.getInt("columns"));
        assertFalse(read.getBoolean("animations"));
        assertTrue(read.getBoolean("advanced_effects"));
        assertTrue(SettingsBackup.preview(tv, after, parsed).isEmpty());
    }
}
