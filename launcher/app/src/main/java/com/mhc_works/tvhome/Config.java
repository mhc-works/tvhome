package com.mhc_works.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.os.Build;
import android.os.Environment;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The launcher's settings, read with {@code cfg.get(ConfigKeys.SOME_KEY)}. This class reads the four Schichten from
 * Android and hands them to {@link ConfigKeys}, which lays them over each other: res/values/config.xml, the device
 * profile (assets/profiles, chosen by the TV's model), the theme's {@code config.json} in the app's external files
 * directory ({@code /sdcard/Android/data/com.mhc_works.tvhome/files/}, pushed by {@code tools/theme.sh}), then the
 * TV's own choices ({@link UserSettings}, same keys). An unknown or badly typed key is ignored, so a theme can never
 * break Home. Beside the keys it keeps only values derived from several of them or from files.
 *
 * Read once in {@link MainActivity#onCreate}; nothing here touches the network.
 */
final class Config {
    private static final String TAG = "TvHome.Config";
    static final String FILE_NAME = "config.json";
    static final String WALLPAPER_NAME = "wallpaper.jpg";
    static final String SETTINGS_NAME = "launcher_settings";
    /** The viewer's choices a theme push or reset clears; the last two are no settings any more, older launchers
     *  stored them. Open on start survives a theme change. */
    private static final String[] THEME_CHOICES = {ConfigKeys.COLUMNS.name, ConfigKeys.ANIMATIONS.name,
            ConfigKeys.ADVANCED_EFFECTS.name, ConfigKeys.WALLPAPER_CHOICE.name, "rows_below_dock", "dock_opacity"};
    /**
     * Counts the changes made in Launcher settings. Home remembers the count it was built with and rebuilds on
     * resume when it differs, however the settings were left (see MainActivity#onResume).
     */
    static final String SETTINGS_REVISION_KEY = "settings_revision";

    /** True when Launcher settings changed something since Home was built at revision {@code seen}. */
    static boolean settingsChanged(long seen, long current) {
        return seen != current;
    }
    private static final String THEME_REVISION_NAME = "theme_revision";
    private static final String THEME_SIGNATURE_KEY = "theme_signature";

    /** hidden_apps with the apps hidden on the TV (Ausgeblendet): never shown as tiles. */
    final List<String> hiddenPackages;
    /** The data rows on Home: their order and which are on (home_rows, with the TV's own choice on top). */
    final HomeRows.State homeRows;
    /** The order and switches config.xml, the profile and the theme give, before the TV's choice. */
    final HomeRows.State homeRowsDefault;
    /** Whether a wallpaper shows: the wallpaper key, unless the viewer picked one or "none". */
    final boolean wallpaperEnabled;
    /** Full-screen picture behind the launcher, or null for the plain colour. */
    final File wallpaper;
    /** Rotating theme images, or the single wallpaper when no collection is configured. */
    final List<File> wallpapers;
    /** Festive skin from festival, festival_until, greeting and accent_color; {@link Festival#NONE} if none. */
    final Festival festival;
    /** Every key's value by name, from {@link ConfigKeys#resolve}. */
    private final Map<String, Object> values;

    private Config(Map<String, Object> values, JSONObject userConfig, JSONArray hiddenOnTv, File dir) {
        this.values = values;
        List<String> hidden = new ArrayList<>(get(ConfigKeys.HIDDEN_APPS));
        for (String pkg : HiddenItems.apps(HiddenItems.keys(HiddenItems.decode(hiddenOnTv)))) {
            if (!hidden.contains(pkg)) hidden.add(pkg);
        }
        hiddenPackages = Collections.unmodifiableList(hidden);
        homeRowsDefault = HomeRows.defaults(get(ConfigKeys.HOME_ROWS));
        homeRows = HomeRows.fromUser(homeRowsDefault, userConfig);
        File single = dir != null ? new File(dir, WALLPAPER_NAME) : null;
        if (single != null && !(single.isFile() && single.length() > 0)) single = null;
        // A theme can also switch the wallpaper off while the file is still there.
        boolean enabled = get(ConfigKeys.WALLPAPER);
        if (!enabled) single = null;
        List<File> files = new ArrayList<>();
        if (get(ConfigKeys.WALLPAPER_ROTATION_MINUTES) > 0 && dir != null && enabled) {
            files.addAll(WallpaperRotation.images(new File(dir, "wallpapers")));
        }
        if (files.isEmpty() && single != null) files.add(single);
        // An on-TV wallpaper pick overrides the theme: a filename from the wallpapers/
        // collection, or "none". Unset means the theme decides (off by default).
        String choice = get(ConfigKeys.WALLPAPER_CHOICE);
        List<File> chosen = WallpaperRotation.chosen(dir == null ? Collections.emptyList()
                : WallpaperRotation.images(new File(dir, "wallpapers")), single, choice.isEmpty() ? null : choice);
        if (chosen != null) {
            files.clear();
            files.addAll(chosen);
            single = chosen.isEmpty() ? null : chosen.get(0);
            enabled = !chosen.isEmpty();
        }
        wallpaper = single;
        wallpapers = Collections.unmodifiableList(files);
        wallpaperEnabled = enabled;
        festival = Festival.parse(get(ConfigKeys.FESTIVAL), get(ConfigKeys.FESTIVAL_UNTIL), get(ConfigKeys.GREETING),
                get(ConfigKeys.ACCENT_COLOR));
    }

    /** The value of {@code key} through the four Schichten. */
    @SuppressWarnings("unchecked")
    <T> T get(ConfigKey<T> key) {
        return (T) values.get(key.name);
    }

    /** The theme's config.json alone, without config.xml or the TV's choices; null without one. Blocking. */
    static JSONObject theme(Context ctx) {
        File dir = dir(ctx);
        return readOverlay(ctx, dir != null ? new File(dir, FILE_NAME) : null,
                Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()));
    }

    /** Opens a bundled asset by file name; in the app it is the asset manager's open under profiles/. */
    interface AssetOpener {
        InputStream open(String name) throws IOException;
    }

    // shortcut: exact Build.MODEL match, a renamed or new model gets no profile; upgrade to a model-to-file list
    // once a third TV needs it.
    /** The profile file for a TV model: "Philips Google TV TA5" is philips_google_tv_ta5.json; null for none. */
    static String profileFileName(String model) {
        String name = model == null ? "" : model.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_|_$", "");
        return name.isEmpty() ? null : name + ".json";
    }

    /** This model's device profile, a config.json shipped in assets/profiles; null for a model without one. */
    static JSONObject profile(String model, AssetOpener assets) {
        String name = profileFileName(model);
        if (name == null) return null;
        try (InputStream in = assets.open(name)) {
            return parse(in);
        } catch (IOException e) {
            return null;   // no profile file for this model: config.xml's defaults stand
        } catch (JSONException e) {
            Log.w(TAG, "ignoring profile " + name + ": " + e.getMessage());
            return null;
        }
    }

    private static JSONObject deviceProfile;
    private static boolean deviceProfileLoaded;

    /** The profile of this TV, parsed once per process (Build.MODEL does not change). Callers must not change it. */
    static synchronized JSONObject profile(Context ctx) {
        if (!deviceProfileLoaded) {
            deviceProfile = profile(Build.MODEL, name -> ctx.getAssets().open("profiles/" + name));
            deviceProfileLoaded = true;
        }
        return deviceProfile;
    }

    /** The folder the theme tools push into; null when external storage is unavailable. */
    static File dir(Context ctx) {
        return ctx.getExternalFilesDir(null);
    }

    static Config load(Context ctx) {
        File dir = dir(ctx);
        File file = dir != null ? new File(dir, FILE_NAME) : null;
        boolean mounted = Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState());
        JSONObject theme = readOverlay(ctx, file, mounted);
        JSONObject user = UserSettings.read(ctx);
        // A theme push or reset invalidates choices made on the TV. On first use, remember the
        // current theme without clearing choices from an older launcher version.
        SharedPreferences choices = ctx.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE);
        // Unmounted storage looks like a theme reset; compare only once the file is readable.
        if (mounted) syncThemeChoices(choices, dir, file);
        return from(xmlLayer(ctx.getResources()), profile(ctx), theme, user, choices.getAll(), dir);
    }

    /** One key through the four Schichten, read fresh; for a module that needs a single setting. Blocking. */
    static <T> T read(Context ctx, ConfigKey<T> key) {
        JSONObject xml = xmlLayer(ctx.getResources(), key);
        JSONObject profile = key.allowedIn(ConfigKey.PROFILE) ? profile(ctx) : null;
        JSONObject theme = key.allowedIn(ConfigKey.THEME) ? theme(ctx) : null;
        if (!key.allowedIn(ConfigKey.VIEWER)) return ConfigKeys.resolve(key, xml, profile, theme, null);
        Map<String, ?> prefs = key.inPrefs()
                ? ctx.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE).getAll() : null;
        return ConfigKeys.resolve(key, xml, profile, theme, viewer(UserSettings.config(ctx), prefs));
    }

    /** What the TV ships before a theme or the viewer: config.xml with the Geräteprofil on top. Blocking. */
    static <T> T shipped(Context ctx, ConfigKey<T> key) {
        return ConfigKeys.resolve(key, xmlLayer(ctx.getResources(), key), profile(ctx), null, null);
    }

    /** The config.xml Schicht for one key: empty when config.xml does not set it, null when it cannot be read. */
    private static JSONObject xmlLayer(Resources res, ConfigKey<?> key) {
        JSONObject xml = new JSONObject();
        try {
            if (key.xmlRes != 0) xml.put(key.name, xmlValue(res, key));
            return xml;
        } catch (JSONException e) {
            Log.w(TAG, "config.xml " + key.name + ": " + e.getMessage());
            return null;
        }
    }

    /** The config.xml Schicht: every key with a resource, as the JSON a theme would write. */
    static JSONObject xmlLayer(Resources res) {
        JSONObject out = new JSONObject();
        for (ConfigKey<?> key : ConfigKeys.all()) {
            if (key.xmlRes == 0) continue;
            try {
                out.put(key.name, xmlValue(res, key));
            } catch (JSONException e) {
                Log.w(TAG, "config.xml " + key.name + ": " + e.getMessage());
            }
        }
        return out;
    }

    private static Object xmlValue(Resources res, ConfigKey<?> key) throws JSONException {
        switch (key.shape) {
            case BOOL: return res.getBoolean(key.xmlRes);
            case INT: return res.getInteger(key.xmlRes);
            case STRINGS: return new JSONArray(Arrays.asList(res.getStringArray(key.xmlRes)));
            case INTS: return new JSONArray(res.getIntArray(key.xmlRes));
            default: return res.getString(key.xmlRes);
        }
    }

    /**
     * The viewer's Schicht: the choices in {@link UserSettings}, with the ones Launcher settings keeps in
     * {@link #SETTINGS_NAME} ({@link ConfigKey#PREFS}) on top. Copies, never changes, its arguments.
     */
    static JSONObject viewer(JSONObject userConfig, Map<String, ?> prefs) {
        JSONObject out = overlay(null, userConfig);
        if (out == null) out = new JSONObject();
        if (prefs == null) return out;
        for (ConfigKey<?> key : ConfigKeys.all()) {
            Object value = key.inPrefs() ? prefs.get(key.name) : null;
            if (value == null) continue;
            try {
                out.put(key.name, value);
            } catch (JSONException ignored) {
                // a value JSON cannot hold is no choice
            }
        }
        return out;
    }

    /**
     * Home's settings from the four Schichten. Plain Java, so the layer order is testable: {@code xml} is
     * {@link #xmlLayer}, {@code userRoot} the whole {@link UserSettings} file, {@code prefs} {@link #SETTINGS_NAME}.
     */
    static Config from(JSONObject xml, JSONObject profile, JSONObject theme, JSONObject userRoot,
                       Map<String, ?> prefs, File dir) {
        JSONObject user = userRoot == null ? new JSONObject() : userRoot;
        JSONObject userConfig = user.optJSONObject(UserSettings.CONFIG);
        return new Config(ConfigKeys.resolve(xml, profile, theme, viewer(userConfig, prefs)), userConfig,
                user.optJSONArray(UserSettings.HIDDEN), dir);
    }

    boolean rowShown(String id) {
        return homeRows.isShown(id);
    }

    /** The theme's keys with the TV's on top; null when there is neither. Copies, never changes, its arguments. */
    static JSONObject overlay(JSONObject theme, JSONObject user) {
        boolean noUser = user == null || user.length() == 0;
        if (theme == null && noUser) return null;
        try {
            JSONObject out = theme == null ? new JSONObject() : new JSONObject(theme.toString());
            if (!noUser) {
                for (java.util.Iterator<String> it = user.keys(); it.hasNext(); ) {
                    String key = it.next();
                    out.put(key, user.get(key));
                }
            }
            return out;
        } catch (org.json.JSONException e) {
            return theme;
        }
    }

    /**
     * Deletes one key from the theme's config.json on the TV, for a key the viewer removed in Launcher settings. The
     * file stamp the theme choices are matched against moves with it, so the rewrite is not taken for a new theme.
     */
    static boolean removeThemeKey(Context ctx, String name) {
        File dir = dir(ctx);
        File file = dir == null ? null : new File(dir, FILE_NAME);
        JSONObject json = read(file);
        if (json == null || !json.has(name)) return true;
        SharedPreferences choices = ctx.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE);
        File revision = new File(dir, THEME_REVISION_NAME);
        boolean current = (fileStamp(file) + ":" + revisionToken(revision)).equals(choices.getString(THEME_SIGNATURE_KEY, null));
        json.remove(name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w(TAG, "could not remove " + name + " from " + file + ": " + e.getMessage());
            return false;
        }
        if (current) choices.edit().putString(THEME_SIGNATURE_KEY, fileStamp(file) + ":" + revisionToken(revision)).commit();
        return true;
    }

    private static void syncThemeChoices(SharedPreferences choices, File dir, File config) {
        File revision = dir == null ? null : new File(dir, THEME_REVISION_NAME);
        String token = revisionToken(revision);
        String signature = fileStamp(config) + ":" + token;
        String seen = choices.getString(THEME_SIGNATURE_KEY, null);
        if (seen == null) {
            // Existing preferences survive an app upgrade, unless the first launch follows an
            // explicit theme push or reset by the updated tools.
            SharedPreferences.Editor editor = choices.edit();
            if (!"absent".equals(token)) for (String key : THEME_CHOICES) editor.remove(key);
            editor.putString(THEME_SIGNATURE_KEY, signature).commit();
        } else if (!seen.equals(signature)) {
            SharedPreferences.Editor editor = choices.edit();
            for (String key : THEME_CHOICES) editor.remove(key);
            editor.putString(THEME_SIGNATURE_KEY, signature).commit();
        }
    }

    private static String fileStamp(File file) {
        return file != null && file.isFile() ? file.length() + "@" + file.lastModified() : "absent";
    }

    private static String revisionToken(File file) {
        if (file == null || !file.isFile() || file.length() > 64) return "absent";
        try (InputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int n = in.read(bytes);
            return n > 0 ? new String(bytes, 0, n, StandardCharsets.US_ASCII) : "absent";
        } catch (Exception ignored) {
            return "absent";
        }
    }

    /** Reads and parses the overlay; any problem means "no overlay", never a crash on the home screen. */
    /**
     * The overlay, or before external storage is mounted, the copy kept from the last time it was read. Home can
     * start before the card is mounted (seen at every boot on a Xiaomi MiTV-MTEQ0), and without the copy it comes
     * up with the built-in dock order. A missing file on mounted storage still means no overlay.
     */
    private static JSONObject readOverlay(Context ctx, File file, boolean mounted) {
        File copy = new File(ctx.getFilesDir(), FILE_NAME);
        if (!mounted) return read(copy);
        JSONObject json = read(file);
        if (json == null) {
            copy.delete();
        } else {
            try (FileOutputStream out = new FileOutputStream(copy)) {
                out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                Log.w(TAG, "could not keep a copy of " + file + ": " + e.getMessage());
            }
        }
        return json;
    }

    private static JSONObject read(File file) {
        if (file == null || !file.isFile()) return null;
        if (file.length() > 64 * 1024) {
            Log.w(TAG, "ignoring " + file + ": larger than 64 KB");
            return null;
        }
        try (InputStream in = new FileInputStream(file)) {
            return parse(in);
        } catch (Exception e) {
            Log.w(TAG, "ignoring " + file + ": " + e.getMessage());
            return null;
        }
    }

    private static JSONObject parse(InputStream in) throws IOException, JSONException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        for (int n; (n = in.read(buf)) > 0; ) bytes.write(buf, 0, n);
        String text = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);   // Windows editors add a BOM
        return new JSONObject(text);
    }

    /** "package=value" entries; an entry without both halves is skipped, and a later entry for a package wins. */
    static Map<String, String> packageMap(List<String> entries) {
        Map<String, String> out = new HashMap<>();
        for (String entry : entries) {
            int eq = entry.indexOf('=');
            if (eq <= 0) continue;
            String pkg = entry.substring(0, eq).trim(), value = entry.substring(eq + 1).trim();
            if (!pkg.isEmpty() && !value.isEmpty()) out.put(pkg, value);
        }
        return out;
    }
}
