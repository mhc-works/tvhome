package com.mhc_works.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.IOException;
import java.text.Collator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Google TV style home: a header with the Home, Apps and TV tabs; on Home a hero for the focused card over its
 * full-bleed backdrop, then strips of cards (continue watching, recent apps); every app on
 * the other tabs. All D-pad moves between cards are decided here, with HomeNav.
 */
public class MainActivity extends Activity implements CardRow.Listener {

    private static final int LAUNCHER_SETTINGS_REQUEST = 42;
    private static final int LISTINGS_REQUEST = 43;
    /** Launcher state that is not a setting: whether the Watch Next permission was asked for already. */
    static final String STATE_NAME = "home_state";
    private static final String LISTINGS_ASKED = "listings_asked";
    /** The Zugriffshinweise the viewer answered with "Nicht mehr fragen", by Access name; kept across restarts. */
    private static final String HINTS_DISMISSED = "hints_dismissed";
    /** Other apps edit Watch Next in bursts; one reload after they settle. */
    private static final long WATCH_NEXT_SETTLE_MS = 1500;
    /** Sent by QuickSettingsActivity: open Launcher settings from here so Home rebuilds when they close. */
    static final String ACTION_LAUNCHER_SETTINGS = "com.mhc_works.tvhome.action.LAUNCHER_SETTINGS";
    /** Home on its Apps tab, for the remote's app-list button (app_keys target "apps"). */
    static final String ACTION_SHOW_APPS = "com.mhc_works.tvhome.action.SHOW_APPS";
    /** The system input switcher, forwarded here by InputsRequestActivity while handle_view_inputs is on. */
    static final String ACTION_VIEW_INPUTS = "com.android.tv.action.VIEW_INPUTS";
    private static final long MINUTE_MS = 60_000L;
    /**
     * 2025-01-01. TVs without a clock battery boot at the epoch (08:00 in China) and keep it until network
     * time arrives; the clock and date stay hidden before then.
     */
    private static final long TIME_VALID_AFTER_MS = 1_735_689_600_000L;
    private static final long STATS_MS = 10_000L;
    /**
     * Home strips, top to bottom; a fixed order so the screen stays predictable. Index 0 is a placeholder (the
     * old player strip's slot): the per-row arrays (section/row/title ids, adapters, lengths) are all indexed by
     * these ids, and renumbering them gains nothing but risk, so the slot stays and holds null.
     */
    static final int ROW_UNUSED = 0, ROW_WATCHING = 1, ROW_RECENT = 2, ROW_RECOMMENDED = 3, ROW_WATCHLIST = 4,
            ROW_TV = 5, ROWS = 6;
    /** Each Home row with its section and list view, so a row is wired by id and never by position. */
    private static final int[][] ROW_VIEWS = {
            {ROW_WATCHING, R.id.sectionWatching, R.id.rowWatching},
            {ROW_RECENT, R.id.sectionRecent, R.id.rowRecent},
            {ROW_RECOMMENDED, R.id.sectionRecommended, R.id.rowRecommended},
            {ROW_WATCHLIST, R.id.sectionWatchlist, R.id.rowWatchlist},
            {ROW_TV, R.id.sectionTv, R.id.rowTv}};
    /** The tab grids and the TV tab's inputs strip, as row ids for CardRow. */
    static final int APPS_GRID = 100, TV_INPUTS = 102, TV_CHANNELS = 103;
    private static final int TAB_HOME = 0, TAB_APPS = 1, TAB_TV = 2;
    private static final float TV_WIDTH_DP = 200f;
    /** Guide reads are one query per channel: enough for a screenful and a scroll, not a whole cable lineup. */
    private static final int GUIDE_CHANNELS = 60;
    private static final float RECENT_WIDTH_DP = 130f, WATCH_WIDTH_DP = 240f;
    private static final int STRIP_LIMIT = HomeData.ROW_LIMIT;
    private static final int STRIP_POOL = 12;
    /** HDMI inputs register a few seconds after Home first shows. */
    /** Left and Right across the tabs show each at once; the content follows when the focus rests. */
    private static final long TAB_SETTLE_MS = 150;
    private String liveTvPkg;
    /** Between onStart and onStop: Home is on screen or about to be. */
    private boolean started;
    /** Stopped and not resumed since: an intent delivered now arrives after onStart, so `started` cannot tell. */
    private boolean leftFront;
    /** Launcher settings' change count this Home was built with (see onResume). */
    private long settingsRevision;
    /** Idle time on Home before ClockActivity; 0 is off (config.xml, home_idle_clock_minutes). */
    private long idleClockMs;
    private final Runnable showIdleClock = () -> startActivity(new Intent(this, ClockActivity.class));
    private String liveTvAction;
    private String liveTvInputId;
    /** The app library is on (config.xml, app_library): only then can the tile menu take an app off Home. */
    private boolean appLibraryEnabled;
    /** The same opt-in menu is available from either hold-OK or the remote's Menu key. */
    private boolean tileMenuEnabled;
    private String inputAction;
    private String inputUriScheme;
    private String sourcePanelService;
    private String sourcePanelAction;
    private String sourcePanelExtra;
    private boolean coocaaSources;

    private Config cfg;
    private FrameLayout root;
    private WallpaperPlayer wallpaperPlayer;
    private boolean animations;
    private boolean reducedMotion;
    private int columns;
    private TextView tabHome;
    private TextView tabApps;
    private TextView tabTv;
    private View btnInputs;
    private TextView btnWifi;
    /** The header buttons have been filled in once; later resumes refresh them after the first frame. */
    private boolean pillsShown;
    private View btnSettings;
    private NotificationBell notificationBell;
    /** What the network button shows; the name is drawn only while it is focused. */
    private Netzwerkstatus netStatus;
    private boolean vpnDown;
    private String wifiText = "";
    private TextView shamsiDate;
    private View clockBlock;
    private TextView stats;
    /** config.xml show_stats, overridable by a theme. Off: the line is gone and nothing is read. */
    private boolean showStats;
    private boolean shamsi;
    /** Optional time-of-day backdrop (config.xml, sky_intensity); 0 keeps it hidden. */
    private SkyView sky;
    private String vpnApp;
    private float density;

    private RowsScrollView homeRows;
    /** The strips' column, and the first strip shown in it: the ones above the focused strip fold away. */
    private ViewGroup rowsList;
    private int foldedAbove;
    /** The row ids top to bottom as Home shows them (the Reihenfolge); a row switched off keeps its place, empty. */
    private int[] screenOrder = {ROW_WATCHING, ROW_RECENT, ROW_RECOMMENDED, ROW_WATCHLIST, ROW_TV};
    private RecyclerView appsGrid;
    private View tvTab;
    private RecyclerView tvInputsList;
    private RecyclerView tvChannelsGrid;
    private TvCards.Adapter tvAdapter;
    private TvCards.Adapter tvInputsAdapter;
    private TvCards.Adapter tvChannelsAdapter;
    private int tvColumns;
    private List<TvCards.Tile> allTv = Collections.emptyList();
    private final View[] sections = new View[ROWS];
    private final RecyclerView[] rows = new RecyclerView[ROWS];
    private final int[] rowLengths = new int[ROWS];
    private AppAdapter recentAdapter;
    private HomeCards.WatchAdapter watchAdapter;
    /** The Merkliste: gemerkt titles, newest first. */
    private HomeCards.WatchAdapter watchlistAdapter;
    /** Empfehlungen: Weiterschauen cards without progress. */
    private HomeCards.WatchAdapter recommendedAdapter;
    private HomeCards.SeeAllAdapter seeAllApps;
    private AppAdapter appsAdapter;
    private ImageCache images;
    private TvLogos tvLogos;
    private RecyclerView.RecycledViewPool pool;
    /** Apps, strips and banners load here, one job at a time, and post their results to the main thread. */
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    /** The last app list, for strip-only reloads; written on the loader thread. */
    private volatile List<AppAdapter.Entry> loadedApps = Collections.emptyList();
    /** The strips' cards before hiding, newest first, so a hide or show applies without a reload. */
    private List<AppAdapter.Entry> allRecent = Collections.emptyList();
    private List<HomeCards.Watch> allWatching = Collections.emptyList();
    private List<HomeCards.Watch> allRecommended = Collections.emptyList();
    private List<HomeCards.Watch> allWatchlist = Collections.emptyList();
    /** The last snapshot written or shown, so an unchanged load costs no write; the loader thread's. */
    private volatile String savedSnapshot;
    /** A live load has been shown, so a late snapshot must not replace it. */
    private boolean liveShown;
    /** The screen came on since Home was last in front: start again from the top. */
    private boolean wakeToTop;
    /** Items hidden from the Home strips (HiddenItems keys). */
    private Set<String> hidden = new HashSet<>();
    private boolean resumed;
    private Runnable stopWatchNext;
    private final Runnable watchNextChanged = () -> reload(false);
    private int pendingTab = -1;
    private final Runnable tabSettled = () -> showTab(pendingTab);

    private Hero hero;
    /** Raumlicht under the Apps and TV tabs: the focused tile's colours light the room. */
    private Ambient ambient;
    private int heroRow = -1, heroPosition;

    // Static so they survive the activity being destroyed while another app is open (low-memory TVs,
    // or Developer options → "Don't keep activities"); they only reset when the process dies.
    private static int tab = TAB_HOME;
    private static int rememberedRow = ROW_WATCHING;
    /** The remembered row was the top row with cards when it took focus and when Home was left. */
    private static boolean leftAtTop;
    private static final int[] rememberedColumns = new int[ROWS];
    private static int rememberedTile;
    private static int rememberedInput;
    private static int rememberedChannel;
    /** Put focus back on the remembered card once the data arrives, unless the remote was used meanwhile. */
    private boolean restoreFocusPending;
    private boolean keyedSinceResume;

    /** Module cards (res/values/config.xml, module_cards): discovered on resume, shown only after the owner's Show. */
    private boolean moduleCards;
    /** config settings_key_keycodes / settings_key_panel, so the Settings button works on Home without HomeKeyService. */
    private int[] settingsKeycodes = new int[0];
    private int[] settingsScancodes = new int[0];
    private boolean settingsKeyPanel;
    /** Festive skin from the theme (see Festival); applied while it is active today. */
    private Festival festival = Festival.NONE;
    private boolean festive;
    /** boot_to_live_tv: open the Live TV app on the first Home of each boot. */
    private boolean bootToLiveTv;
    private DiyaDrawable diya;
    /** The day the petal shower last played, so it greets the first Home of each day only. */
    private static LocalDate lastPetalShower;
    /** hidden_apps as the grid sees them (config.xml or a theme's config.json): a hidden app gets no card either. */
    private Set<String> hiddenApps = Collections.emptySet();
    private List<Cards.Card> cards = Collections.emptyList();
    /** The apps have been loaded since the last resume; the card prompt waits for this. */
    private boolean tilesReady;
    private Dialog cardPrompt;
    /** onResume asks for the start check; it runs once Home has window focus, never in the background. */
    private boolean startCheckPending;
    private Dialog startHint;
    /** The viewer left OnlineConsent with Back in this process, recreate() included: nothing is answered, and it asks
     *  again on the next start only. A dialog lost with its activity was not left, so it is asked again. */
    private static boolean onlineAsked;
    /** Zugriffshinweise shown in this process, whatever the answer: one per return to Home, each once per start
     *  until its access shows as granted. */
    private static final Set<Zugriffshinweis.Access> hintsShown = EnumSet.noneOf(Zugriffshinweis.Access.class);
    /** Set when a decision could not be saved: no more prompts until the next resume, instead of asking in a loop. */
    private boolean promptsPaused;
    /** Reload on resume: Home was fully hidden by an app, or Home was pressed. Not after a side panel such as Wi-Fi settings. */
    private boolean rebuildOnResume = true;
    /** Set by the Home key: the next focusContent() puts focus on the first Weiterschauen tile (or the topmost row). */
    private boolean homeKeyFocusPending;
    /** ACTION_SHOW_APPS arrived: the next onResume ends on the Apps tab. */
    private boolean showAppsOnResume;
    /** The Inputs, Settings or card dropdown while one is open, so onPause can close it. */
    private PopupWindow openPopup;
    private AppLibraryDialog appLibrary;

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Refreshes the network button when the connection changes: at boot Wi-Fi often connects after Home is shown. */
    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }

        @Override
        public void onLost(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }
    };
    /** Shows the Inputs button once the TV registers an input: at boot HDMI inputs can appear after Home is shown. */
    private final TvInputManager.TvInputCallback inputCallback = new TvInputManager.TvInputCallback() {
        @Override
        public void onInputAdded(String inputId) {
            updateInputsButton();
        }

        @Override
        public void onInputRemoved(String inputId) {
            updateInputsButton();
        }
    };
    /** Listens for any VPN coming up or going down, even one this app's traffic is excluded from. */
    private final ConnectivityManager.NetworkCallback vpnCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }

        @Override
        public void onLost(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }
    };
    private final HomeEvents.Listener events = new HomeEvents.Listener() {
        @Override
        public void onWake() {
            wake();
        }

        @Override
        public void onPackagesChanged() {
            if (!resumed) {
                rebuildOnResume = true;
                return;
            }
            reload(true);
            if (appLibrary != null) appLibrary.refresh();
        }
    };
    // Right after boot the clock is often wrong until network time arrives; don't wait a minute to catch up.
    private final IntentFilter timeFilter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClockVisibility();
        }
    };
    private final Runnable minuteTick = new Runnable() {
        @Override
        public void run() {
            updateDate();
            updateWifiLabel();
            sky.update();
            wallpaperPlayer.update();
            handler.postDelayed(this, MINUTE_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // The root paints the background; the window's own black under it would be one more full-screen fill.
        getWindow().setBackgroundDrawable(null);
        density = getResources().getDisplayMetrics().density;
        // config.xml, overlaid by config.json from a pushed theme (see Config and tools/theme.sh).
        cfg = Config.load(this);
        settingsRevision = settingsRevision();
        applyViewInputsHandler(cfg.get(ConfigKeys.HANDLE_VIEW_INPUTS));
        settingsKeycodes = cfg.get(ConfigKeys.SETTINGS_KEY_KEYCODES);
        settingsScancodes = cfg.get(ConfigKeys.SETTINGS_KEY_SCANCODES);
        settingsKeyPanel = cfg.get(ConfigKeys.SETTINGS_KEY_PANEL);
        columns = cfg.get(ConfigKeys.COLUMNS);
        animations = cfg.get(ConfigKeys.ANIMATIONS);
        reducedMotion = cfg.get(ConfigKeys.REDUCED_MOTION);
        festival = cfg.festival;
        festive = festival.active(LocalDate.now());
        liveTvPkg = cfg.get(ConfigKeys.LIVE_TV_PACKAGE);
        idleClockMs = cfg.get(ConfigKeys.HOME_IDLE_CLOCK_MINUTES) * MINUTE_MS;
        bootToLiveTv = cfg.get(ConfigKeys.BOOT_TO_LIVE_TV);
        liveTvAction = cfg.get(ConfigKeys.LIVE_TV_ACTION);
        liveTvInputId = cfg.get(ConfigKeys.LIVE_TV_INPUT_ID);
        appLibraryEnabled = cfg.get(ConfigKeys.APP_LIBRARY);
        tileMenuEnabled = cfg.get(ConfigKeys.TILE_MENU);
        inputAction = cfg.get(ConfigKeys.INPUT_ACTION);
        inputUriScheme = cfg.get(ConfigKeys.INPUT_URI_SCHEME);
        sourcePanelService = cfg.get(ConfigKeys.SOURCE_PANEL_SERVICE);
        sourcePanelAction = cfg.get(ConfigKeys.SOURCE_PANEL_ACTION);
        sourcePanelExtra = cfg.get(ConfigKeys.SOURCE_PANEL_EXTRA);
        coocaaSources = cfg.get(ConfigKeys.COOCAA_SOURCES);

        root = findViewById(R.id.root);
        root.setBackgroundColor(cfg.get(ConfigKeys.BACKGROUND_COLOR));
        wallpaperPlayer = new WallpaperPlayer(this, root, cfg);
        sky = findViewById(R.id.sky);
        sky.setIntensity(cfg.get(ConfigKeys.SKY_INTENSITY));
        btnWifi = findViewById(R.id.btnWifi);
        shamsiDate = findViewById(R.id.shamsiDate);
        clockBlock = findViewById(R.id.clockBlock);
        stats = findViewById(R.id.stats);
        showStats = cfg.get(ConfigKeys.SHOW_STATS);
        shamsi = cfg.get(ConfigKeys.SHAMSI_DATE);
        if (shamsi) shamsiDate.setVisibility(View.VISIBLE);
        vpnApp = cfg.get(ConfigKeys.VPN_APP);
        moduleCards = cfg.get(ConfigKeys.MODULE_CARDS);
        hiddenApps = new HashSet<>(cfg.hiddenPackages);
        hidden = HiddenItems.keys(this);
        images = new ImageCache(this);
        tvLogos = new TvLogos(this, cfg, station -> {
            tvAdapter.logoArrived(station);
            tvChannelsAdapter.logoArrived(station);
        });

        hero = new Hero(this, root, images, cfg, () -> {
            if (heroRow >= 0) prefetchAround(heroRow, heroPosition);
        });
        ambient = new Ambient(findViewById(R.id.ambient), findViewById(R.id.ambientA), findViewById(R.id.ambientB),
                animations);
        setUpRows();
        setUpGrids();
        setUpHeader();

        timeFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        HomeEvents.setListener(events);
        showSnapshot();

        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim != null) tim.registerCallback(inputCallback, handler);
        if (cm != null) {
            cm.registerDefaultNetworkCallback(networkCallback);
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build(), vpnCallback);
        }
        // Focus moving to the header puts the hero back on the most recent item.
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (newFocus != null && tab == TAB_HOME && !isInContent(newFocus)) {
                heroRow = -1;
                hero.schedule(defaultHero());
            }
        });
        showTab(tab);
        // Not after recreate(): the launch intent survives it and would open the settings again.
        if (savedInstanceState == null && !openLauncherSettingsIfAsked(getIntent()) && !openInputsIfAsked(getIntent())) {
            showAppsIfAsked(getIntent());
        }
    }

    /**
     * handle_view_inputs: switch InputsRequestActivity, the VIEW_INPUTS handler, on or off. It is disabled in the
     * manifest, so a TV with its own input picker never sees it; only the sets that need it turn it on. Written
     * only when the state differs, so an ordinary start does not touch the package manager.
     */
    private void applyViewInputsHandler(boolean on) {
        ComponentName handler = new ComponentName(this, InputsRequestActivity.class);
        PackageManager pm = getPackageManager();
        int want = on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
        if (pm.getComponentEnabledSetting(handler) != want) {
            pm.setComponentEnabledSetting(handler, want, PackageManager.DONT_KILL_APP);
        }
    }

    /**
     * VIEW_INPUTS, forwarded by InputsRequestActivity while handle_view_inputs is on: open the Inputs menu once
     * the pill is on screen. The intent is replaced so a later recreate() does not
     * open it again. Nothing to do when the TV has no inputs to list (the pill is hidden then).
     */
    private boolean openInputsIfAsked(Intent intent) {
        if (intent == null || !ACTION_VIEW_INPUTS.equals(intent.getAction())) return false;
        setIntent(new Intent(Intent.ACTION_MAIN));
        View anchor = btnInputs;
        if (anchor.getVisibility() != View.VISIBLE) return true;
        if (anchor.isLaidOut()) {
            anchor.requestFocus();
            showInputs();
            return true;
        }
        // Cold start: the popup anchors to the pill, so wait for the first layout.
        anchor.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                anchor.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                anchor.post(() -> {
                    if (isFinishing() || anchor.getVisibility() != View.VISIBLE) return;
                    anchor.requestFocus();
                    showInputs();
                });
            }
        });
        return true;
    }

    private void setUpRows() {
        homeRows = findViewById(R.id.homeRows);
        rowsList = findViewById(R.id.rowsList);
        // Index 0 is unused (it was the Now playing card, no longer on Home) and has no view.
        // Set by row id, not by position, so the screen order lives only in the ROW_ constants and the layout.
        int[] sectionIds = new int[ROWS], rowIds = new int[ROWS];
        for (int[] v : ROW_VIEWS) {
            sectionIds[v[0]] = v[1];
            rowIds[v[0]] = v[2];
        }
        recentAdapter = new AppAdapter(this, ROW_RECENT, this, Math.round(RECENT_WIDTH_DP * density), false, cfg);
        watchAdapter = new HomeCards.WatchAdapter(ROW_WATCHING, this, images, this::openWatch, cfg);
        watchlistAdapter = new HomeCards.WatchAdapter(ROW_WATCHLIST, this, images, this::openWatch, cfg);
        recommendedAdapter = new HomeCards.WatchAdapter(ROW_RECOMMENDED, this, images, this::openWatch, cfg);
        tvAdapter = new TvCards.Adapter(ROW_TV, this, this::openTv, false, R.layout.item_tv, cfg, images, tvLogos);
        int recentWidth = Math.round(RECENT_WIDTH_DP * density);
        seeAllApps = new HomeCards.SeeAllAdapter(ROW_RECENT, this, this::seeAll, recentWidth,
                Math.round(recentWidth * 9f / 16f), R.layout.item_see_all, cfg);
        // Card view types as they are, so the shared pool keeps telling the kinds apart.
        ConcatAdapter.Config concat = new ConcatAdapter.Config.Builder().setIsolateViewTypes(false)
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS).build();
        // Set by row id, not by position, so the screen order lives only in the ROW_ constants and the layout.
        RecyclerView.Adapter<?>[] adapters = new RecyclerView.Adapter<?>[ROWS];
        adapters[ROW_WATCHING] = watchAdapter;
        adapters[ROW_RECENT] = new ConcatAdapter(concat, recentAdapter, seeAllApps);
        adapters[ROW_RECOMMENDED] = recommendedAdapter;
        adapters[ROW_WATCHLIST] = watchlistAdapter;
        adapters[ROW_TV] = tvAdapter;
        // One pool for the strips and the grids; each kind of card has its own view type.
        pool = new RecyclerView.RecycledViewPool();
        // The uncapped strips scroll through many cards: keep enough of each strip card to rebind instead of inflate.
        pool.setMaxRecycledViews(-R.layout.item_app, STRIP_POOL);
        for (int r = 0; r < ROWS; r++) {
            sections[r] = findViewById(sectionIds[r]);
            if (rowIds[r] == 0) continue;
            RecyclerView row = findViewById(rowIds[r]);
            LinearLayoutManager layout = stripLayout();
            layout.setInitialPrefetchItemCount(4);
            row.setLayoutManager(layout);
            row.setItemAnimator(null);
            row.setHasFixedSize(true);
            row.setRecycledViewPool(pool);
            row.setAdapter(adapters[r]);
            rows[r] = row;
        }
    }

    private void setUpGrids() {
        // The grids span the screen less their 40dp paddings; each card keeps 8dp on either side within its column.
        int inner = getResources().getDisplayMetrics().widthPixels - Math.round(80 * density);
        appsGrid = findViewById(R.id.appsGrid);
        appsGrid.setLayoutManager(gridLayout(columns));
        appsAdapter = new AppAdapter(this, APPS_GRID, this, inner / columns - Math.round(16 * density), true, cfg);
        appsGrid.setAdapter(appsAdapter);
        tvTab = findViewById(R.id.tvTab);
        tvInputsList = findViewById(R.id.tvInputs);
        tvInputsList.setLayoutManager(stripLayout());
        tvInputsAdapter = new TvCards.Adapter(TV_INPUTS, this, this::openTv, false, R.layout.item_tv_input, cfg,
                images, tvLogos);
        tvInputsList.setAdapter(tvInputsAdapter);
        tvChannelsGrid = findViewById(R.id.tvChannels);
        tvColumns = Math.max(1, inner / Math.round((TV_WIDTH_DP + 16) * density));
        tvChannelsGrid.setLayoutManager(topAlignedGridLayout(tvColumns));
        tvChannelsAdapter = new TvCards.Adapter(TV_CHANNELS, this, this::openTv, true, R.layout.item_tv, cfg,
                images, tvLogos);
        tvChannelsGrid.setAdapter(tvChannelsAdapter);
        // A Senderlogo that arrives after its tile took focus lights the room then.
        tvChannelsAdapter.onLogoShown(position -> {
            if (tab == TAB_TV && position == rememberedChannel) lightFromLogo(position);
        });
        for (RecyclerView grid : new RecyclerView[]{appsGrid, tvInputsList, tvChannelsGrid}) {
            grid.setItemAnimator(null);
            grid.setHasFixedSize(true);
            grid.setRecycledViewPool(pool);
        }
    }

    private LinearLayoutManager stripLayout() {
        return new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false);
    }

    /**
     * A grid that scrolls the focused row to its top edge, whole rows at a time, instead of just into view. One
     * smooth scroll per focus change, computed from where the row is now, so a held key glides on instead of
     * restarting from a stop.
     */
    private GridLayoutManager topAlignedGridLayout(int spans) {
        return new GridLayoutManager(this, spans) {
            private final int baseBottom = getPaddingBottom();

            /** Room under the last row so that it can reach the top too (the grid does not clip to its padding). */
            @Override
            public void onLayoutCompleted(RecyclerView.State state) {
                super.onLayoutCompleted(state);
                View first = getChildCount() > 0 ? getChildAt(0) : null;
                if (first == null || tvChannelsGrid == null) return;
                int want = Math.max(baseBottom, getHeight() - getPaddingTop() - getDecoratedMeasuredHeight(first));
                if (want != tvChannelsGrid.getPaddingBottom()) {
                    tvChannelsGrid.post(() -> tvChannelsGrid.setPadding(tvChannelsGrid.getPaddingLeft(),
                            tvChannelsGrid.getPaddingTop(), tvChannelsGrid.getPaddingRight(), want));
                }
            }

            /** A held key restarts the glide on every repeat; when it settles, finish the alignment on the focused row. */
            @Override
            public void onScrollStateChanged(int state) {
                super.onScrollStateChanged(state);
                if (state != RecyclerView.SCROLL_STATE_IDLE || tvChannelsGrid == null) return;
                View focused = tvChannelsGrid.getFocusedChild();
                if (focused == null) return;
                int dy = HomeNav.topAlignScroll(getDecoratedTop(focused), getPaddingTop());
                if (dy != 0 && tvChannelsGrid.canScrollVertically(dy > 0 ? 1 : -1)) {
                    tvChannelsGrid.post(() -> tvChannelsGrid.smoothScrollBy(0, dy,
                            new android.view.animation.DecelerateInterpolator(1.5f), 120));
                }
            }

            @Override
            public boolean requestChildRectangleOnScreen(RecyclerView parent, View child, android.graphics.Rect rect,
                                                         boolean immediate, boolean focusedChildVisible) {
                int dy = HomeNav.topAlignScroll(getDecoratedTop(child), getPaddingTop());
                if (dy == 0 || (dy > 0 && !parent.canScrollVertically(1))) return false;
                if (immediate) parent.scrollBy(0, dy);
                else parent.smoothScrollBy(0, dy, new android.view.animation.DecelerateInterpolator(1.5f), 180);
                return true;
            }
        };
    }

    private GridLayoutManager gridLayout(int spans) {
        return new GridLayoutManager(this, spans);
    }

    private void setUpHeader() {
        tabHome = findViewById(R.id.tabHome);
        tabApps = findViewById(R.id.tabApps);
        tabTv = findViewById(R.id.tabTv);
        // Streaming boxes have no inputs or tuner to show.
        if (getSystemService(TV_INPUT_SERVICE) == null) tabTv.setVisibility(View.GONE);
        tabTv.setOnClickListener(v -> showTab(TAB_TV));
        btnInputs = findViewById(R.id.btnInputs);
        btnSettings = findViewById(R.id.btnSettings);
        notificationBell = new NotificationBell(this, findViewById(R.id.btnBell));
        HeaderSearch.bind(this, findViewById(R.id.btnSearch));
        tabHome.setOnClickListener(v -> showTab(TAB_HOME));
        tabApps.setOnClickListener(v -> showTab(TAB_APPS));
        TextView[] tabs = {tabHome, tabApps, tabTv};
        for (int i = 0; i < tabs.length; i++) {
            int which = i;
            tabs[i].setOnFocusChangeListener((v, focused) -> {
                if (focused) focusTab(which);
            });
        }
        btnInputs.setOnClickListener(v -> showInputs());
        if (!cfg.get(ConfigKeys.SHOW_NETWORK_PILL)) btnWifi.setVisibility(View.GONE);
        btnWifi.setOnClickListener(v -> openNetworkPill());
        btnWifi.setOnLongClickListener(v -> {
            open(systemIntent(Settings.ACTION_WIFI_SETTINGS));
            return true;
        });
        // The gear opens the quick settings side panel, as on Google TV; hold OK keeps the menu.
        btnSettings.setOnClickListener(v -> open(new Intent(this, QuickSettingsActivity.class)));
        btnSettings.setOnLongClickListener(v -> {
            showSettingsMenu();
            return true;
        });
        View.OnKeyListener headerKeys = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (pendingTab >= 0) showTab(pendingTab);
                    focusContent();
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    moveInHeader(v, keyCode == KeyEvent.KEYCODE_DPAD_RIGHT);
                    return true;
                default:
                    return false;
            }
        };
        for (View v : headerViews()) v.setOnKeyListener(headerKeys);
        findViewById(R.id.header).addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeHeaderLabel());
        for (View v : new View[]{btnInputs, btnWifi, findViewById(R.id.btnBell), btnSettings}) {
            View.OnFocusChangeListener before = v.getOnFocusChangeListener();
            v.setOnFocusChangeListener((view, focused) -> {
                if (before != null) before.onFocusChange(view, focused);
                showHeaderLabel(view, focused);
            });
        }
        if (festive) applyFestiveSkin((TextView) btnInputs, (TextView) btnSettings);
    }

    /** The focused round icon's name below its circle (Google TV style); hidden when focus leaves. */
    private void showHeaderLabel(View icon, boolean focused) {
        TextView label = findViewById(R.id.headerLabel);
        if (!focused) {
            if (label.getTag() == icon) label.setVisibility(View.INVISIBLE);
            return;
        }
        label.setTag(icon);
        // The bell's spoken description carries the count for TalkBack; on screen the badge already shows it.
        label.setText(icon == btnWifi ? wifiLabel()
                : icon.getId() == R.id.btnBell ? getString(R.string.notifications) : icon.getContentDescription());
        placeHeaderLabel();
        label.setVisibility(View.VISIBLE);
    }

    /**
     * Centres the label under the icon it names. Also runs on every header layout: a pill that changes width moves
     * the icons beside it after focus has moved, and a label placed only on focus kept the old spot (issue 7).
     */
    private void placeHeaderLabel() {
        TextView label = findViewById(R.id.headerLabel);
        if (!(label.getTag() instanceof View)) return;
        View icon = (View) label.getTag();
        label.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int[] at = new int[2];
        icon.getLocationInWindow(at);
        int screen = findViewById(R.id.root).getWidth();
        int left = HeaderLabel.left(at[0] + icon.getWidth() / 2, label.getMeasuredWidth(), screen, (int) (24 * density));
        android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) label.getLayoutParams();
        if (lp.leftMargin == left && lp.gravity == (android.view.Gravity.TOP | android.view.Gravity.LEFT)) return;
        lp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
        lp.leftMargin = left;
        label.requestLayout();
    }

    private View[] headerViews() {
        return new View[]{tabHome, tabApps, tabTv, btnInputs, btnWifi, findViewById(R.id.btnSearch), findViewById(R.id.btnBell), btnSettings};
    }

    /** Left and Right along the header by where the buttons are on screen, so a mirrored layout needs nothing else. */
    private void moveInHeader(View from, boolean right) {
        List<View> order = new ArrayList<>();
        for (View v : headerViews()) {
            if (v.getVisibility() == View.VISIBLE) order.add(v);
        }
        int[] at = new int[2];
        Map<View, Integer> x = new HashMap<>();
        for (View v : order) {
            v.getLocationOnScreen(at);
            x.put(v, at[0]);
        }
        Collections.sort(order, (a, b) -> Integer.compare(x.get(a), x.get(b)));
        int i = order.indexOf(from);
        int next = HomeNav.nextColumn(i, order.size(), right);
        if (i >= 0 && next != i) {
            order.get(next).requestFocus();
            from.playSoundEffect(right ? SoundEffectConstants.NAVIGATION_RIGHT : SoundEffectConstants.NAVIGATION_LEFT);
        }
    }

    private boolean openLauncherSettingsIfAsked(Intent intent) {
        if (intent == null || !ACTION_LAUNCHER_SETTINGS.equals(intent.getAction())) return false;
        setIntent(new Intent(Intent.ACTION_MAIN));
        startActivityForResult(SettingsActivity.intent(this, SettingsActivity.HUB), LAUNCHER_SETTINGS_REQUEST);
        return true;
    }

    /**
     * The Home key reached the home screen: singleTask delivers it here, then onResume runs. In front already
     * (not stopped since it was resumed), it goes back to the Home tab with the first card focused, like the stock launcher. From an app,
     * or from the key helper in the background, the activity is stopped and it returns to the Merkposition.
     * Back from an app never comes this way and returns there too (https://github.com/Gathin23/cleanyourtv/issues/118).
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (openLauncherSettingsIfAsked(intent)) return;
        if (openInputsIfAsked(intent)) return;
        if (showAppsIfAsked(intent)) return;
        if (intent == null || !intent.hasCategory(Intent.CATEGORY_HOME)) return;
        if (HomeReturn.decide(!leftFront, false, screenLengths(), 0, screenPos(rememberedRow), 0).start) {
            goHomeTop();
        } else {
            homeKeyFocusPending = false;
        }
    }

    private boolean showAppsIfAsked(Intent intent) {
        if (intent == null || !ACTION_SHOW_APPS.equals(intent.getAction())) return false;
        setIntent(new Intent(Intent.ACTION_MAIN));
        if (openPopup != null) openPopup.dismiss();
        // Applied at the end of onResume: the rebuild there restores focus to Home's rows otherwise.
        showAppsOnResume = true;
        return true;
    }

    /** First tab, first card of the first strip, strips scrolled to their start. */
    private void goHomeTop() {
        resetHomeToTop();
        homeKeyFocusPending = true;
        showTab(TAB_HOME);
        rebuildOnResume = true;
    }

    /** Strips scrolled to their start and the remembered card back to the first; no Home-key focus rule. */
    private void resetHomeToTop() {
        rememberedRow = screenOrder[0];
        fold(screenOrder[0]);
        Arrays.fill(rememberedColumns, 0);
        for (RecyclerView row : rows) if (row != null) row.scrollToPosition(0);
        homeRows.scrollTo(0, 0);
    }

    /** The TV woke from standby: Home starts over, with fresh rows. */
    private void wake() {
        wakeToTop = true;
        if (!resumed || openPopup != null || cardPrompt != null) return;
        wakeToTop = false;
        // Only the Home key puts focus on the first card; a wake lands as before.
        resetHomeToTop();
        showTab(TAB_HOME);
        rebuildOnResume = true;
        keyedSinceResume = false;
        rebuildHome();
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(timeReceiver, timeFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(timeReceiver, timeFilter);
        }
        updateClockVisibility();
        stopWatchNext = WatchNext.observe(this, () -> {
            handler.removeCallbacks(watchNextChanged);
            handler.postDelayed(watchNextChanged, WATCH_NEXT_SETTLE_MS);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // A festival that started or ended while Home was in the background: rebuild with or without it.
        if (festive != festival.active(LocalDate.now())) {
            recreate();
            return;
        }
        // Something changed in Launcher settings: rebuild with it, however the settings were left. Only Back
        // delivered their RESULT_OK; Home (the remote's button) clears them off this task and the result comes
        // back cancelled, so a new wallpaper or layout waited for the next process start.
        if (Config.settingsChanged(settingsRevision, settingsRevision())) {
            recreate();
            return;
        }
        restartIdleClock();
        promptsPaused = false;
        keyedSinceResume = false;
        resumed = true;
        leftFront = false;
        notificationBell.start();
        startCheckPending = true;
        // Home pressed on Home resumes without a focus change (singleTask): check then too; otherwise on focus.
        handler.post(this::showStartHint);
        if (wakeToTop) {
            wakeToTop = false;
            resetHomeToTop();
            showTab(TAB_HOME);
            rebuildOnResume = true;
        }
        if (rebuildOnResume) rebuildHome();
        if (showAppsOnResume) {
            showAppsOnResume = false;
            restoreFocusPending = false;
            showTab(TAB_APPS);
            // Focus on the Apps tab first: the grid may still be reloading, and focus falling back to the header
            // would land on the Home tab and switch back. Into the grid once it has tiles.
            tabApps.requestFocus();
            appsGrid.postDelayed(() -> {
                if (tab == TAB_APPS && appsAdapter.getItemCount() > 0) focusContent();
            }, 500);
            return;
        }
        if (openAfterBoot()) return;
        updateDate();
        // Callbacks keep the network and Inputs buttons current in the background; this refresh only catches anything
        // missed, and its binder calls would hold up the first frame back on Home, so later resumes run it after that frame.
        if (pillsShown) {
            refreshPillsAfterNextDraw();
        } else {
            updateWifiLabel();
            updateInputsButton();
            pillsShown = true;
        }
        if (showStats) startStats();
        sky.update();
        wallpaperPlayer.start();
        handler.postDelayed(minuteTick, MINUTE_MS);
        if (festive && diya != null) {
            diya.start();
            LocalDate today = LocalDate.now();
            if (!reducedMotion && !today.equals(lastPetalShower)) {
                lastPetalShower = today;
                handler.postDelayed(this::playPetalShower, 450);
            }
        }
    }

    private void rebuildHome() {
        rebuildOnResume = false;
        AppChoices.applyPresets(this);
        hidden = HiddenItems.keys(this);
        tilesReady = false;
        restoreFocusPending = true;
        reload(true);
    }

    /** Launcher settings' change count (Config.SETTINGS_REVISION_KEY); onResume rebuilds Home when it moved. */
    private long settingsRevision() {
        return getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getLong(Config.SETTINGS_REVISION_KEY, 0);
    }

    // ---- data ------------------------------------------------------------------------------------

    /**
     * Loads the strips (and with {@code apps} the app list and module cards) on the loader thread, then shows them.
     * Every step into the card code runs under CardFeature: if it fails, the tiles are the ordinary ones and cards
     * stay off for this process.
     */
    private void reload(boolean apps) {
        final List<Cards.Card> none = Collections.emptyList();
        final List<Cards.Card> shown;
        if (apps) {
            List<ResolveInfo> leanback = getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0);
            cards = moduleCards ? CardFeature.run(() -> Cards.discover(this, hiddenApps,
                    () -> Cards.load(Cards.storeFile(this)), leanback), none) : none;
            shown = cards.isEmpty() ? none : CardFeature.run(() -> Cards.shown(cards), none);
        } else {
            shown = null;
        }
        Context app = getApplicationContext();
        Config config = cfg;
        loader.execute(() -> {
            List<AppAdapter.Entry> entries = apps ? AppAdapter.load(app, config, shown) : loadedApps;
            loadedApps = entries;
            HomeData.Rows data = HomeData.load(app, config);
            Map<String, AppAdapter.Entry> byPkg = new HashMap<>();
            for (AppAdapter.Entry e : entries) if (!byPkg.containsKey(e.pkg)) byPkg.put(e.pkg, e);
            List<AppAdapter.Entry> recent = new ArrayList<>();
            List<String> everyApp = new ArrayList<>();
            for (AppAdapter.Entry e : entries) everyApp.add(e.pkg);
            // Until usage access has data (or is granted), the configured favourites lead.
            List<String> used = data.recent.isEmpty() ? config.get(ConfigKeys.DOCK_APPS) : data.recent;
            for (String pkg : PopularApps.strip(used, everyApp, PopularApps.excluded(app))) {
                AppAdapter.Entry e = entryFor(app, pkg, byPkg);
                if (e != null) recent.add(e);
            }
            List<HomeCards.Watch> watching = new ArrayList<>();
            for (WatchItem item : data.watching) {
                // Shows only: an app with nothing more to say is already in Recent apps.
                if (item.title == null) continue;
                AppAdapter.Entry e = entryFor(app, item.pkg, byPkg);
                if (e != null) watching.add(new HomeCards.Watch(item, e.label, e.banner, e.icon));
            }
            List<HomeCards.Watch> recommended = new ArrayList<>();
            for (Recommendations.Program p : data.recommended) {
                AppAdapter.Entry e = entryFor(app, p.pkg, byPkg);
                if (e != null) recommended.add(new HomeCards.Watch(p.card(), e.label, e.banner, e.icon));
            }
            List<HomeCards.Watch> watchlist = new ArrayList<>();
            // A row switched off costs nothing: no read of the store, no clean-up.
            if (config.rowShown(HomeRows.WATCHLIST)) Merkliste.forgetStarted(app, data.watching);
            // Not through entryFor: a title stays on the Merkliste whether or not its App is hidden from Home.
            for (Merkliste.Entry m : config.rowShown(HomeRows.WATCHLIST) ? Merkliste.list(app)
                    : Collections.<Merkliste.Entry>emptyList()) {
                AppAdapter.Entry e = byPkg.containsKey(m.pkg) ? byPkg.get(m.pkg) : AppAdapter.loadEntry(app, m.pkg);
                // Nicht verfügbar: the card stays, dimmed, even when its App is gone.
                String label = e != null ? e.label : m.appLabel != null ? m.appLabel : m.pkg;
                HomeCards.Watch card = new HomeCards.Watch(m.card(), label,
                        e != null ? e.banner : null, e != null ? e.icon : null);
                card.unavailable = Merkliste.unavailable(m, pkg -> AppEntries.launchable(app.getPackageManager(), pkg),
                        entry -> linkOpens(app, entry));
                watchlist.add(card);
            }
            TvData tv = loadTv(app);
            saveSnapshot(app, recent, watching, tv);
            handler.post(() -> {
                if (isDestroyed()) return;
                liveShown = true;
                if (apps) loadedAppsShown(entries);
                allRecent = recent;
                allWatching = watching;
                allRecommended = recommended;
                allWatchlist = watchlist;
                allTv = tv.recent;
                tvInputsAdapter.setItems(tv.inputs);
                tvChannelsAdapter.setItems(tv.channels);
                showLists();
                if (apps) {
                    tilesReady = true;
                    showCardPrompt();
                }
            });
        });
    }

    /** Writes the strips as just loaded, unless the file already holds them. Runs on the loader thread. */
    private void saveSnapshot(Context app, List<AppAdapter.Entry> recent, List<HomeCards.Watch> watching,
                              TvData tv) {
        List<String> packages = new ArrayList<>();
        for (AppAdapter.Entry e : recent) packages.add(e.pkg);
        List<WatchItem> items = new ArrayList<>();
        for (HomeCards.Watch w : watching) items.add(w.item);
        try {
            String text = new HomeSnapshot(packages, items, tv.recent).encode();
            if (text.equals(savedSnapshot)) return;
            savedSnapshot = text;
            HomeSnapshot.save(app, text);
        } catch (org.json.JSONException e) {
            Log.w("TvHome", "snapshot not saved: " + e);
        }
    }

    /** Cold start: the strips as the last load left them, until the live load replaces them. */
    private void showSnapshot() {
        Context app = getApplicationContext();
        loader.execute(() -> {
            HomeSnapshot snap = HomeSnapshot.load(app);
            if (snap == null || snap.isEmpty()) return;
            try {
                savedSnapshot = snap.encode();
            } catch (org.json.JSONException e) {
                return;
            }
            Map<String, AppAdapter.Entry> byPkg = new HashMap<>();
            List<AppAdapter.Entry> recent = new ArrayList<>();
            for (String pkg : snap.recent) {
                AppAdapter.Entry e = entryFor(app, pkg, byPkg);
                if (e != null) recent.add(e);
            }
            List<HomeCards.Watch> watching = new ArrayList<>();
            for (WatchItem item : snap.watching) {
                AppAdapter.Entry e = entryFor(app, item.pkg, byPkg);
                if (e != null) watching.add(new HomeCards.Watch(item, e.label, e.banner, e.icon));
            }
            handler.post(() -> {
                if (isDestroyed() || liveShown) return;
                allRecent = recent;
                allWatching = watching;
                allTv = snap.tv;
                showLists();
            });
        });
    }

    /** Recent TV, the inputs and the channels with now and next, for the strip and the TV tab. */
    private static final class TvData {
        final List<TvCards.Tile> recent = new ArrayList<>();
        final List<TvCards.Tile> inputs = new ArrayList<>();
        final List<TvCards.Tile> channels = new ArrayList<>();
    }

    /** Blocking: the input list, the channel table and its guide. Runs on the loader thread. */
    private TvData loadTv(Context app) {
        TvData out = new TvData();
        String current = TvInputs.current(app);
        Map<String, TvInputs.Input> inputs = new HashMap<>();
        for (TvInputs.Input input : TvInputs.list(app)) {
            inputs.put(input.id, input);
            boolean on = input.id.equals(current);
            out.inputs.add(new TvCards.Tile(input, on ? app.getString(R.string.tv_last_used) : null, on));
        }
        List<TvChannels.Channel> channels = TvChannels.list(app);
        Map<Long, TvChannels.NowNext> guide = TvChannels.guide(app,
                channels.subList(0, Math.min(GUIDE_CHANNELS, channels.size())), System.currentTimeMillis());
        Map<String, TvCards.Tile> byChannel = new HashMap<>();
        for (TvChannels.Channel c : channels) {
            TvCards.Tile tile = new TvCards.Tile(c, onNow(app, guide.get(c.id)));
            out.channels.add(tile);
            byChannel.put(String.valueOf(c.id), tile);
        }
        for (RecentTv.Entry e : RecentTv.list(app)) {
            if (RecentTv.INPUT.equals(e.kind) && inputs.containsKey(e.id)) {
                TvInputs.Input input = inputs.get(e.id);
                boolean on = e.id.equals(current);
                out.recent.add(new TvCards.Tile(input, on ? app.getString(R.string.tv_last_used) : null, on));
            } else if (RecentTv.CHANNEL.equals(e.kind) && byChannel.containsKey(e.id)) {
                out.recent.add(byChannel.get(e.id));
            }
        }
        return out;
    }

    /** "Now: title", else "Next: title", else null. */
    private static String onNow(Context app, TvChannels.NowNext nn) {
        if (nn == null) return null;
        if (nn.now != null) return app.getString(R.string.tv_now, nn.now.title);
        return nn.next != null ? app.getString(R.string.tv_next, nn.next.title) : null;
    }

    private void openTv(TvCards.Tile tile) {
        boolean opened = tile.input != null ? TvInputs.open(this, tile.input) : TvChannels.open(this, tile.channel);
        if (!opened) Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
    }

    /**
     * The start check: the first Zugriffshinweis not yet shown in this process, over Home with window focus and
     * nothing else open. The decision is {@link Zugriffshinweis}; the states come from {@link Grants}.
     */
    private void showStartHint() {
        if (!startCheckPending || !resumed || startHint != null || cardPrompt != null || openPopup != null
                || !hasWindowFocus() || isFinishing()) {
            return;
        }
        if (!onlineAsked && !OnlineConsent.answered(this)) {
            // Before the Zugriffshinweise; the check stays pending, so they follow once it is answered.
            // Agree: Home is built again, so the pictures, ratings and logos it held back are asked for now.
            Dialog shown = OnlineConsent.ask(this, this::recreate);
            shown.setOnCancelListener(d -> onlineAsked = true);
            shown.setOnDismissListener(d -> {
                if (startHint == shown) startHint = null;
            });
            startHint = shown;
            return;
        }
        startCheckPending = false;
        SharedPreferences state = getSharedPreferences(STATE_NAME, MODE_PRIVATE);
        Set<Zugriffshinweis.Access> granted = Grants.granted(this);
        Set<Zugriffshinweis.Access> dismissed = Zugriffshinweis.stillDismissed(
                accesses(state.getStringSet(HINTS_DISMISSED, Collections.emptySet())), granted);
        state.edit().putStringSet(HINTS_DISMISSED, names(dismissed)).apply();
        List<String> rowsShown = new ArrayList<>();
        for (String row : HomeRows.ALL) if (cfg.rowShown(row)) rowsShown.add(row);
        Set<Zugriffshinweis.Access> needed = Zugriffshinweis.needed(rowsShown, tabTv.getVisibility() != View.GONE,
                LiveTvBanner.ids(cfg.get(ConfigKeys.LIVE_TV_BANNER), cfg.get(ConfigKeys.LIVE_TV_PACKAGE)) != null);
        // Same rule as the saved dismissals: a hint shown in this process comes back once its access was granted.
        hintsShown.removeAll(granted);
        dismissed.addAll(hintsShown);
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(needed, granted, Grants.pages(this), dismissed,
                Grants.serviceEnabled(this, InputKeyService.class));
        if (!hints.isEmpty()) showStartHint(hints.get(0));
    }

    /** What is missing and what does not work without it; Open leads to its page, "Nicht mehr fragen" keeps it away. */
    private void showStartHint(Zugriffshinweis hint) {
        Zugriffshinweis.Access access = hint.access;
        hintsShown.add(access);
        boolean unavailable = hint.target == Zugriffshinweis.Target.UNAVAILABLE;
        String body = getString(hintBody(hint));
        if (unavailable) {
            body += "\n\n" + getString(R.string.start_hint_no_page);
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(this, R.style.SettingsDialog)
                .setTitle(hintTitle(access))
                .setMessage(body)
                .setNeutralButton(R.string.start_hint_never, (d, w) -> dismissHint(this, access));
        if (unavailable) {
            dialog.setPositiveButton(android.R.string.ok, null);
        } else {
            dialog.setPositiveButton(R.string.start_hint_open, (d, w) -> followHint(hint))
                    .setNegativeButton(R.string.start_hint_later, null);
        }
        AlertDialog shown = dialog.create();
        shown.setOnDismissListener(d -> {
            if (startHint == shown) startHint = null;
        });
        startHint = shown;
        shown.show();
        // Focus starts on Open (or OK), never on "Nicht mehr fragen": a quick OK cannot silence the hint for good.
        shown.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    /** "Nicht mehr fragen" for one access; also KeyConsent's "Decline". Ends once the access is granted. */
    static void dismissHint(Context ctx, Zugriffshinweis.Access access) {
        SharedPreferences state = ctx.getSharedPreferences(STATE_NAME, MODE_PRIVATE);
        Set<String> dismissed = new HashSet<>(state.getStringSet(HINTS_DISMISSED, Collections.emptySet()));
        dismissed.add(access.name());
        state.edit().putStringSet(HINTS_DISMISSED, dismissed).apply();
    }

    private void followHint(Zugriffshinweis hint) {
        switch (hint.target) {
            case PAGE:
                open(Grants.page(hint.access));
                break;
            case PERMISSIONS:
                openPermissions();
                break;
            case CONSENT:
                KeyConsent.open(this, this::open, KeyConsent.answerOnly(hint.access));
                break;
            case DIALOG:
                askForListings();
                break;
            default:
                break;
        }
    }

    private void openPermissions() {
        startActivityForResult(SettingsActivity.intent(this, SettingsActivity.PERMISSIONS), LAUNCHER_SETTINGS_REQUEST);
    }

    private static int hintTitle(Zugriffshinweis.Access access) {
        switch (access) {
            case HOME_CHOICE: return R.string.home_settings;
            case KEY_SERVICES:
            case BANNER: return R.string.settings_key_service;
            case NOTIFICATIONS: return R.string.settings_listener_access;
            case USAGE: return R.string.settings_usage_access;
            default: return R.string.start_hint_channels;
        }
    }

    private static int hintBody(Zugriffshinweis hint) {
        switch (hint.access) {
            // Off the TV's page, the Home choice leads to the key services, which take the Home button then.
            case HOME_CHOICE: return hint.target == Zugriffshinweis.Target.PAGE ? R.string.start_hint_home
                    : R.string.start_hint_home_none;
            case KEY_SERVICES: return R.string.start_hint_keys;
            case BANNER: return R.string.start_hint_banner;
            case NOTIFICATIONS: return R.string.start_hint_notifications;
            case USAGE: return R.string.start_hint_usage;
            default: return R.string.start_hint_channels_body;
        }
    }

    private static Set<Zugriffshinweis.Access> accesses(Set<String> names) {
        Set<Zugriffshinweis.Access> out = EnumSet.noneOf(Zugriffshinweis.Access.class);
        for (Zugriffshinweis.Access a : Zugriffshinweis.Access.values()) if (names.contains(a.name())) out.add(a);
        return out;
    }

    private static Set<String> names(Set<Zugriffshinweis.Access> accesses) {
        Set<String> out = new HashSet<>();
        for (Zugriffshinweis.Access a : accesses) out.add(a.name());
        return out;
    }

    /** The channel list's hint: the platform dialog once; Android may show none after that, so then Permissions. */
    private void askForListings() {
        SharedPreferences state = getSharedPreferences(STATE_NAME, MODE_PRIVATE);
        if (state.getBoolean(LISTINGS_ASKED, false)) {
            openPermissions();
            return;
        }
        state.edit().putBoolean(LISTINGS_ASKED, true).apply();
        requestPermissions(new String[]{WatchNext.PERMISSION}, LISTINGS_REQUEST);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == LISTINGS_REQUEST && !WatchNext.missingPermission(this)) reload(false);
    }

    private void loadedAppsShown(List<AppAdapter.Entry> entries) {
        // The Apps tab is alphabetical, as on Google TV; the other rows keep their own order.
        List<AppAdapter.Entry> sorted = new ArrayList<>(entries);
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.SECONDARY);
        Collections.sort(sorted, (a, b) -> collator.compare(String.valueOf(a.label), String.valueOf(b.label)));
        appsAdapter.setItems(sorted, e -> hidden.contains(HiddenItems.app(e.pkg)));
    }

    /** The grid's entry for a package, or a freshly loaded one for an app outside it; null for a hidden app. */
    private AppAdapter.Entry entryFor(Context app, String pkg, Map<String, AppAdapter.Entry> byPkg) {
        AppAdapter.Entry e = byPkg.get(pkg);
        if (e != null || hiddenApps.contains(pkg)) return e;
        e = AppAdapter.loadEntry(app, pkg);
        if (e != null) byPkg.put(pkg, e);
        return e;
    }

    /** Fills the strips from the last load, leaving out what the owner hid from Home. */
    private void showLists() {
        View focused = getCurrentFocus();
        boolean hadContentFocus = focused != null && isInContent(focused);
        boolean wasTop = atTop();
        List<AppAdapter.Entry> recent = HiddenItems.visible(allRecent, e -> hidden.contains(HiddenItems.app(e.pkg)),
                Integer.MAX_VALUE);
        List<HomeCards.Watch> watching = HiddenItems.visible(allWatching,
                w -> HiddenItems.watchHidden(hidden, w.item), WatchHistory.count(this));
        recentAdapter.setItems(recent, e -> false);
        seeAllApps.setShown(!recent.isEmpty());
        watchAdapter.setItems(watching);
        // The Merkliste is not filtered by Ausgeblendet: hiding in the other rows never touches it.
        watchlistAdapter.setItems(allWatchlist);
        List<HomeCards.Watch> recommended = HiddenItems.visible(allRecommended,
                w -> HiddenItems.recommendedHidden(hidden, w.item.pkg, w.item.id, w.item.title), Recommendations.LIMIT);
        recommendedAdapter.setItems(recommended);
        appsAdapter.notifyDataSetChanged();
        setScreenOrder(cfg.homeRows.order());
        // A strip switched off in Settings, Home counts as empty, so it hides and focus skips it.
        rowLengths[ROW_WATCHING] = cfg.rowShown(HomeRows.CONTINUE_WATCHING) ? watching.size() : 0;
        rowLengths[ROW_WATCHLIST] = cfg.rowShown(HomeRows.WATCHLIST) ? allWatchlist.size() : 0;
        rowLengths[ROW_RECENT] = cfg.rowShown(HomeRows.RECENT_APPS) && !recent.isEmpty() ? recent.size() + 1 : 0;
        rowLengths[ROW_RECOMMENDED] = cfg.rowShown(HomeRows.RECOMMENDATIONS) ? recommended.size() : 0;
        List<TvCards.Tile> recentTv = HiddenItems.visible(allTv, t -> hidden.contains(t.key()), STRIP_LIMIT);
        tvAdapter.setItems(recentTv);
        rowLengths[ROW_TV] = cfg.rowShown(HomeRows.RECENT_TV) ? recentTv.size() : 0;
        refreshTvTab();
        showSections();

        boolean untouched = !keyedSinceResume && openPopup == null && cardPrompt == null;
        boolean restore = restoreFocusPending && untouched;
        // A row above the focused top row got its cards only now: it would stay folded away, so the focus moves up.
        if (untouched && hadContentFocus && tab == TAB_HOME
                && HomeReturn.topMoved(wasTop, screenLengths(), screenPos(rememberedRow))) {
            leftAtTop = true;
            restore = true;
        }
        // A card that vanished in the update (the list changed under it) takes focus with it: put it back.
        if (restore || (hadContentFocus && (getCurrentFocus() == null || !getCurrentFocus().isAttachedToWindow()))) {
            restoreFocusPending = false;
            homeRows.post(this::focusContent);
        }
        View now = getCurrentFocus();
        if (now == null || !isInContent(now)) {
            heroRow = -1;
            hero.schedule(defaultHero());
        }
    }

    /** The channels title and grid only when the tuner has channels. */
    private void refreshTvTab() {
        boolean channels = tvChannelsAdapter.getItemCount() > 0;
        findViewById(R.id.titleTvChannels).setVisibility(channels ? View.VISIBLE : View.GONE);
        tvChannelsGrid.setVisibility(channels ? View.VISIBLE : View.GONE);
        findViewById(R.id.titleTvInputs).setVisibility(tvInputsAdapter.getItemCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private boolean isInContent(View v) {
        for (View p = v; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p == homeRows || p == appsGrid || p == tvTab) return true;
        }
        return false;
    }

    /** The Recent apps strip's See all card: the Apps tab, with the focus on its first card. */
    private void seeAll() {
        rememberedTile = 0;
        // Hiding Home with the focus in it drops the focus on the Home tab, whose settle timer then reopens Home.
        tabApps.requestFocus();
        showTab(TAB_APPS);
        appsGrid.scrollToPosition(0);
        focusContent();
    }

    private void openWatch(HomeCards.Watch w) {
        Intent i = WatchHistory.launchIntent(this, w.item);
        try {
            if (i == null) throw new ActivityNotFoundException();
            startActivity(i);
        } catch (Exception e) {
            // A stale deep link: the app itself still opens.
            Intent app = AppEntries.launch(getPackageManager(), w.item.pkg);
            if (app != null) open(app);
            else Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    // ---- hero and backdrop -----------------------------------------------------------------------

    /** The hero of a Merkliste or Empfehlung card; TVmaze knows series only, a film or unknown kind is left to TMDB. */
    private Hero.Item heroOfTitle(String prefix, HomeCards.Watch w) {
        Hero.Item h = new Hero.Item(prefix + w.item.pkg + '\n' + w.title, w.title, w.subtitle, w.appLabel, w.icon,
                w.item.artwork, copy(w.banner != null ? w.banner : w.icon));
        h.showTitle = w.item.title;
        h.labelledArt = ArtworkPick.labelledArt(w.item.pkg);
        h.tvmaze = w.item.kind == Recommendations.SERIES;
        h.scoreTitle = w.item.title;
        h.scoreKind = w.item.kind;
        h.scoreYear = w.item.year;
        return h;
    }

    private Hero.Item heroFor(int row, int position) {
        if (row == ROW_WATCHING && position < watchAdapter.getItemCount()) {
            HomeCards.Watch w = watchAdapter.watchAt(position);
            String when = lastWatched(w.item.lastWatched);
            String subtitle = w.item.title != null && w.subtitle != null ? w.subtitle + "  \u00B7  " + when : when;
            Hero.Item h = new Hero.Item("w" + w.item.pkg + '\n' + w.title, w.title, subtitle, w.appLabel, w.icon,
                    w.item.artwork, copy(w.banner != null ? w.banner : w.icon));
            h.showTitle = w.item.title;
            h.labelledArt = ArtworkPick.labelledArt(w.item.pkg);
            h.tvmaze = true;
            h.scoreTitle = w.item.title;
            h.scoreKind = w.item.kind;
            h.scoreYear = w.item.year;
            return h;
        }
        if (row == ROW_WATCHLIST && position < watchlistAdapter.getItemCount()) {
            return heroOfTitle("m", watchlistAdapter.watchAt(position));
        }
        if (row == ROW_RECOMMENDED && position < recommendedAdapter.getItemCount()) {
            return heroOfTitle("r", recommendedAdapter.watchAt(position));
        }
        if (row == ROW_RECENT && position < recentAdapter.getItemCount()) {
            AppAdapter.Entry e = recentAdapter.entryAt(position);
            return new Hero.Item("a" + e.pkg, e.label, null, null, e.icon, null, copy(e.banner != null ? e.banner : e.icon));
        }
        if (row == ROW_TV && position < tvAdapter.getItemCount()) {
            TvCards.Tile t = tvAdapter.tileAt(position);
            return new Hero.Item("t" + t.key(), t.title, t.subtitle, null, null, null, null);
        }
        return null;
    }

    /** "Last watched 2 hours ago"; the relative time starts in lower case after the words before it. */
    private String lastWatched(long at) {
        String relative = DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS).toString();
        if (!getString(R.string.last_watched).startsWith("%1$s") && !relative.isEmpty()) {
            relative = relative.substring(0, 1).toLowerCase(Locale.getDefault()) + relative.substring(1);
        }
        return getString(R.string.last_watched, relative);
    }

    /** The most recent Continue watching item, else the most recent app: shown while no card is focused. */
    private Hero.Item defaultHero() {
        int row = rowAt(HomeNav.restoreRow(screenLengths(), 0));
        return row == HomeNav.HEADER ? null : heroFor(row, 0);
    }

    /** A drawable of its own, so the backdrop never shares bounds or state with the card showing the same banner. */
    private static Drawable copy(Drawable d) {
        if (d == null) return null;
        Drawable.ConstantState state = d.getConstantState();
        return state != null ? state.newDrawable().mutate() : null;
    }

    /** Composes the neighbours' backdrops ahead, so moving along a strip crossfades without waiting. */
    private void prefetchAround(int row, int position) {
        for (int p : new int[]{position + 1, position - 1}) {
            if (p < 0) continue;
            Hero.Item h = heroFor(row, p);
            if (h != null) hero.prefetch(h);
        }
    }

    // ---- tabs and focus --------------------------------------------------------------------------

    /** A tab took focus: it looks selected at once, and its content shows once Left and Right stop. */
    private void focusTab(int which) {
        handler.removeCallbacks(tabSettled);
        if (which == tab) {
            pendingTab = -1;
            selectTab(which);
            return;
        }
        pendingTab = which;
        selectTab(which);
        handler.postDelayed(tabSettled, TAB_SETTLE_MS);
    }

    private void selectTab(int which) {
        tabHome.setSelected(which == TAB_HOME);
        tabApps.setSelected(which == TAB_APPS);
        tabTv.setSelected(which == TAB_TV);
    }

    private void showTab(int which) {
        handler.removeCallbacks(tabSettled);
        pendingTab = -1;
        boolean entering = which != tab;
        tab = which;
        // TalkBack does not otherwise say that the page changed.
        if (entering) selectedTab().announceForAccessibility(selectedTab().getText());
        homeRows.setVisibility(which == TAB_HOME ? View.VISIBLE : View.GONE);
        appsGrid.setVisibility(which == TAB_APPS ? View.VISIBLE : View.GONE);
        tvTab.setVisibility(which == TAB_TV ? View.VISIBLE : View.GONE);
        selectTab(which);
        if (which != TAB_HOME) hero.fade(0f);
        else hero.dim(homeRows.getScrollY() > 0);
        ambient.setOn(which != TAB_HOME);
    }

    private TextView selectedTab() {
        return tab == TAB_APPS ? tabApps : tab == TAB_TV ? tabTv : tabHome;
    }

    /** Down from the header, or back from an app: the remembered card of the open tab, or the tab when there is none. */
    private void focusContent() {
        if (tab == TAB_TV) {
            int inputs = tvInputsAdapter.getItemCount(), channels = tvChannelsAdapter.getItemCount();
            if (inputs > 0) focusIn(tvInputsList, HomeNav.column(rememberedInput, inputs));
            else if (channels > 0) focusIn(tvChannelsGrid, HomeNav.column(rememberedChannel, channels));
            else selectedTab().requestFocus();
            return;
        }
        if (tab == TAB_APPS) {
            int count = appsAdapter.getItemCount();
            if (count == 0) selectedTab().requestFocus();
            else focusIn(appsGrid, Math.max(0, Math.min(rememberedTile, count - 1)));
            return;
        }
        int row;
        if (homeKeyFocusPending) {
            homeKeyFocusPending = false;
            row = rowAt(HomeNav.homeKeyRow(screenLengths(), 0));
            Arrays.fill(rememberedColumns, 0);
        } else {
            int[] lengths = screenLengths();
            row = rowAt(HomeReturn.decide(false, false, lengths, 0, screenPos(rememberedRow), 0, leftAtTop).row);
            // The row that leads by now is entered at its first card, not where it was left some time ago.
            if (HomeReturn.topMoved(leftAtTop, lengths, screenPos(rememberedRow))) rememberedColumns[row] = 0;
        }
        if (row == HomeNav.HEADER) tabHome.requestFocus();
        else focusCard(row, HomeNav.column(rememberedColumns[row], rowLengths[row]));
    }

    /** The remembered row is the top row that has cards. */
    private boolean atTop() {
        return HomeNav.firstFrom(screenLengths(), 0) == screenPos(rememberedRow);
    }

    private void focusCard(int row, int column) {
        if (fold(row)) {
            // A strip that was folded away has no cards laid out yet: focus once it has.
            rowsList.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    rowsList.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    focusIn(rows[row], column);
                }
            });
            rowsList.requestLayout();
            return;
        }
        focusIn(rows[row], column);
    }

    /** Focuses the card at {@code position}, first bringing it on screen when it is not laid out. */
    private void focusIn(RecyclerView list, int position) {
        RecyclerView.ViewHolder vh = list.findViewHolderForAdapterPosition(position);
        if (vh != null) {
            View card = vh.itemView.findViewById(R.id.card);
            // Already focused (e.g. back from an app): no focus change fires, so place the strips by hand.
            if (card.isFocused()) onCardFocused(rowOf(list), position);
            else card.requestFocus();
            return;
        }
        list.scrollToPosition(position);
        list.post(() -> {
            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(position);
            if (h != null) h.itemView.findViewById(R.id.card).requestFocus();
        });
    }

    private int rowOf(RecyclerView list) {
        if (list == appsGrid) return APPS_GRID;
        if (list == tvInputsList) return TV_INPUTS;
        if (list == tvChannelsGrid) return TV_CHANNELS;
        for (int r = 0; r < ROWS; r++) if (rows[r] == list) return r;
        return ROW_WATCHING;
    }

    @Override
    public void onCardFocused(int row, int position) {
        if (row == APPS_GRID) {
            rememberedTile = position;
            if (position < appsAdapter.getItemCount()) {
                AppAdapter.Entry e = appsAdapter.entryAt(position);
                ambient.show(AmbientPick.appKey(e.pkg), e.banner != null ? e.banner : e.icon);
            }
            return;
        }
        if (row == TV_INPUTS) {
            rememberedInput = position;
            ambient.show(AmbientPick.inputKey(position), null);
            return;
        }
        if (row == TV_CHANNELS) {
            rememberedChannel = position;
            lightFromLogo(position);
            focusStation(tvChannelsAdapter.tileAt(position));
            return;
        }
        rememberedRow = row;
        // Moving to another row ends or begins "at the top"; onPause takes it again in case a row filled meanwhile.
        leftAtTop = atTop();
        rememberedColumns[row] = position;
        if (row == ROW_TV && position < tvAdapter.getItemCount()) focusStation(tvAdapter.tileAt(position));
        scrollToRow(row);
        heroRow = row;
        heroPosition = position;
        Hero.Item shown = heroFor(row, position), home = defaultHero();
        if (shown != null && home != null && shown.key.equals(home.key)) hero.pinHome(shown.key);
        hero.schedule(shown);
    }

    /** Raumlicht from a station tile's Senderlogo, as the tile shows it; a tile without one leaves the room dark. */
    private void lightFromLogo(int position) {
        Drawable art = tvChannelsAdapter.logoAt(tvChannelsGrid, position);
        ambient.show(AmbientPick.stationKey(position, art != null), art);
    }

    /** A station tile took focus: its Senderlogo is fetched (once; the tiles show it when it arrives). */
    private void focusStation(TvCards.Tile tile) {
        if (tile.channel != null) tvLogos.focus(tile.channel.name);
    }

    /**
     * The focused strip sits right under the hero, which stays on screen for every strip; the strips
     * above it fold away until Up brings them back, as on Google TV.
     */
    private void scrollToRow(int row) {
        fold(row);
        homeRows.scrollTo(0, 0);
        hero.dim(false);
        hero.setVisible(true);
    }

    /** The strips' lengths top to bottom, the order the navigation rules (HomeNav, HomeReturn) work in. */
    private int[] screenLengths() {
        int[] out = new int[screenOrder.length];
        for (int i = 0; i < out.length; i++) out[i] = rowLengths[screenOrder[i]];
        return out;
    }

    /** Where a strip stands on screen, 0 at the top; -1 for a row id Home does not lay out. */
    private int screenPos(int row) {
        for (int i = 0; i < screenOrder.length; i++) if (screenOrder[i] == row) return i;
        return -1;
    }

    /** The row id at a screen position; HomeNav.HEADER stays HEADER. */
    private int rowAt(int pos) {
        return pos < 0 ? pos : screenOrder[pos];
    }

    /** Lays the strips out in the configured order; moves the views only when the order changed. */
    private void setScreenOrder(List<String> ids) {
        int[] order = new int[ids.size()];
        for (int i = 0; i < order.length; i++) order[i] = HomeRows.slot(ids.get(i));
        if (Arrays.equals(order, screenOrder)) return;
        screenOrder = order;
        foldedAbove = 0;
        int[] slots = new int[order.length];
        int n = 0;
        for (int i = 0; i < rowsList.getChildCount(); i++) {
            for (int r : order) if (rowsList.getChildAt(i) == sections[r]) slots[n++] = i;
        }
        for (int r : order) rowsList.removeView(sections[r]);
        for (int i = 0; i < order.length; i++) rowsList.addView(sections[order[i]], slots[i]);
    }

    /** Folds away the strips above {@code row}; true when that changed what is shown. */
    private boolean fold(int row) {
        int first = Math.max(screenPos(row), 0);
        if (first == foldedAbove) return false;
        if (animations && !reducedMotion) {
            android.transition.TransitionManager.beginDelayedTransition(rowsList,
                    new android.transition.ChangeBounds().setDuration(220));
        }
        foldedAbove = first;
        showSections();
        return true;
    }

    /** A strip shows when it has cards and is not folded away above the focused one. */
    private void showSections() {
        for (int r = ROW_WATCHING; r < ROWS; r++) {
            sections[r].setVisibility(rowLengths[r] > 0 && screenPos(r) >= foldedAbove ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    public boolean onCardKey(int row, int position, int keyCode) {
        boolean left = keyCode == KeyEvent.KEYCODE_DPAD_LEFT;
        boolean horizontal = left || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean down = keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        if (row == TV_INPUTS) {
            int count = tvInputsAdapter.getItemCount();
            if (horizontal) {
                int target = HomeNav.nextColumn(position, count, !left);
                if (target == position) return true;
                focusIn(tvInputsList, target);
            } else if (!down) {
                selectedTab().requestFocus();
            } else if (tvChannelsAdapter.getItemCount() > 0) {
                focusIn(tvChannelsGrid, HomeNav.column(rememberedChannel, tvChannelsAdapter.getItemCount()));
            } else {
                return true;
            }
            click(keyCode);
            return true;
        }
        if (row == TV_CHANNELS) {
            int count = tvChannelsAdapter.getItemCount();
            int target;
            if (horizontal) {
                if (GridNavigation.atHorizontalEdge(position, count, tvColumns, left)) return true;
                target = left ? position - 1 : position + 1;
            } else {
                target = HomeNav.gridBelowStrip(position, count, tvColumns, down, tvInputsAdapter.getItemCount());
            }
            if (target == HomeNav.HEADER) selectedTab().requestFocus();
            else if (target == HomeNav.STRIP_ABOVE) {
                focusIn(tvInputsList, HomeNav.column(rememberedInput, tvInputsAdapter.getItemCount()));
            } else if (target != position) focusIn(tvChannelsGrid, target);
            else return true;
            click(keyCode);
            return true;
        }
        if (row == APPS_GRID) {
            int count = appsAdapter.getItemCount();
            int cols = columns;
            int target;
            if (horizontal) {
                if (GridNavigation.atHorizontalEdge(position, count, cols, left)) return true;
                target = left ? position - 1 : position + 1;
            } else {
                target = HomeNav.gridVertical(position, count, cols, down);
            }
            if (target == HomeNav.HEADER) selectedTab().requestFocus();
            else if (target != position) focusIn(appsGrid, target);
            else return true;
            click(keyCode);
            return true;
        }
        if (horizontal) {
            int target = HomeNav.nextColumn(position, rowLengths[row], !left);
            if (target == position) return true;
            focusCard(row, target);
            click(keyCode);
            return true;
        }
        int next = rowAt(HomeNav.nextRow(screenLengths(), screenPos(row), down));
        if (next == HomeNav.HEADER) tabHome.requestFocus();
        else if (next != row) focusCard(next, HomeNav.column(rememberedColumns[next], rowLengths[next]));
        else return true;
        click(keyCode);
        return true;
    }

    /** The focus search clicks on its own; moves made here click too. */
    private void click(int keyCode) {
        int effect;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: effect = SoundEffectConstants.NAVIGATION_UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: effect = SoundEffectConstants.NAVIGATION_DOWN; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: effect = SoundEffectConstants.NAVIGATION_LEFT; break;
            default: effect = SoundEffectConstants.NAVIGATION_RIGHT;
        }
        root.playSoundEffect(effect);
    }

    // ---- hide from Home ---------------------------------------------------------------------------

    /** Hold OK or Menu on a card: hide it from Home (or show it again from the Apps and TV tabs). */
    @Override
    public void onCardMenu(int row, int position, View card) {
        // See all has no menu.
        if (row == ROW_RECENT && position >= recentAdapter.getItemCount()) return;
        // Nor has the launcher's own settings entry.
        if ((row == ROW_RECENT || row == APPS_GRID)
                && (row == ROW_RECENT ? recentAdapter : appsAdapter).entryAt(position).kind
                == AppAdapter.Entry.LAUNCHER_SETTINGS) return;
        View panel = getLayoutInflater().inflate(R.layout.popup_card_menu, root, false);
        LinearLayout items = panel.findViewById(R.id.rows);
        PopupWindow popup = flatPopup(panel, ViewGroup.LayoutParams.WRAP_CONTENT);
        // Back (or a pick) closes the pop-up; focus goes back to the card it came from.
        popup.setOnDismissListener(() -> {
            if (openPopup == popup) openPopup = null;
            if (card.isAttachedToWindow() && getCurrentFocus() == null) card.requestFocus();
        });
        if (row == ROW_RECENT || row == APPS_GRID) {
            AppAdapter.Entry e = (row == ROW_RECENT ? recentAdapter : appsAdapter).entryAt(position);
            addHideToggle(items, popup, HiddenItems.app(e.pkg), e.label);
            addPopupItem(items, popup, R.drawable.ic_settings, getString(R.string.library_app_info), () -> open(
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + e.pkg))));
        } else if (row == ROW_TV || row == TV_INPUTS || row == TV_CHANNELS) {
            TvCards.Tile t = (row == ROW_TV ? tvAdapter : row == TV_INPUTS ? tvInputsAdapter : tvChannelsAdapter)
                    .tileAt(position);
            addHideToggle(items, popup, t.key(), t.title);
        } else if (row == ROW_WATCHLIST) {
            HomeCards.Watch w = watchlistAdapter.watchAt(position);
            addPopupItem(items, popup, R.drawable.ic_eye_off, getString(R.string.watchlist_remove),
                    () -> forgetTitle(w));
        } else if (row == ROW_RECOMMENDED) {
            HomeCards.Watch w = recommendedAdapter.watchAt(position);
            addRememberItem(items, popup, w);
            String key = HiddenItems.recommended(w.item.pkg, w.item.id, w.item.title);
            // No reload: the row closes the gap and fills from the end out of the loaded reserve.
            addPopupItem(items, popup, R.drawable.ic_eye_off, getString(R.string.hide_from_home),
                    () -> setHidden(key, w.item.title, true));
            addPopupItem(items, popup, R.drawable.ic_eye_off, getString(R.string.hide_all_recommended_from, w.appLabel),
                    () -> setHidden(AppChoices.key(AppChoices.Row.RECOMMENDED, w.item.pkg), w.appLabel, true));
        } else {
            HomeCards.Watch w = watchAdapter.watchAt(position);
            addHideToggle(items, popup, HiddenItems.watchEntry(w.item), HiddenItems.watchLabel(w.item));
            addPopupItem(items, popup, R.drawable.ic_eye_off, getString(R.string.hide_all_from, w.appLabel),
                    () -> setHidden(AppChoices.key(AppChoices.Row.WATCH, w.item.pkg), w.appLabel, true));
        }
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        showAtCard(popup, panel, card);
        items.getChildAt(0).requestFocus();
    }

    /**
     * Whether the entry's link still resolves to an Activity of its App (Nicht verfügbar). Unlike opening a
     * card, a link that cannot be read does not fall back to the App: it does not open.
     */
    private static boolean linkOpens(Context ctx, Merkliste.Entry entry) {
        Intent i = entry.deepLink.startsWith("intent:") ? WatchNext.parseIntent(entry.deepLink, entry.pkg)
                : new Intent(Intent.ACTION_VIEW, Uri.parse(entry.deepLink)).setPackage(entry.pkg);
        return i != null && ctx.getPackageManager().resolveActivity(i, 0) != null;
    }

    /** "Merken", unless the title is on the Merkliste already; the Merkliste is not Ausgeblendet. */
    private void addRememberItem(LinearLayout items, PopupWindow popup, HomeCards.Watch w) {
        if (Merkliste.contains(Merkliste.entriesOf(allWatchlist), Merkliste.Entry.of(w.item))) return;
        addPopupItem(items, popup, R.drawable.ic_eye, getString(R.string.watchlist_add), () -> rememberTitle(w));
    }

    /** Puts an Empfehlung card on the Merkliste; the row follows at once, without a reload. */
    private void rememberTitle(HomeCards.Watch w) {
        Merkliste.Entry entry = Merkliste.Entry.of(w.item).withAppLabel(w.appLabel);
        changeWatchlist(() -> Merkliste.save(this, entry), now -> {
            if (!Merkliste.contains(Merkliste.entriesOf(now), entry)) {
                now.add(0, new HomeCards.Watch(entry.card(), w.appLabel, w.banner, w.icon));
            }
        });
    }

    /** Takes a card off the Merkliste; the row follows at once, without a reload. */
    private void forgetTitle(HomeCards.Watch w) {
        Merkliste.Entry entry = Merkliste.Entry.of(w.item);
        changeWatchlist(() -> Merkliste.forget(this, entry),
                now -> now.removeIf(c -> Merkliste.same(Merkliste.Entry.of(c.item), entry)));
    }

    /**
     * Writes the store on the loader thread, which also runs reload(): a reload in flight has posted its list
     * before this write is applied, so the row never loses a change to a late reload. On success {@code shown}
     * changes the row's cards; the row follows at once.
     */
    private void changeWatchlist(BooleanSupplier write, Consumer<List<HomeCards.Watch>> shown) {
        loader.execute(() -> {
            boolean saved = write.getAsBoolean();
            handler.post(() -> {
                if (saved) {
                    List<HomeCards.Watch> now = new ArrayList<>(allWatchlist);
                    shown.accept(now);
                    allWatchlist = now;
                } else {
                    Toast.makeText(this, R.string.settings_not_saved, Toast.LENGTH_SHORT).show();
                }
                showLists();
                handler.post(this::focusContent);
            });
        });
    }

    /** label is what Settings, Home lists for the hidden item. */
    private void addHideToggle(LinearLayout items, PopupWindow popup, String key, String label) {
        boolean isHidden = hidden.contains(key);
        addPopupItem(items, popup, isHidden ? R.drawable.ic_eye : R.drawable.ic_eye_off,
                getString(isHidden ? R.string.show_on_home : R.string.hide_from_home), () -> setHidden(key, label, !isHidden));
    }

    private void setHidden(String key, String label, boolean hide) {
        boolean saved = hide ? HiddenItems.hide(this, key, label) : HiddenItems.unhide(this, key);
        hiddenChanged(saved, !hide);
    }

    private void hiddenChanged(boolean saved, boolean shownAgain) {
        if (!saved) Toast.makeText(this, R.string.settings_not_saved, Toast.LENGTH_SHORT).show();
        hidden = HiddenItems.keys(this);
        showLists();
        // The data sources leave hidden apps and titles out, so one shown again needs a reload to come back.
        if (shownAgain) reload(false);
        // Back to the card the menu came from; when it was hidden, its neighbour or the next strip takes over.
        handler.post(this::focusContent);
    }

    @Override
    public void onBackPressed() {
        View focused = getCurrentFocus();
        boolean inHeader = focused != null && !isInContent(focused);
        // The strip or grid the focused card sits in, read from the focus itself so it is never stale; focus
        // outside any card list counts as already at the start.
        RecyclerView list = null;
        int position = 0;
        for (View v = focused; v != null && list == null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getParent() instanceof RecyclerView) {
                list = (RecyclerView) v.getParent();
                position = Math.max(0, list.getChildAdapterPosition(v));
            }
        }
        int row = list == null ? -1 : rowOf(list);
        int cols = row == APPS_GRID ? columns : row == TV_CHANNELS ? tvColumns : 1;
        int start = BackRule.rowStart(position, cols);
        switch (BackRule.decide(tab == TAB_HOME, inHeader, list == null || position == start)) {
            case BackRule.ROW_START:
                jumpToRowStart(list, row, start);
                break;
            case BackRule.HOME:
                showTab(TAB_HOME);
                if (inHeader) tabHome.requestFocus();
                else focusContent();
                break;
            default:
                break;
        }
    }

    /** Back inside a row: an ordinary focus change to its first card, so the remembered card and Hero follow. */
    private void jumpToRowStart(RecyclerView list, int row, int position) {
        if (row >= 0 && row < ROWS) focusCard(row, position);
        else focusIn(list, position);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (handleSettingsKey(event)) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN) keyedSinceResume = true;
        return super.dispatchKeyEvent(event);
    }

    /** Any key on Home restarts the countdown to the idle clock. */
    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        restartIdleClock();
    }

    private void restartIdleClock() {
        root.removeCallbacks(showIdleClock);
        if (idleClockMs > 0) root.postDelayed(showIdleClock, idleClockMs);
    }

    @Override
    protected void onPause() {
        super.onPause();
        root.removeCallbacks(showIdleClock);
        resumed = false;
        leftAtTop = atTop();
        notificationBell.stop();
        PowerManager power = getSystemService(PowerManager.class);
        if (power != null && !power.isInteractive()) wakeToTop = true;
        wallpaperPlayer.stop();
        handler.removeCallbacks(minuteTick);
        hero.pause();
        stopStats();
        if (diya != null) diya.stop();
        // Nothing of ours stays on screen over another app; an undecided prompt simply returns next time.
        if (cardPrompt != null) cardPrompt.dismiss();
        if (startHint != null) startHint.dismiss();
        if (appLibrary != null) appLibrary.close();
        if (openPopup != null) openPopup.dismiss();
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        leftFront = true;
        unregisterReceiver(timeReceiver);
        handler.removeCallbacks(clockCheck);
        if (stopWatchNext != null) stopWatchNext.run();
        stopWatchNext = null;
        handler.removeCallbacks(watchNextChanged);
        rebuildOnResume = true;
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // UI_HIDDEN arrives on every trip to another app; only real pressure drops the pictures Home returns to.
        if (MemoryTrimPolicy.shouldRelease(level, started)) dropBitmapCaches();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        dropBitmapCaches();
    }

    /** The decoded pictures come back from the disk cache on demand. */
    private void dropBitmapCaches() {
        images.trim();
        hero.trim();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            showCardPrompt();
            showStartHint();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        HomeEvents.clearListener(events);
        wallpaperPlayer.close();
        loader.shutdownNow();
        hero.close();
        ambient.close();
        tvLogos.close();
        images.close();
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim != null) tim.unregisterCallback(inputCallback);
        if (cm != null) {
            cm.unregisterNetworkCallback(networkCallback);
            cm.unregisterNetworkCallback(vpnCallback);
        }
    }

    /**
     * A Settings button sent as a keycode (settings_key_keycodes, e.g. 83 on TCL Google TV remotes) opens the same
     * thing HomeKeyService would. While that service runs it consumes the key first; without it (not enabled,
     * or switched off by a force-stop) the stock launcher that used to handle the key is gone, and the button did
     * nothing even on Home.
     */
    private boolean handleSettingsKey(KeyEvent event) {
        // KEYCODE_SETTINGS and settings_key_scancodes too (the Philips remote's gear is scancode 141),
        // so the gear works on Home without HomeKeyService, which costs held volume keys their repeat on that TV.
        boolean match = event.getKeyCode() == KeyEvent.KEYCODE_SETTINGS;
        for (int code : settingsKeycodes) match |= event.getKeyCode() == code;
        for (int scan : settingsScancodes) match |= event.getScanCode() == scan;
        if (!match) return false;
        // A choice made for the Settings button (app_keys) wins; Back, Home and Recents only work through the helper.
        int scan = RemoteKeys.scanOf(event.getScanCode(), cfg.get(ConfigKeys.APP_BUTTON_SCANCODE));
        String chosen = RemoteKeys.chosen(cfg.get(ConfigKeys.APP_KEYS), scan, event.getKeyCode());
        if (chosen != null) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) RemoteKeys.launch(this, chosen);
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
            open(settingsKeyPanel ? new Intent(this, QuickSettingsActivity.class)
                    : systemIntent(Settings.ACTION_SETTINGS));
        }
        return true;
    }

    private void showAppLibrary() {
        if (appLibrary != null) appLibrary.close();
        if (openPopup != null) openPopup.dismiss();
        appLibrary = new AppLibraryDialog(this, animations, reducedMotion, cfg.get(ConfigKeys.APP_LIBRARY_SELECTION),
                cfg.get(ConfigKeys.LIBRARY_OK_OPENS), this::inAppsTab, () -> reload(true), () -> {
            appLibrary = null;
            openPopup = null;
            btnSettings.requestFocus();
        });
        openPopup = appLibrary.popup;
        appLibrary.show();
    }

    private boolean inAppsTab(String pkg) {
        for (AppAdapter.Entry e : loadedApps) if (e.pkg.equals(pkg)) return true;
        return false;
    }

    // ---- optional system stats (config.xml show_stats) --------------------------------------------

    /** Background reader. Started only while Home is resumed and show_stats is on. */
    private HandlerThread statsThread;
    /** The current run's handler; a run whose handler is no longer this one stops (volatile: read off-thread). */
    private volatile Handler statsBg;

    private void startStats() {
        if (statsThread != null) return;
        stats.setVisibility(View.VISIBLE);
        cpuTotalPrev = -1;
        idlePrev = -1;
        procStatDead = false;
        statsThread = new HandlerThread("stats");
        statsThread.start();
        // Each start gets its own handler, held by its task: stopStats on the main thread can clear the field
        // at any moment without the reader tripping over it.
        Handler bg = new Handler(statsThread.getLooper());
        statsBg = bg;
        bg.post(new Runnable() {
            @Override
            public void run() {
                if (statsBg != bg) return;
                String line = readStatsLine();
                handler.post(() -> {
                    if (showStats && stats != null && statsBg == bg) stats.setText(line);
                });
                if (statsBg == bg) bg.postDelayed(this, STATS_MS);
            }
        });
    }

    private void stopStats() {
        if (statsThread == null) return;
        statsBg.removeCallbacksAndMessages(null);
        statsThread.quit();
        statsThread = null;
        statsBg = null;
        // Paused: keep the last line on screen rather than move the header under it.
        if (!showStats) stats.setVisibility(View.GONE);
    }

    /** One quiet line, e.g. "CPU 8%  ·  Memory 430 MB free  ·  Storage 3.1 GB free". Runs off the main thread. */
    private static void appendStat(StringBuilder line, String part) {
        if (line.length() > 0) line.append("  ·  ");
        line.append(part);
    }

    private String readStatsLine() {
        int cpu = cpuPercent();
        if (cpu < 0) {
            try {
                Thread.sleep(200);             // second sample, so the first line already has a CPU figure
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "";
            }
            cpu = cpuPercent();
        }
        // Android 8 and later hide /proc/stat from apps on many TVs: then the line leaves CPU out rather than
        // showing a dash that never fills in.
        StringBuilder line = new StringBuilder();
        if (cpu >= 0) line.append(getString(R.string.stats_cpu, cpu));
        long[] mem = memUsedOfTotalMb();
        if (mem != null) appendStat(line, getString(R.string.stats_memory, mem[0], mem[1]));
        String free = formatGb(getResources(), Environment.getDataDirectory().getFreeSpace());
        if (!free.isEmpty()) appendStat(line, getString(R.string.stats_storage, free));
        return line.toString();
    }

    // -1: need another sample. -2: this source cannot be read (Android 9 hides /proc/stat from apps).
    private static final int CPU_UNREADABLE = -2;
    private long cpuTotalPrev = -1, cpuIdlePrev = -1;
    private boolean procStatDead;
    private long idlePrev = -1, wallPrev = -1;

    private int cpuPercent() {
        if (!procStatDead) {
            int fromStat = cpuFromProcStat();
            if (fromStat != CPU_UNREADABLE) return fromStat;
            procStatDead = true;
            idlePrev = -1;
        }
        return cpuFromIdle();
    }

    private int cpuFromProcStat() {
        String s = readFirstLine("/proc/stat");
        if (s == null || !s.startsWith("cpu")) return CPU_UNREADABLE;
        String[] t = s.trim().split("\\s+");
        if (t.length < 5) return CPU_UNREADABLE;
        try {
            long user = Long.parseLong(t[1]), nice = Long.parseLong(t[2]), sys = Long.parseLong(t[3]);
            long idle = Long.parseLong(t[4]);
            long iowait = t.length > 5 ? Long.parseLong(t[5]) : 0;
            long irq = t.length > 6 ? Long.parseLong(t[6]) : 0;
            long soft = t.length > 7 ? Long.parseLong(t[7]) : 0;
            long total = user + nice + sys + idle + iowait + irq + soft;
            long idleAll = idle + iowait;
            if (cpuTotalPrev < 0) {
                cpuTotalPrev = total;
                cpuIdlePrev = idleAll;
                return -1;
            }
            long dt = total - cpuTotalPrev, di = idleAll - cpuIdlePrev;
            cpuTotalPrev = total;
            cpuIdlePrev = idleAll;
            if (dt <= 0) return -1;
            int busy = (int) Math.round((dt - di) * 100.0 / dt);
            return Math.max(0, Math.min(100, busy));
        } catch (NumberFormatException e) {
            return CPU_UNREADABLE;
        }
    }

    /** Busy percent from cpuidle time (microseconds) across the cores. -1 until the second sample. */
    private int cpuFromIdle() {
        long idle = 0;
        int cores = 0;
        for (int i = 0; i < 8; i++) {
            boolean any = false;
            for (int state = 0; state < 8; state++) {
                String t = readFirstLine("/sys/devices/system/cpu/cpu" + i
                        + "/cpuidle/state" + state + "/time");
                if (t == null) break;
                try {
                    idle += Long.parseLong(t.trim());
                    any = true;
                } catch (NumberFormatException e) {
                    break;
                }
            }
            if (!any) break;
            cores++;
        }
        if (cores == 0) return -1;
        long wall = SystemClock.elapsedRealtime() * 1000L;
        if (idlePrev < 0) {
            idlePrev = idle;
            wallPrev = wall;
            return -1;
        }
        long di = idle - idlePrev;
        long dw = (wall - wallPrev) * cores;
        idlePrev = idle;
        wallPrev = wall;
        if (dw <= 0) return -1;
        int busy = (int) Math.round((dw - di) * 100.0 / dw);
        return Math.max(0, Math.min(100, busy));
    }

    /** RAM usage as {used, total} in MB, used = MemTotal - MemAvailable, e.g. "945 / 1536 MB". Used over
     *  free so the line reads as a load against a known whole; null when /proc/meminfo cannot be read. */
    private long[] memUsedOfTotalMb() {
        long available = -1, total = -1;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/meminfo"))) {
            String line;
            String[] t;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("MemAvailable:")) {
                    t = line.split("\\s+");
                    if (t.length >= 2) available = Long.parseLong(t[1]) / 1024;
                } else if (line.startsWith("MemTotal:")) {
                    t = line.split("\\s+");
                    if (t.length >= 2) total = Long.parseLong(t[1]) / 1024;
                }
            }
        } catch (IOException | NumberFormatException ignored) {
        }
        if (available < 0 || total <= 0) return null;
        return new long[]{Math.max(0, total - available), total};
    }

    private static String readFirstLine(String path) {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(path))) {
            return r.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    private static String formatGb(Resources res, long bytes) {
        if (bytes <= 0) return "";
        double gb = bytes / (1024.0 * 1024 * 1024);
        return gb >= 10 ? res.getString(R.string.storage_gb_whole, gb)
                : res.getString(R.string.storage_gb_decimal, gb);
    }

    // ---- top bar ---------------------------------------------------------------------------------

    /** Some TVs (Coocaa OS) set the network time without ACTION_TIME_CHANGED, so keep checking until it is valid. */
    private final Runnable clockCheck = this::updateClockVisibility;

    private void updateClockVisibility() {
        boolean valid = System.currentTimeMillis() >= TIME_VALID_AFTER_MS;
        clockBlock.setVisibility(valid ? View.VISIBLE : View.INVISIBLE);
        handler.removeCallbacks(clockCheck);
        if (valid) {
            updateDate();
        } else {
            handler.postDelayed(clockCheck, 1_000L);
        }
    }

    private void updateDate() {
        if (shamsi) shamsiDate.setText(Shamsi.today(getResources()));
    }

    private void refreshPillsAfterNextDraw() {
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                // Posted from inside the frame's traversal, so it runs after that frame is drawn.
                handler.post(() -> {
                    if (isDestroyed()) return;
                    updateWifiLabel();
                    updateInputsButton();
                });
                return true;
            }
        });
        root.invalidate();   // a resume that changes nothing on screen still draws once, so the refresh runs
    }

    /** Reads the network state into a {@link Netzwerkstatus}; the pill only renders it. */
    private void updateWifiLabel() {
        boolean vpn = false, online = false, wifi = false, ethernet = false;
        int level = 3;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            // All networks, not just the active one: with a VPN up the active network is the VPN itself.
            for (Network net : cm != null ? cm.getAllNetworks() : new Network[0]) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                if (caps == null) continue;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    vpn = true;
                    continue;
                }
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                online = true;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) ethernet = true;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifi = true;
            }
            if (wifi && !ethernet) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                WifiInfo info = wm != null ? wm.getConnectionInfo() : null;
                if (info != null) {
                    level = WifiManager.calculateSignalLevel(info.getRssi(), 5);
                }
            }
        } catch (Exception ignored) {
        }
        netStatus = Netzwerkstatus.of(ethernet, online, level, vpn);
        // With a VPN app configured, a VPN that is down matters too: the focused label says "VPN off" in red.
        vpnDown = !vpn && online && !vpnApp.isEmpty();
        String text = getString(netStatus.icon == Netzwerkstatus.Icon.WIFI_OFF ? R.string.offline
                : netStatus.icon == Netzwerkstatus.Icon.LAN ? R.string.ethernet : R.string.wifi);
        btnWifi.setContentDescription(text);
        wifiText = text;
        applyWifiLabel();
        // The diya's flame: 0 is out (offline), 1 to 4 follow the Wi-Fi signal, Ethernet burns steady at 4.
        if (festive && diya != null) {
            int flame = !online ? 0 : ethernet ? 4 : wifi ? netStatus.level : 3;
            diya.setSteady(ethernet);
            diya.setFlame(flame);
        }
    }

    /** The network's name under its icon; with a VPN app configured and its VPN down, "VPN off" in red after it. */
    private CharSequence wifiLabel() {
        if (!vpnDown) return wifiText;
        SpannableString label = new SpannableString(wifiText + " " + getString(R.string.vpn_off));
        label.setSpan(new VpnBadge(null, density), wifiText.length() + 1, label.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return label;
    }

    /** Icon (strength, LAN or Wi-Fi off) at the start, the VPN key at the end while connected. */
    private void applyWifiLabel() {
        if (netStatus == null) return;
        // The name sits under the icon like the other icons' names (issue 7); a focused pill shows the change at once.
        if (btnWifi.isFocused()) showHeaderLabel(btnWifi, true);
        if (festive && diya != null) {
            if (netStatus.vpnKey) {
                btnWifi.setCompoundDrawablesRelativeWithIntrinsicBounds(btnWifi.getCompoundDrawablesRelative()[0],
                        null, getDrawable(R.drawable.ic_vpn_key), null);
            }
            return;
        }
        int icon = netStatus.icon == Netzwerkstatus.Icon.LAN ? R.drawable.ic_ethernet
                : netStatus.icon == Netzwerkstatus.Icon.WIFI_OFF ? R.drawable.ic_wifi_off : R.drawable.ic_wifi_level;
        Drawable start = getDrawable(icon).mutate();
        start.setLevel(netStatus.level);
        btnWifi.setCompoundDrawablesRelativeWithIntrinsicBounds(start, null,
                netStatus.vpnKey ? getDrawable(R.drawable.ic_vpn_key) : null, null);
    }

    // ---- festive skin ------------------------------------------------------------------------------

    /**
     * Swaps the pill icons for the festival's: a bell for Inputs that swings when focused, a diya for the
     * network whose flame follows the connection, and a marigold for Settings that turns when focused.
     */
    private void applyFestiveSkin(TextView inputs, TextView settings) {
        BellDrawable bell = new BellDrawable(density);
        MarigoldDrawable marigold = new MarigoldDrawable(density);
        diya = new DiyaDrawable(density);
        bell.setReducedMotion(reducedMotion);
        marigold.setReducedMotion(reducedMotion);
        diya.setReducedMotion(reducedMotion);
        setFestiveIcon(inputs, bell);
        setFestiveIcon(btnWifi, diya);
        setFestiveIcon(settings, marigold);
        addFocusAction(inputs, bell::ring);
        addFocusAction(settings, marigold::turn);
    }

    private static void setFestiveIcon(TextView pill, Drawable icon) {
        // The pills tint their icons to follow focus; the festive ones keep their own colours.
        pill.setCompoundDrawableTintList(null);
        pill.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
    }

    /** Runs {@code action} when the view gains focus, keeping any focus listener it already had. */
    private static void addFocusAction(View view, Runnable action) {
        View.OnFocusChangeListener previous = view.getOnFocusChangeListener();
        view.setOnFocusChangeListener((v, focused) -> {
            if (previous != null) previous.onFocusChange(v, focused);
            if (focused) action.run();
        });
    }

    private void playPetalShower() {
        if (isFinishing() || isDestroyed()) return;
        PetalShowerView shower = new PetalShowerView(this);
        root.addView(shower, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shower.play(60, 2200, () -> root.removeView(shower));
    }

    /** The network pill opens the VPN app when one is configured and installed, otherwise Wi-Fi settings. */
    private void openNetworkPill() {
        Intent i = vpnApp.isEmpty() ? null : AppEntries.launch(getPackageManager(), vpnApp);
        open(i != null ? i : systemIntent(Settings.ACTION_WIFI_SETTINGS));
    }


    /** Every settings entry shares the standard intent and the vendor fallback (SystemSettings). */
    private Intent systemIntent(String standardAction) {
        return SystemSettings.intent(this, standardAction);
    }

    /** Hides the Inputs pill when it would have nothing to list: streaming boxes have no HDMI-in, AV or tuner. */
    private void updateInputsButton() {
        boolean any = liveTvIntent() != null || !sourcePanelService.isEmpty()
                || (coocaaSources && !CoocaaSources.list(this).isEmpty());
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (!any && tim != null) {
            for (TvInputInfo info : tim.getTvInputList()) {
                // Inputs hidden in Settings > Inputs are left out of the menu, so they don't count here either.
                if (info.isPassthroughInput() && !info.isHidden(this)) {
                    any = true;
                    break;
                }
            }
        }
        btnInputs.setVisibility(any ? View.VISIBLE : View.GONE);
    }

    /** open_on_start_choice and boot_to_live_tv: the first time Home comes up after the TV starts, open the picked
     *  app, else the Live TV app. Once per boot, keyed on Settings.Global.BOOT_COUNT, so a later Home press stays
     *  on Home. A picked app that is gone falls back to Live TV. */
    private boolean openAfterBoot() {
        String pick = cfg.get(ConfigKeys.OPEN_ON_START_CHOICE) ? cfg.get(ConfigKeys.OPEN_ON_START) : "";
        if (!bootToLiveTv && pick.isEmpty()) return false;
        int boot = OpenOnStart.boot(this);
        SharedPreferences prefs = getSharedPreferences(OpenOnStart.BOOT_PREFS, MODE_PRIVATE);
        int handled = prefs.getInt(OpenOnStart.BOOT_KEY, -1);
        if (boot < 0 || handled == boot) return false;
        prefs.edit().putInt(OpenOnStart.BOOT_KEY, boot).apply();
        Intent i = OpenOnStart.due(boot, handled, pick, getPackageName())
                ? OpenOnStart.intent(getPackageManager(), pick) : null;
        if (i == null && bootToLiveTv) i = liveTvIntent();
        if (i == null) return false;
        open(i);
        return true;
    }

    /** The Live TV app's launch intent: its leanback entry point, or the configured action if it has none. */
    private Intent liveTvIntent() {
        if (liveTvPkg.isEmpty()) return null;
        Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(liveTvPkg);
        if (i != null || liveTvAction.isEmpty()) return i;
        Intent byAction = new Intent(liveTvAction).setPackage(liveTvPkg);
        return getPackageManager().resolveActivity(byAction, 0) != null ? byAction : null;
    }

    /** The TV's own source-selection panel, for TVs that have no TvInputManager (TCL Android TV 9): a
     *  service, or an activity on sets whose panel is a dialog (BYINTEK U4's QuickSourceActivity). */
    private void openSourcePanel() {
        Intent i = new Intent(sourcePanelAction);
        ComponentName c = ComponentName.unflattenFromString(sourcePanelService);
        if (c != null) i.setComponent(c);
        int eq = sourcePanelExtra.indexOf('=');
        if (eq > 0) {
            try {
                i.putExtra(sourcePanelExtra.substring(0, eq).trim(),
                        Integer.parseInt(sourcePanelExtra.substring(eq + 1).trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        try {
            if (getPackageManager().resolveActivity(i, 0) != null) {
                startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            startService(i);
        } catch (Exception e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private void open(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    /** The same path as the TV tab, so the switch also lands in Recent TV. */
    private void switchInput(TvInputs.Input input) {
        if (!TvInputs.open(this, input)) Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
    }

    /** Dropdown menu under the Inputs pill: HDMI ports (with connection state), AV and Live TV. */
    private void showInputs() {
        // A configured source panel and no Live TV row to offer next to it: the panel is the whole menu.
        // The BYINTEK U4 needs this, as its TvInputManager lists three HDMI ports and an AV input it doesn't have.
        List<CoocaaSources.Source> coocaa = coocaaSources ? CoocaaSources.list(this) : Collections.emptyList();
        if (coocaa.isEmpty() && !sourcePanelService.isEmpty() && liveTvIntent() == null) {
            openSourcePanel();
            return;
        }
        View anchor = findViewById(R.id.btnInputs);
        View panel = getLayoutInflater().inflate(R.layout.popup_inputs, root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);

        int width = (int) (180 * density);
        final PopupWindow popup = flatPopup(panel, width);

        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        boolean sawNonHdmi = false;
        String tunerId = null;
        boolean tunerIsHw = false;
        boolean tunerIsAnalog = false;
        Map<String, TvInputs.Input> switchable = new HashMap<>();
        for (TvInputs.Input input : TvInputs.list(this)) switchable.put(input.id, input);
        if (tim != null) {
            List<TvInputInfo> inputs = new ArrayList<>(tim.getTvInputList());
            // HDMI ports first in port order, then AV and the rest.
            Collections.sort(inputs, (a, b) -> {
                boolean ha = a.getType() == TvInputInfo.TYPE_HDMI, hb = b.getType() == TvInputInfo.TYPE_HDMI;
                if (ha != hb) return ha ? -1 : 1;
                return String.valueOf(a.loadLabel(this)).compareToIgnoreCase(String.valueOf(b.loadLabel(this)));
            });
            // An HDMI-CEC device (an Apple TV, a soundbar) gets an input of its own whose parent is the
            // port it sits on, so the port and the device would each get a row (Vestel MT7332: "HDMI 1"
            // and "HDMI Apple TV"). The device takes its port's row instead, and a bare port is listed
            // only when nothing on it speaks CEC.
            Set<String> inputIds = new HashSet<>();
            for (TvInputInfo info : inputs) inputIds.add(info.getId());
            Map<String, List<TvInputInfo>> cecDevices = new HashMap<>();
            for (TvInputInfo info : inputs) {
                String parent = info.getParentId();
                if (parent == null || !inputIds.contains(parent)) continue;
                if (!info.isPassthroughInput() || info.isHidden(this)) continue;
                List<TvInputInfo> onPort = cecDevices.get(parent);
                if (onPort == null) cecDevices.put(parent, onPort = new ArrayList<>());
                onPort.add(info);
            }
            // Some TVs (Sony) report every HDMI port as connected whether or not anything is plugged in,
            // so drop the HDMI status then. A TV with every port really in use loses it too.
            int hdmiPorts = 0, hdmiConnected = 0;
            for (TvInputInfo info : inputs) {
                if (!info.isPassthroughInput() || info.getType() != TvInputInfo.TYPE_HDMI) continue;
                if (info.getParentId() != null && inputIds.contains(info.getParentId())) continue;
                hdmiPorts++;
                if (tim.getInputState(info.getId()) == TvInputManager.INPUT_STATE_CONNECTED) hdmiConnected++;
            }
            boolean hdmiStateBogus = hdmiPorts > 1 && hdmiConnected == hdmiPorts;
            for (TvInputInfo info : inputs) {
                if (info.getType() == TvInputInfo.TYPE_TUNER
                        && (info.getServiceInfo().applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        && (liveTvInputId.isEmpty() || liveTvInputId.equals(info.getId()))) {
                    // Prefer a hardware tuner: the framework names those ".../HW<n>". System apps such as
                    // AirPlay also register software inputs of type TUNER and may sort first (seen on TCL G05).
                    // Among tuners of the same kind, skip an analog input when another is present.
                    // MediaTek names them AnalogInputService and TunerInputService; alphabetical order
                    // would pick the analog one, and Live TV then opens a dead ATV source.
                    boolean hw = info.getId().matches(".*/HW\\d+$");
                    boolean analog = info.getId().toLowerCase(Locale.ROOT).contains("analog");
                    boolean better = tunerId == null
                            || (hw && !tunerIsHw)
                            || (hw == tunerIsHw && tunerIsAnalog && !analog)
                            || (hw == tunerIsHw && analog == tunerIsAnalog
                                    && info.getId().compareTo(tunerId) < 0);
                    if (better) {
                        tunerId = info.getId();
                        tunerIsHw = hw;
                        tunerIsAnalog = analog;
                    }
                }
                // Inputs hidden in the TV's Settings > Inputs stay out of the menu too.
                if (!info.isPassthroughInput() || info.isHidden(this)) continue;
                // input_sources can leave out ports the board reports but the set does not have ("HW8=-").
                Integer source = TvInputs.mappedSource(cfg.get(ConfigKeys.INPUT_SOURCES), info.getId());
                if (Integer.valueOf(-1).equals(source)) continue;
                // A CEC device's row is added with its port, below.
                if (info.getParentId() != null && inputIds.contains(info.getParentId())) continue;
                CharSequence l = info.loadLabel(this);
                String label = l == null ? info.getId() : l.toString();
                boolean hdmi = info.getType() == TvInputInfo.TYPE_HDMI;
                if (hdmi && !label.toUpperCase(Locale.ROOT).contains("HDMI")) label = "HDMI " + label;
                CharSequence custom = info.loadCustomLabel(this);
                boolean named = custom != null && custom.length() > 0 && !custom.toString().equals(label);
                final String id = info.getId();
                List<TvInputInfo> devices = cecDevices.get(id);
                TvInputs.Input input = switchable.get(id);
                if (input == null && devices == null) continue;
                if (!hdmi && rows.getChildCount() > 0 && !sawNonHdmi) addSeparator(rows);
                if (!hdmi) sawNonHdmi = true;
                if (devices != null) {
                    // "Apple TV · HDMI 1": the device's own name (or the one given to it or to its port in
                    // Settings > Inputs), then the port. Opening the device's input also makes it the CEC
                    // active source, which wakes it.
                    for (TvInputInfo device : devices) {
                        TvInputs.Input deviceInput = switchable.get(device.getId());
                        if (deviceInput == null) continue;
                        CharSequence name = device.loadCustomLabel(this);
                        if (name == null || name.length() == 0) name = named ? custom : device.loadLabel(this);
                        String deviceLabel = name == null || name.length() == 0 ? label : name + " \u00B7 " + label;
                        int state = hdmiStateBogus ? -1 : tim.getInputState(device.getId());
                        addInputRow(rows, popup, R.drawable.ic_input, deviceLabel, state, () -> switchInput(deviceInput));
                    }
                    continue;
                }
                // The name given in Settings > Inputs (e.g. "MacBook Pro") goes first, the port after it.
                if (named) label = custom + " \u00B7 " + label;
                // Analog AV jacks have no hotplug detection, and some TVs report them as always connected
                // (TCL Smart TV Pro G03 says "Connected" with nothing plugged in), so AV rows show no state.
                int state = !hdmi || hdmiStateBogus ? -1 : tim.getInputState(id);
                addInputRow(rows, popup, hdmi ? R.drawable.ic_input : R.drawable.ic_av, label, state,
                        () -> switchInput(input));
            }
        }
        // Coocaa OS registers nothing with TvInputManager; com.skyworth.tv lists its sources instead.
        if (rows.getChildCount() == 0) {
            for (CoocaaSources.Source s : coocaa) {
                int icon = "HDMI".equals(s.name) ? R.drawable.ic_input
                        : "VOD".equals(s.name) ? R.drawable.ic_livetv : R.drawable.ic_av;
                addInputRow(rows, popup, icon, s.label, -1, () -> {
                    if (!CoocaaSources.open(this, s)) {
                        Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }
        // Nothing to list where there is no TvInputManager: the TV's own source panel switches inputs.
        if (rows.getChildCount() == 0 && !sourcePanelService.isEmpty()) {
            addInputRow(rows, popup, R.drawable.ic_input, getString(R.string.inputs), -1, this::openSourcePanel);
        }
        Intent liveTv = liveTvIntent();
        if (liveTv != null && tunerId != null) {
            // Tune that input only when the Live TV package itself handles the URI.
            // The unrestricted input player also resolves it (that is how HDMI opens), but on the
            // AIWA AI PONT SA that player stays black, and the Live TV package does not handle the
            // URI at all, which used to toast "Not available on this TV". Keep the leanback activity
            // then: it is the same path as the Live TV tile. Do not drop the package restriction.
            // An explicit tuner uses its channel collection (e.g. DVB-S rather than DVB-T/C).
            // Keep the legacy passthrough route for automatic selection: some OEM players need it.
            // If the configured input is absent, tunerId stays null and the app opens normally.
            boolean configured = !liveTvInputId.isEmpty();
            Intent tuned = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(configured ? TvContract.buildChannelsUriForInput(tunerId)
                                    : TvContract.buildChannelUriForPassthroughInput(tunerId),
                            configured ? TvContract.Channels.CONTENT_TYPE : TvContract.Channels.CONTENT_ITEM_TYPE)
                    .setPackage(liveTvPkg);
            if (tuned.resolveActivity(getPackageManager()) != null) liveTv = tuned;
        }
        if (liveTv != null) {
            if (rows.getChildCount() > 0) addSeparator(rows);
            final Intent liveTvIntent = liveTv;
            addInputRow(rows, popup, R.drawable.ic_livetv, getString(R.string.live_tv), -1, () -> open(liveTvIntent));
        }
        if (rows.getChildCount() == 0) {
            Toast.makeText(this, R.string.no_inputs, Toast.LENGTH_SHORT).show();
            return;
        }

        // Fit the widest row: TVs that report a status on every port (Sony) would otherwise squeeze the names out.
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        popup.setWidth(Math.max(width, Math.min(panel.getMeasuredWidth(), (int) (360 * density))));

        // The buttons sit at the right of the header: hang the menu inward from them.
        sidePanel(popup, panel, getString(R.string.inputs));
        rows.getChildAt(0).requestFocus();
    }

    private PopupWindow flatPopup(View panel, int width) {
        final PopupWindow popup = new PopupWindow(panel, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));   // needed for Back to dismiss
        popup.setOutsideTouchable(true);
        popup.setAnimationStyle(0);
        popup.setElevation(0f);
        popup.setOnDismissListener(() -> {
            if (openPopup == popup) openPopup = null;
        });
        openPopup = popup;
        return popup;
    }

    /** A Google TV side panel along the right edge, full height, in place of the header dropdown. */
    private void sidePanel(PopupWindow popup, View panel, CharSequence title) {
        SidePanel.style((LinearLayout) panel, title);
        popup.setWidth((int) (SidePanel.WIDTH_DP * density));
        popup.setHeight(ViewGroup.LayoutParams.MATCH_PARENT);
        popup.showAtLocation(root, SidePanel.gravity(), 0, 0);
        SidePanel.slideIn(panel, reducedMotion);
    }

    /** The long-press pop-up: below the card, above it when there is no room, left edge on the card. */
    private void showAtCard(PopupWindow popup, View panel, View card) {
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = panel.getMeasuredWidth(), h = panel.getMeasuredHeight();
        int[] at = new int[2];
        card.getLocationOnScreen(at);
        int gap = (int) (8 * density);
        int screenW = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int screenH = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
        boolean below = PopupPlacement.below(at[1], at[1] + card.getHeight(), h, screenH, gap);
        int x = PopupPlacement.clampX(at[0], w, screenW);
        int y = below ? at[1] + card.getHeight() + gap : at[1] - gap - h;
        popup.setWidth(w);
        popup.setHeight(h);
        popup.showAtLocation(root, Gravity.TOP | Gravity.START, x, y);
        panel.setAlpha(0f);
        panel.setPivotY(below ? 0f : h);
        panel.setScaleY(0.92f);
        panel.animate().alpha(1f).scaleY(1f).setDuration(reducedMotion ? Motion.REDUCED_MS : 160)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
    }

    private void addPopupItem(LinearLayout rows, PopupWindow popup, int iconRes, CharSequence title, Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.item_popup, rows, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        row.setOnClickListener(v -> {
            popup.dismiss();
            action.run();
        });
        // The OK-up after the long press must not activate the first item.
        final boolean[] pressed = {false};
        row.setOnKeyListener((v, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) pressed[0] = true;
                return true;
            }
            boolean activate = pressed[0];
            pressed[0] = false;
            if (activate) {
                popup.dismiss();
                action.run();
            }
            return true;
        });
        rows.addView(row);
    }

    private void addSeparator(LinearLayout rows) {
        View line = new View(this);
        line.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) density);
        int m = (int) (6 * density), h = (int) (12 * density);
        lp.setMargins(h, m, h, m);
        rows.addView(line, lp);
    }

    private void addInputRow(LinearLayout rows, PopupWindow popup, int iconRes, String title, int state, Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        TextView status = row.findViewById(R.id.status);
        View dot = row.findViewById(R.id.dot);
        // This TV reports "standby" for every port whether or not something is plugged in, so only
        // definite states are shown.
        if (state == TvInputManager.INPUT_STATE_CONNECTED) {
            status.setText(R.string.connected);
            dot.setVisibility(View.VISIBLE);
        } else if (state == TvInputManager.INPUT_STATE_DISCONNECTED) {
            status.setText(R.string.not_connected);
            dot.setVisibility(View.GONE);
        } else {
            status.setVisibility(View.GONE);
            dot.setVisibility(View.GONE);
        }
        row.setOnClickListener(v -> {
            popup.dismiss();
            action.run();
        });
        rows.addView(row);
    }

    // ---- launcher settings and module cards -------------------------------------------------------

    /** The header opens launcher settings directly; hold OK keeps the extra home actions available. */
    private void showSettingsMenu() {
        View anchor = findViewById(R.id.btnSettings);
        View panel = getLayoutInflater().inflate(R.layout.popup_inputs, root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        PopupWindow popup = flatPopup(panel, (int) (200 * density));
        addSettingsMenuRow(rows, popup, getString(R.string.launcher_settings), () -> SettingsActivity.open(this));
        if (moduleCards) addSettingsMenuRow(rows, popup, getString(R.string.module_cards), this::showModuleCards);
        if (cfg.get(ConfigKeys.APP_LIBRARY)) {
            addSettingsMenuRow(rows, popup, getString(R.string.app_library), this::showAppLibrary);
        }
        sidePanel(popup, panel, getString(R.string.settings));
        rows.getChildAt(0).requestFocus();
    }

    private void addSettingsMenuRow(LinearLayout rows, PopupWindow popup, CharSequence title, Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
        row.findViewById(R.id.icon).setVisibility(View.GONE);
        row.findViewById(R.id.dot).setVisibility(View.GONE);
        row.findViewById(R.id.status).setVisibility(View.GONE);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        row.setOnClickListener(v -> {
            popup.dismiss();
            action.run();
        });
        // The OK-up after opening the menu must not activate its first row.
        final boolean[] pressed = {false};
        row.setOnKeyListener((v, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) pressed[0] = true;
                return true;
            }
            boolean activate = pressed[0];
            pressed[0] = false;
            if (activate) {
                popup.dismiss();
                action.run();
            }
            return true;
        });
        rows.addView(row);
    }

    /**
     * Asks about the next card that has no decision for its current signing key. One prompt at a
     * time, only over a laid out grid with window focus (not under a popup or another app), and
     * the next one follows as soon as this one is answered. Nothing is shown until the owner says Show.
     */
    private void showCardPrompt() {
        if (!moduleCards || !tilesReady || promptsPaused || cardPrompt != null || startHint != null || !hasWindowFocus()
                || isFinishing()) {
            return;
        }
        if (cards.isEmpty() || !CardFeature.working()) return;
        CardFeature.run(() -> {
            showCardPromptNow();
            return null;
        }, null);
    }

    private void showCardPromptNow() {
        final Cards.Card card = Cards.firstPending(cards);
        if (card == null) return;

        View panel = getLayoutInflater().inflate(R.layout.dialog_card_prompt, root, false);
        ((TextView) panel.findViewById(R.id.title)).setText(getString(R.string.card_prompt_title, card.appLabel));
        ((TextView) panel.findViewById(R.id.body)).setText(card.state == Cards.State.RESIGNED
                ? getString(R.string.card_prompt_resigned, card.appLabel)
                : card.state == Cards.State.RELABELLED
                ? getString(R.string.card_prompt_relabelled, card.appLabel)
                : getString(R.string.card_prompt_body, card.appLabel));
        TextView names = panel.findViewById(R.id.names);
        if (Cards.fold(card.label).equals(Cards.fold(card.appLabel))) names.setVisibility(View.GONE);
        else names.setText(getString(R.string.card_prompt_names, card.label, card.appLabel));
        ((TextView) panel.findViewById(R.id.identity)).setText(
                getString(R.string.card_prompt_identity, card.pkg, Cards.shortDigest(card.digest)));
        TextView keep = panel.findViewById(R.id.btnKeep);
        TextView show = panel.findViewById(R.id.btnShow);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(false);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (440 * density), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.6f);
        }
        // One decision per prompt: the buttons and Back (cancel) all end here.
        final boolean[] decided = {false};
        View.OnClickListener choose = v -> {
            if (decided[0]) return;
            decided[0] = true;
            cardPrompt = null;
            dialog.dismiss();
            decideCard(card, v.getId() == R.id.btnShow);   // guards its own card calls; the reload chains the next prompt
        };
        keep.setOnClickListener(choose);
        show.setOnClickListener(choose);
        dialog.setOnCancelListener(d -> choose.onClick(keep));
        dialog.setOnDismissListener(d -> {
            if (cardPrompt == dialog) cardPrompt = null;
        });
        // Left and Right move between the two buttons; Up and Down stay put; the ends don't wrap.
        View.OnKeyListener keys = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return v.getId() == R.id.btnKeep;
            return keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && v.getId() == R.id.btnShow;
        };
        keep.setOnKeyListener(keys);
        show.setOnKeyListener(keys);
        cardPrompt = dialog;
        dialog.show();
        keep.requestFocus();
    }

    /** Writes the owner's decision and rebuilds the tiles; focus is left where it is. */
    private void decideCard(Cards.Card card, boolean show) {
        boolean saved = CardFeature.run(() -> Cards.decide(Cards.storeFile(this), card, show), false);
        if (!saved) {
            Toast.makeText(this, R.string.card_not_saved, Toast.LENGTH_SHORT).show();
            promptsPaused = true;
        }
        reload(true);
    }

    /** Dropdown under the Settings pill (hold OK): every discovered card, its package and key; OK toggles Shown and Hidden. */
    private void showModuleCards() {
        if (cards.isEmpty() || !CardFeature.working()) {
            Toast.makeText(this, R.string.no_module_cards, Toast.LENGTH_SHORT).show();
            return;
        }
        CardFeature.run(() -> {
            showModuleCardsNow();
            return null;
        }, null);
    }

    private void showModuleCardsNow() {
        View anchor = findViewById(R.id.btnSettings);
        View panel = getLayoutInflater().inflate(R.layout.popup_cards, root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        final PopupWindow popup = flatPopup(panel, (int) (400 * density));
        List<Cards.Card> listed = new ArrayList<>(cards);
        Collections.sort(listed, Cards::byLabel);
        for (Cards.Card card : listed) {
            View row = getLayoutInflater().inflate(R.layout.item_card_row, rows, false);
            row.setTag(card.pkg);
            ((TextView) row.findViewById(R.id.title)).setText(card.label);
            TextView app = row.findViewById(R.id.app);
            if (Cards.fold(card.label).equals(Cards.fold(card.appLabel))) app.setVisibility(View.GONE);
            else app.setText(getString(R.string.card_app_name, card.appLabel));
            ((TextView) row.findViewById(R.id.pkg)).setText(card.pkg);
            ((TextView) row.findViewById(R.id.digest)).setText(Cards.longDigest(card.digest));
            final String pkg = card.pkg;
            row.setOnClickListener(v -> CardFeature.run(() -> {
                // The list stays open; the decision is for the card as it is now, not as it was listed.
                Cards.Card now = cardFor(pkg);
                if (now == null) return null;
                decideCard(now, now.state != Cards.State.SHOWN);
                // Every row, not only this one: a toggle can move another card across the limit of 8.
                updateCardStates(rows);
                return null;
            }, null));
            rows.addView(row);
        }
        updateCardStates(rows);
        sidePanel(popup, panel, null);
        rows.getChildAt(0).requestFocus();
    }

    private Cards.Card cardFor(String pkg) {
        for (Cards.Card c : cards) if (c.pkg.equals(pkg)) return c;
        return null;
    }

    /** Writes the state of every row in the Module cards list from the current card list. */
    private void updateCardStates(LinearLayout rows) {
        List<Cards.Card> drawn = Cards.shown(cards);
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            Cards.Card card = row.getTag() instanceof String ? cardFor((String) row.getTag()) : null;
            ((TextView) row.findViewById(R.id.state)).setText(card != null ? stateText(card, drawn.contains(card)) : "");
        }
    }

    /** The row's state: a card the owner set to Shown but which is beyond the eight drawn says so. */
    private String stateText(Cards.Card card, boolean drawn) {
        switch (card.state) {
            case SHOWN:
                return getString(drawn ? R.string.card_state_shown : R.string.card_state_over_limit);
            case HIDDEN:
                return getString(R.string.card_state_hidden);
            case RESIGNED:
                return getString(R.string.card_state_new_key);
            case RELABELLED:
                return getString(R.string.card_state_new_label);
            default:
                return getString(R.string.card_state_new);
        }
    }
}
