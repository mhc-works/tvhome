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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The launcher's settings: the values in res/values/config.xml, with an optional overlay read from
 * {@code config.json} in the app's external files directory
 * ({@code /sdcard/Android/data/com.mhc_works.tvhome/files/}). Every key in the JSON is optional and an
 * unknown or badly typed key is ignored, so a theme can change the dock and the look without a rebuild:
 * {@code tools/theme.sh themes/<name>} pushes a theme folder there and restarts Home. Choices made in the launcher's
 * Settings on the TV ({@link UserSettings}, same keys) go over all of it. The order, lowest first: config.xml, the
 * device profile (assets/profiles, chosen by the TV's model), the theme, then the TV's own choice.
 *
 * Read once in {@link MainActivity#onCreate}; nothing here touches the network.
 */
final class Config {
    private static final String TAG = "TvHome.Config";
    static final String FILE_NAME = "config.json";
    static final String WALLPAPER_NAME = "wallpaper.jpg";
    static final String SETTINGS_NAME = "launcher_settings";
    // Only cleared on a theme change: older launchers stored these two choices.
    static final String ROWS_BELOW_DOCK_KEY = "rows_below_dock";
    static final String WALLPAPER_CHOICE_KEY = "wallpaper_choice";
    static final String DOCK_OPACITY_KEY = "dock_opacity";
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

    final List<String> dockApps;
    final List<String> hiddenApps;
    final String liveTvPackage;
    final String liveTvAction;
    final String liveTvInputId;
    /** The Live TV app's banner views, "number_id,name_id" (live_tv_banner; LiveTvBanner). Empty: off. */
    final String liveTvBanner;
    /** The one channel list offered, a row's internal_provider_flag1 (live_tv_channel_list). Empty: every row. */
    final String liveTvChannelList;
    /** Package to the action its tile sends instead of opening the start screen (config.xml, launch_actions). */
    final Map<String, String> launchActions;
    /** Package to the name its tile shows instead of the app's label (config.xml, app_labels). */
    final Map<String, String> appLabels;
    /** Package to a bundled banner_* drawable its tile shows instead of the app's art (config.xml, app_banners). */
    final Map<String, String> appBanners;
    final String sourcePanelService;
    final String sourcePanelAction;
    /** One int extra for the source panel, "name=value" (config.xml source_panel_extra); empty for none. */
    final String sourcePanelExtra;
    /** List Coocaa OS sources from com.skyworth.tv in the Inputs menu (config.xml coocaa_sources). */
    final boolean coocaaSources;
    final String inputAction;
    /** Scheme an Inputs row's passthrough URI is sent with instead of content:// (config.xml input_uri_scheme). */
    final String inputUriScheme;
    final int columns;
    final boolean animations;
    final boolean advancedEffects;
    final boolean shamsiDate;
    final boolean moduleCards;
    /** Calmer motion for weak GPUs (config.xml, reduced_motion): stiff spring, short fades, no replay. */
    final boolean reducedMotion;
    /** Open the Live TV app on the first Home after the TV starts (config.xml, boot_to_live_tv). */
    final boolean bootToLiveTv;
    /** Show the Open on start row in Launcher settings (config.xml, open_on_start_choice). */
    final boolean openOnStartChoice;
    /** Show the Wi-Fi/Ethernet pill in the top bar (config.xml, show_network_pill). */
    /** Fetch a large picture for a show that has none, from TVmaze or TMDB (config.xml, online_artwork). */
    final boolean onlineArtwork;
    /** A station card (Recent TV, channel overview) shows its Senderlogo (config.xml, senderlogo); independent of online_artwork. */
    final boolean senderlogo;
    final boolean showNetworkPill;
    /** Decode wallpapers in 32-bit colour instead of RGB_565 (config.xml wallpaper_true_color). */
    final boolean wallpaperTrueColor;
    final String vpnApp;
    final boolean showHomeSettingsShortcut;
    /** One line under the clock: CPU, free memory, free storage. Off unless config or a theme turns it on. */
    final boolean showStats;
    /** App library pill after the last Home row (config.xml app_library). */
    final boolean appLibrary;
    /** OK directly toggles Home membership in the library (app_library_selection). */
    final boolean appLibrarySelection;
    /** OK opens every app in the library; Add to Home stays in the hold menu (library_ok_opens). */
    final boolean libraryOkOpens;
    /** Background colour behind everything, #RRGGBB; black unless a theme says otherwise. */
    final int backgroundColor;
    /** Time-of-day backdrop, 0 to 100 (config.xml, sky_intensity); 0 keeps the plain background. */
    final int skyIntensity;
    /** Remote keycodes that open Settings through HomeKeyService (config.xml, settings_key_keycodes). */
    final int[] settingsKeycodes;
    /** Extra keycodes that open the input switcher in InputKeyService (config.xml input_key_keycodes). */
    final int[] inputKeycodes;
    /** Remote buttons that open an app, "keycode:package" or "KEYCODE_NAME:package" (config.xml app_keys). */
    final List<String> appKeys;
    /** Vendor source numbers for the Inputs menu, "HW5=23" entries (input_sources, see TvInputs#mappedSource). */
    final String[] inputSources;
    /** The scancode this remote's App button sends; the key services read it as 801 (app_button_scancode). */
    final int appButtonScancode;
    /** Whether the key services request key filtering (config.xml or theme key_filter); false keeps key
     *  auto-repeat working on firmware whose AccessibilityInputFilter drops repeats (TCL Android 12). */
    final boolean keyFilter;
    /** With keyFilter on, the key services stop filtering while a game controller is connected (gamepad_passthrough). */
    final boolean gamepadPassthrough;
    /** With keyFilter on, the key services swallow Volume Up/Down and repeat a held one themselves (consume_volume_keys). */
    final boolean consumeVolumeKeys;
    /** Stock launcher whose home screen is sent back here if the firmware revives it (config.xml stock_home_redirect). */
    final String stockHomeRedirect;
    /** A Live TV window the firmware opens by itself at power-on is sent back to Home (power_on_home). */
    final boolean powerOnHome;
    /** The Settings button opens the quick settings panel instead of the TV's Settings (settings_key_panel). */
    final boolean settingsKeyPanel;
    /** Whether themes may show a wallpaper (config.json, wallpaper). */
    final boolean wallpaperEnabled;
    /** Full-screen picture behind the launcher, or null for the plain colour. */
    final File wallpaper;
    /** Rotating theme images, or the single wallpaper when no collection is configured. */
    final List<File> wallpapers;
    final int wallpaperRotationMinutes;
    final int wallpaperDim;
    /**
     * Playback order for a wallpaper collection: {@code sequential} or {@code shuffle}. Missing or
     * invalid values keep the historical shuffle so existing themes rotate exactly as before.
     */
    final String wallpaperOrder;
    /** Festive skin from a theme (festival, festival_until, greeting, accent_color); {@link Festival#NONE} if none. */
    final Festival festival;
    /** F1 weekends from a theme's race_calendar (see RaceWeekend); empty when the theme has none. */
    final List<RaceWeekend.Race> raceCalendar;
    /** Minutes Home may sit untouched before the clock screensaver (config.xml, home_idle_clock_minutes); 0 is off. */
    final int homeIdleClockMinutes;
    /** A rotating collection's groups by time of day, as file names (config.xml, wallpaper_moods); empty rotates through all of it. */
    final Map<String, Set<String>> wallpaperMoods;

    /** The data rows on Home: their order and which are on (config.xml / theme home_rows, the TV's choice on top). */
    final HomeRows.State homeRows;
    /** The order and switches config.xml and the theme give, before the TV's choice (Standardreihenfolge). */
    final HomeRows.State homeRowsDefault;

    /** Show each rotating wallpaper's name from wallpapers/captions.txt (config.xml / theme wallpaper_captions). */
    final boolean wallpaperCaptions;
    /** Answer VIEW_INPUTS with the Inputs menu (handle_view_inputs); see InputsRequestActivity. */
    final boolean handleViewInputs;
    /** Hold OK on a tile opens a menu (Move, Remove from Home, App info) instead of App info (config.xml / theme tile_menu). */
    final boolean tileMenu;
    /** The clock screensaver over Home's wallpaper instead of the black glow (config.xml, clock_wallpaper). */
    final boolean clockWallpaper;
    /** How dark the clock screensaver's wallpaper is, 0 to 90 % (config.xml, clock_wallpaper_dim). */
    final int clockWallpaperDim;
    /** The clock screensaver's coloured glow; false leaves the clock on plain black, e.g. for an OLED (config.xml, clock_glow). */
    final boolean clockGlow;

    /** hidden_apps with the apps hidden on the TV (Ausgeblendet): never shown as tiles. */
    final List<String> hiddenPackages;

    /** Every key's value by name, from {@link ConfigKeys#resolve}. */
    private final Map<String, Object> values;

    /** The value of {@code key} through the four Schichten. */
    @SuppressWarnings("unchecked")
    <T> T get(ConfigKey<T> key) {
        return (T) values.get(key.name);
    }

    private Config(List<String> dockApps, List<String> hiddenApps, String liveTvPackage, String liveTvAction,
                   String liveTvInputId, String liveTvBanner, String liveTvChannelList,
                   Map<String, String> launchActions,
                   Map<String, String> appLabels,
                   Map<String, String> appBanners, String sourcePanelService, String sourcePanelAction,
                   String sourcePanelExtra, boolean coocaaSources, String inputAction, String inputUriScheme,
                   int columns, boolean animations, boolean advancedEffects, boolean shamsiDate, boolean moduleCards,
                   boolean reducedMotion, boolean bootToLiveTv, boolean openOnStartChoice, boolean showNetworkPill,
                   boolean wallpaperTrueColor, String vpnApp, boolean showHomeSettingsShortcut, boolean showStats,
                   boolean appLibrary, boolean appLibrarySelection, boolean libraryOkOpens, int backgroundColor,
                   int skyIntensity, int[] settingsKeycodes, boolean settingsKeyPanel,
                   boolean wallpaperEnabled, File wallpaper, List<File> wallpapers, int wallpaperRotationMinutes,
                   int wallpaperDim, String wallpaperOrder, Festival festival, int[] inputKeycodes,
                   List<String> appKeys, String[] inputSources, int appButtonScancode, String stockHomeRedirect,
                   List<RaceWeekend.Race> raceCalendar,
                   int homeIdleClockMinutes, boolean keyFilter, boolean wallpaperCaptions, boolean handleViewInputs,
                   boolean tileMenu, Map<String, Set<String>> wallpaperMoods, boolean gamepadPassthrough,
                   boolean consumeVolumeKeys, boolean powerOnHome, boolean clockWallpaper, int clockWallpaperDim,
                   boolean clockGlow, boolean onlineArtwork, boolean senderlogo,
                   HomeRows.State homeRows, HomeRows.State homeRowsDefault, Map<String, Object> values) {
        this.values = values;
        this.hiddenPackages = Collections.unmodifiableList(hiddenApps);
        this.onlineArtwork = onlineArtwork;
        this.senderlogo = senderlogo;
        this.homeRows = homeRows;
        this.homeRowsDefault = homeRowsDefault;
        this.handleViewInputs = handleViewInputs;
        this.tileMenu = tileMenu;
        this.inputKeycodes = inputKeycodes;
        this.appKeys = Collections.unmodifiableList(appKeys);
        this.inputSources = inputSources;
        this.appButtonScancode = appButtonScancode;
        this.keyFilter = keyFilter;
        this.stockHomeRedirect = stockHomeRedirect;
        this.dockApps = Collections.unmodifiableList(dockApps);
        this.hiddenApps = Collections.unmodifiableList(hiddenApps);
        this.liveTvPackage = liveTvPackage;
        this.liveTvAction = liveTvAction;
        this.liveTvInputId = liveTvInputId;
        this.liveTvBanner = liveTvBanner;
        this.liveTvChannelList = liveTvChannelList;
        this.launchActions = Collections.unmodifiableMap(launchActions);
        this.appLabels = Collections.unmodifiableMap(appLabels);
        this.appBanners = Collections.unmodifiableMap(appBanners);
        this.sourcePanelService = sourcePanelService;
        this.sourcePanelAction = sourcePanelAction;
        this.sourcePanelExtra = sourcePanelExtra;
        this.coocaaSources = coocaaSources;
        this.inputAction = inputAction;
        this.inputUriScheme = inputUriScheme;
        this.columns = columns;
        this.animations = animations;
        this.advancedEffects = advancedEffects;
        this.shamsiDate = shamsiDate;
        this.moduleCards = moduleCards;
        this.reducedMotion = reducedMotion;
        this.bootToLiveTv = bootToLiveTv;
        this.openOnStartChoice = openOnStartChoice;
        this.showNetworkPill = showNetworkPill;
        this.wallpaperTrueColor = wallpaperTrueColor;
        this.vpnApp = vpnApp;
        this.showHomeSettingsShortcut = showHomeSettingsShortcut;
        this.showStats = showStats;
        this.appLibrary = appLibrary;
        this.appLibrarySelection = appLibrarySelection;
        this.libraryOkOpens = libraryOkOpens;
        this.backgroundColor = backgroundColor;
        this.skyIntensity = skyIntensity;
        this.settingsKeycodes = settingsKeycodes;
        this.settingsKeyPanel = settingsKeyPanel;
        this.wallpaperEnabled = wallpaperEnabled;
        this.wallpaper = wallpaper;
        this.wallpapers = Collections.unmodifiableList(wallpapers);
        this.wallpaperRotationMinutes = wallpaperRotationMinutes;
        this.wallpaperDim = wallpaperDim;
        this.wallpaperOrder = wallpaperOrder;
        this.festival = festival;
        this.raceCalendar = Collections.unmodifiableList(raceCalendar);
        this.homeIdleClockMinutes = homeIdleClockMinutes;
        this.wallpaperMoods = wallpaperMoods;
        this.gamepadPassthrough = gamepadPassthrough;
        this.consumeVolumeKeys = consumeVolumeKeys;
        this.powerOnHome = powerOnHome;
        this.clockWallpaper = clockWallpaper;
        this.clockWallpaperDim = clockWallpaperDim;
        this.clockGlow = clockGlow;
        this.wallpaperCaptions = wallpaperCaptions;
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

    /** input_sources from the JSON when it has the key, else the fallback. */
    static String[] inputSources(JSONObject json, String[] fallback) {
        if (json == null) return fallback;
        return stringList(json, "input_sources", Arrays.asList(fallback)).toArray(new String[0]);
    }

    /** The remote entries the TV ships before the viewer changes any: the profile's, else config.xml's. */
    static List<String> shippedAppKeys(JSONObject profile, List<String> configXmlAppKeys) {
        return profile == null ? configXmlAppKeys : stringList(profile, "app_keys", configXmlAppKeys);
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
        JSONObject xml = new JSONObject();
        try {
            if (key.xmlRes != 0) xml.put(key.name, xmlValue(ctx.getResources(), key));
        } catch (JSONException e) {
            xml = null;
        }
        JSONObject profile = key.allowedIn(ConfigKey.PROFILE) ? profile(ctx) : null;
        JSONObject theme = key.allowedIn(ConfigKey.THEME) ? theme(ctx) : null;
        if (!key.allowedIn(ConfigKey.VIEWER)) return ConfigKeys.resolve(key, xml, profile, theme, null);
        Map<String, ?> prefs = key.inPrefs()
                ? ctx.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE).getAll() : null;
        return ConfigKeys.resolve(key, xml, profile, theme, viewer(UserSettings.config(ctx), prefs));
    }

    /** What the TV ships before a theme or the viewer: config.xml with the Geräteprofil on top. Blocking. */
    static <T> T shipped(Context ctx, ConfigKey<T> key) {
        JSONObject xml = new JSONObject();
        try {
            if (key.xmlRes != 0) xml.put(key.name, xmlValue(ctx.getResources(), key));
        } catch (JSONException e) {
            xml = null;
        }
        return ConfigKeys.resolve(key, xml, profile(ctx), null, null);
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
    static Config from(JSONObject xml, JSONObject profile, JSONObject themeFile, JSONObject userRoot,
                       Map<String, ?> prefs, File dir) {
        JSONObject user = userRoot == null ? new JSONObject() : userRoot;
        Map<String, Object> values = ConfigKeys.resolve(xml, profile, themeFile,
                viewer(user.optJSONObject(UserSettings.CONFIG), prefs));
        List<String> dock = xmlStrings(xml, "dock_apps");
        List<String> hidden = xmlStrings(xml, "hidden_apps");
        String liveTv = xml.optString("live_tv_package").trim();
        String liveTvAction = xml.optString("live_tv_action").trim();
        String liveTvInputId = xml.optString("live_tv_input_id").trim();
        String liveTvBanner = xml.optString("live_tv_banner").trim();
        String liveTvChannelList = xml.optString("live_tv_channel_list").trim();
        List<String> launchActions = xmlStrings(xml, "launch_actions");
        List<String> appLabels = xmlStrings(xml, "app_labels");
        List<String> appBanners = xmlStrings(xml, "app_banners");
        String panelService = xml.optString("source_panel_service").trim();
        String panelAction = xml.optString("source_panel_action").trim();
        String panelExtra = xml.optString("source_panel_extra").trim();
        boolean coocaaSources = xml.optBoolean("coocaa_sources");
        String inputAction = xml.optString("input_action").trim();
        String inputUriScheme = xml.optString("input_uri_scheme").trim();
        int columns = xml.optInt("columns");
        boolean animations = xml.optBoolean("animations");
        boolean advancedEffects = xml.optBoolean("advanced_effects");
        boolean shamsi = xml.optBoolean("shamsi_date");
        boolean moduleCards = xml.optBoolean("module_cards");
        boolean reducedMotion = xml.optBoolean("reduced_motion");
        boolean bootToLiveTv = xml.optBoolean("boot_to_live_tv");
        boolean openOnStartChoice = xml.optBoolean("open_on_start_choice");
        boolean onlineArtwork = xml.optBoolean("online_artwork");
        boolean senderlogo = xml.optBoolean("senderlogo");
        List<String> homeRows = xmlStrings(xml, "home_rows");
        boolean showNetworkPill = xml.optBoolean("show_network_pill");
        boolean wallpaperTrueColor = xml.optBoolean("wallpaper_true_color");
        boolean wallpaperCaptions = xml.optBoolean("wallpaper_captions");
        boolean tileMenu = xml.optBoolean("tile_menu");
        String vpn = xml.optString("vpn_app").trim();
        boolean homeSettings = xml.optBoolean("show_home_settings_shortcut");
        boolean showStats = xml.optBoolean("show_stats");
        boolean library = xml.optBoolean("app_library");
        boolean librarySelection = xml.optBoolean("app_library_selection");
        boolean libraryOkOpens = xml.optBoolean("library_ok_opens");
        int background = 0xFF000000;
        int skyIntensity = xml.optInt("sky_intensity");
        int[] settingsKeycodes = xmlInts(xml, "settings_key_keycodes");
        boolean settingsKeyPanel = xml.optBoolean("settings_key_panel");
        int[] inputKeycodes = xmlInts(xml, "input_key_keycodes");
        boolean handleViewInputs = xml.optBoolean("handle_view_inputs");
        List<String> appKeys = xmlStrings(xml, "app_keys");
        String[] inputSources = xmlStrings(xml, "input_sources").toArray(new String[0]);
        int appButtonScancode = xml.optInt("app_button_scancode");
        String stockHomeRedirect = xml.optString("stock_home_redirect").trim();
        int idleClockMinutes = xml.optInt("home_idle_clock_minutes");
        boolean keyFilter = xml.optBoolean("key_filter");
        boolean gamepadPassthrough = xml.optBoolean("gamepad_passthrough");
        boolean consumeVolumeKeys = xml.optBoolean("consume_volume_keys");
        boolean powerOnHome = xml.optBoolean("power_on_home");
        Map<String, Set<String>> wallpaperMoods = moods(xml.optString("wallpaper_moods"));
        boolean clockWallpaper = xml.optBoolean("clock_wallpaper");
        int clockWallpaperDim = xml.optInt("clock_wallpaper_dim");
        boolean clockGlow = xml.optBoolean("clock_glow");
        // config.xml, then this TV's device profile, then the pushed theme, then the TV's own choice.
        JSONObject theme = overlay(profile, themeFile);
        JSONObject json = overlay(theme, user.optJSONObject(UserSettings.CONFIG));
        // The defaults come from config.xml, the profile and the theme; the TV's own choice is laid over them below.
        if (theme != null) homeRows = stringList(theme, "home_rows", homeRows);
        if (json != null) {
            dock = stringList(json, "dock_apps", dock);
            hidden = stringList(json, "hidden_apps", hidden);
            liveTv = string(json, "live_tv_package", liveTv);
            liveTvAction = string(json, "live_tv_action", liveTvAction);
            liveTvInputId = string(json, "live_tv_input_id", liveTvInputId);
            liveTvBanner = string(json, "live_tv_banner", liveTvBanner);
            liveTvChannelList = string(json, "live_tv_channel_list", liveTvChannelList);
            launchActions = stringList(json, "launch_actions", launchActions);
            appLabels = stringList(json, "app_labels", appLabels);
            appBanners = stringList(json, "app_banners", appBanners);
            panelService = string(json, "source_panel_service", panelService);
            panelAction = string(json, "source_panel_action", panelAction);
            panelExtra = string(json, "source_panel_extra", panelExtra).trim();
            coocaaSources = bool(json, "coocaa_sources", coocaaSources);
            inputAction = string(json, "input_action", inputAction);
            inputUriScheme = string(json, "input_uri_scheme", inputUriScheme).trim();
            columns = integer(json, "columns", columns, 1, 8);
            animations = bool(json, "animations", animations);
            advancedEffects = bool(json, "advanced_effects", advancedEffects);
            shamsi = bool(json, "shamsi_date", shamsi);
            moduleCards = bool(json, "module_cards", moduleCards);
            reducedMotion = bool(json, "reduced_motion", reducedMotion);
            bootToLiveTv = bool(json, "boot_to_live_tv", bootToLiveTv);
            openOnStartChoice = bool(json, "open_on_start_choice", openOnStartChoice);
            onlineArtwork = bool(json, "online_artwork", onlineArtwork);
            senderlogo = bool(json, "senderlogo", senderlogo);
            showNetworkPill = bool(json, "show_network_pill", showNetworkPill);
            wallpaperTrueColor = bool(json, "wallpaper_true_color", wallpaperTrueColor);
            wallpaperCaptions = bool(json, "wallpaper_captions", wallpaperCaptions);
            tileMenu = bool(json, "tile_menu", tileMenu);
            vpn = string(json, "vpn_app", vpn);
            homeSettings = bool(json, "show_home_settings_shortcut", homeSettings);
            showStats = bool(json, "show_stats", showStats);
            library = bool(json, "app_library", library);
            librarySelection = bool(json, "app_library_selection", librarySelection);
            libraryOkOpens = bool(json, "library_ok_opens", libraryOkOpens);
            background = color(json, "background_color", background);
            skyIntensity = integer(json, "sky_intensity", skyIntensity, 0, 100);
            settingsKeycodes = intArray(json, "settings_key_keycodes", settingsKeycodes);
            settingsKeyPanel = bool(json, "settings_key_panel", settingsKeyPanel);
            inputKeycodes = intArray(json, "input_key_keycodes", inputKeycodes);
            handleViewInputs = bool(json, "handle_view_inputs", handleViewInputs);
            appKeys = stringList(json, "app_keys", appKeys);
            inputSources = inputSources(json, inputSources);
            appButtonScancode = integer(json, "app_button_scancode", appButtonScancode, 1, 1000);
            stockHomeRedirect = string(json, "stock_home_redirect", stockHomeRedirect);
            idleClockMinutes = integer(json, "home_idle_clock_minutes", idleClockMinutes, 0, 1440);
            keyFilter = bool(json, "key_filter", keyFilter);
            gamepadPassthrough = bool(json, "gamepad_passthrough", gamepadPassthrough);
            consumeVolumeKeys = bool(json, "consume_volume_keys", consumeVolumeKeys);
            powerOnHome = bool(json, "power_on_home", powerOnHome);
            JSONObject moods = json.optJSONObject("wallpaper_moods");
            if (moods != null) wallpaperMoods = moods(moods);
            clockWallpaper = bool(json, "clock_wallpaper", clockWallpaper);
            clockWallpaperDim = integer(json, "clock_wallpaper_dim", clockWallpaperDim, 0, 90);
            clockGlow = bool(json, "clock_glow", clockGlow);
        }
        Set<String> hiddenOnTv = HiddenItems.apps(HiddenItems.keys(HiddenItems.decode(user.optJSONArray(UserSettings.HIDDEN))));
        for (String pkg : hiddenOnTv) if (!hidden.contains(pkg)) hidden.add(pkg);
        Map<String, ?> choices = prefs == null ? Collections.emptyMap() : prefs;
        if (choices.get("columns") instanceof Integer) columns = (Integer) choices.get("columns");
        if (choices.get("animations") instanceof Boolean) animations = (Boolean) choices.get("animations");
        Object effects = choices.get("advanced_effects");
        if (effects instanceof Boolean) advancedEffects = (Boolean) effects;
        File wallpaper = dir != null ? new File(dir, WALLPAPER_NAME) : null;
        if (wallpaper != null && !(wallpaper.isFile() && wallpaper.length() > 0)) wallpaper = null;
        // A theme can also switch the wallpaper off while the file is still there.
        boolean wallpaperEnabled = json == null || bool(json, "wallpaper", true);
        if (!wallpaperEnabled) wallpaper = null;
        int rotationMinutes = json == null ? 0 : integer(json, "wallpaper_rotation_minutes", 0, 0, 1440);
        int wallpaperDim = json == null ? 0 : integer(json, "wallpaper_dim", 0, 0, 90);
        String wallpaperOrder = json == null ? WallpaperRotation.ORDER_SHUFFLE
                : string(json, "wallpaper_order", WallpaperRotation.ORDER_SHUFFLE);
        // An unknown order must not silently change how an existing collection rotates.
        if (!WallpaperRotation.validOrder(wallpaperOrder)) wallpaperOrder = WallpaperRotation.ORDER_SHUFFLE;
        List<File> wallpapers = new ArrayList<>();
        if (rotationMinutes > 0 && dir != null && wallpaperEnabled) {
            wallpapers.addAll(WallpaperRotation.images(new File(dir, "wallpapers")));
        }
        if (wallpapers.isEmpty() && wallpaper != null) wallpapers.add(wallpaper);
        // An on-TV wallpaper pick overrides the theme: a filename from the wallpapers/
        // collection, or "none". Unset means the theme decides (off by default).
        String wallpaperChoice = choices.get(WALLPAPER_CHOICE_KEY) instanceof String
                ? (String) choices.get(WALLPAPER_CHOICE_KEY) : null;
        List<File> chosen = WallpaperRotation.chosen(dir == null ? Collections.emptyList()
                : WallpaperRotation.images(new File(dir, "wallpapers")), wallpaper, wallpaperChoice);
        if (chosen != null) {
            wallpapers.clear();
            wallpapers.addAll(chosen);
            wallpaper = chosen.isEmpty() ? null : chosen.get(0);
            wallpaperEnabled = !chosen.isEmpty();
        }
        // A festive skin comes only from a theme; config.xml has no festival.
        Festival festival = json == null ? Festival.NONE : Festival.parse(string(json, "festival", ""),
                string(json, "festival_until", ""), string(json, "greeting", ""), string(json, "accent_color", ""));

        return new Config(dock, hidden, liveTv, liveTvAction, liveTvInputId, liveTvBanner, liveTvChannelList,
                packageMap(launchActions), packageMap(appLabels),
                packageMap(appBanners), panelService, panelAction, panelExtra, coocaaSources, inputAction, inputUriScheme, Math.max(1, columns),
                animations, advancedEffects, shamsi, moduleCards, reducedMotion, bootToLiveTv, openOnStartChoice, showNetworkPill,
                wallpaperTrueColor, vpn, homeSettings, showStats, library, librarySelection, libraryOkOpens, background,
                Math.max(0, Math.min(100, skyIntensity)), settingsKeycodes, settingsKeyPanel, wallpaperEnabled,
                wallpaper, wallpapers, rotationMinutes, wallpaperDim, wallpaperOrder, festival, inputKeycodes, appKeys,
                inputSources, appButtonScancode, stockHomeRedirect,
                json == null ? Collections.emptyList() : raceCalendar(json), Math.max(0, idleClockMinutes), keyFilter,
                wallpaperCaptions, handleViewInputs, tileMenu, wallpaperMoods, gamepadPassthrough, consumeVolumeKeys, powerOnHome,
                clockWallpaper, Math.max(0, Math.min(90, clockWallpaperDim)), clockGlow, onlineArtwork, senderlogo,
                HomeRows.fromUser(HomeRows.defaults(homeRows), user.optJSONObject(UserSettings.CONFIG)),
                HomeRows.defaults(homeRows), values);
    }

    /**
     * {@code "race_calendar": [{"round": 18, "name": "United States Grand Prix", "place": "Austin",
     * "sessions": [{"name": "FP1", "start": "2026-10-23T17:30:00Z"}, ...]}, ...]}. A race or session that does
     * not parse is left out on its own; the rest of the calendar still counts.
     */
    private static List<RaceWeekend.Race> raceCalendar(JSONObject json) {
        List<RaceWeekend.Race> races = new ArrayList<>();
        JSONArray list = json.optJSONArray("race_calendar");
        if (list == null) return races;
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
                    if (!name.isEmpty()) parsed.add(new RaceWeekend.Session(name, java.time.Instant.parse(s.optString("start", ""))));
                } catch (java.time.format.DateTimeParseException ignored) {
                    // a session without a readable start time cannot be counted down
                }
            }
            if (!parsed.isEmpty()) races.add(new RaceWeekend.Race(r.optInt("round", 0),
                    r.optString("name", "Grand Prix").trim(), r.optString("place", "").trim(), parsed));
        }
        return races;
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
            if (!"absent".equals(token)) editor.remove("columns").remove("animations")
                    .remove("advanced_effects").remove(ROWS_BELOW_DOCK_KEY).remove(WALLPAPER_CHOICE_KEY)
                    .remove(DOCK_OPACITY_KEY);
            editor.putString(THEME_SIGNATURE_KEY, signature).commit();
        } else if (!seen.equals(signature)) {
            choices.edit().remove("columns").remove("animations").remove("advanced_effects")
                    .remove(ROWS_BELOW_DOCK_KEY).remove(WALLPAPER_CHOICE_KEY).remove(DOCK_OPACITY_KEY)
                    .putString(THEME_SIGNATURE_KEY, signature).commit();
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

    /** wallpaper_moods as JSON text (config.xml); empty or unreadable is no groups. */
    private static Map<String, Set<String>> moods(String text) {
        if (text.trim().isEmpty()) return Collections.emptyMap();
        try {
            return moods(new JSONObject(text));
        } catch (JSONException e) {
            return Collections.emptyMap();
        }
    }

    /** {"night": ["03-moon-lake.jpg", ...], ...}: each mood's picture names; other keys and names are left out. */
    private static Map<String, Set<String>> moods(JSONObject o) {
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

    private static List<String> xmlStrings(JSONObject xml, String key) {
        List<String> out = new ArrayList<>();
        JSONArray a = xml.optJSONArray(key);
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    private static int[] xmlInts(JSONObject xml, String key) {
        JSONArray a = xml.optJSONArray(key);
        int[] out = new int[a == null ? 0 : a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.optInt(i);
        return out;
    }

    private static String string(JSONObject o, String key, String fallback) {
        Object v = o.opt(key);
        return v instanceof String ? ((String) v).trim() : fallback;
    }

    private static boolean bool(JSONObject o, String key, boolean fallback) {
        Object v = o.opt(key);
        return v instanceof Boolean ? (Boolean) v : fallback;
    }

    private static int integer(JSONObject o, String key, int fallback, int min, int max) {
        Object v = o.opt(key);
        if (!(v instanceof Number)) return fallback;
        int i = ((Number) v).intValue();
        return i < min || i > max ? fallback : i;
    }

    private static int color(JSONObject o, String key, int fallback) {
        Integer c = ConfigKeys.color(o.opt(key));
        return c == null ? fallback : c;
    }

    /** Positive keycodes only (vendor remotes use codes in the thousands); a list with anything else in it is ignored as a whole. */
    private static int[] intArray(JSONObject o, String key, int[] fallback) {
        Object v = o.opt(key);
        if (!(v instanceof JSONArray)) return fallback;
        JSONArray a = (JSONArray) v;
        int[] out = new int[a.length()];
        for (int i = 0; i < a.length(); i++) {
            Object item = a.opt(i);
            if (!(item instanceof Number)) return fallback;
            out[i] = ((Number) item).intValue();
            if (out[i] < 1) return fallback;
        }
        return out;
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

    private static List<String> stringList(JSONObject o, String key, List<String> fallback) {
        Object v = o.opt(key);
        if (!(v instanceof JSONArray)) return fallback;
        JSONArray a = (JSONArray) v;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Object item = a.opt(i);
            if (item instanceof String && !((String) item).trim().isEmpty()) out.add(((String) item).trim());
        }
        return out;
    }
}
