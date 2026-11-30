package com.mhc_works.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Maps the remote's Input button to the system input switcher, from any app. Remotes such as the Chromecast voice
 * remote send KEYCODE_TV for it, others (KTC and Kalley Realtek Google TV remotes) KEYCODE_TV_INPUT; on Google TV
 * the stock launcher handles both, so with the stock launcher disabled the button does nothing. Buttons listed in
 * input_key_keycodes (config.xml or a theme) open the input switcher the same way, and app_keys start an app (a
 * YouTube button that only the stock launcher answered). Every other key passes through untouched.
 * With live_tv_banner set it also reads the Live TV app's channel banner, so Recent TV knows the stations picked
 * inside that app, once the viewer agreed to it; without the key or the agreement it gets no accessibility event and
 * reads no window.
 * Opt-in: INPUT_KEY_SERVICE=1 build-and-install.sh (or -InputKeyService on Windows) enables it.
 */
public class InputKeyService extends AccessibilityService {

    private static final String ACTION_VIEW_INPUTS = "com.android.tv.action.VIEW_INPUTS";
    /** A station counts as watched once this long passed without another channel change. */
    private static final long BANNER_SETTLE_MS = 5_000;

    private int[] inputKeycodes = new int[0];
    private final UserSettings.Listener reload = this::loadConfig;
    /** The viewer's banner answer in Home's state; this service runs in the launcher's process, so it hears it. */
    private final SharedPreferences.OnSharedPreferenceChangeListener consent = (prefs, key) -> {
        if (KeyConsent.AGREED_BANNER.equals(key)) loadConfig();
    };
    /** consume_volume_keys: Volume Up/Down go to VolumeKeys instead of on to the firmware. */
    private boolean consumeVolumeKeys;
    /** Stops key filtering while a game controller is connected; null unless gamepad_passthrough and key_filter. */
    private GamepadPassthrough gamepads;
    /** live_tv_banner: the Live TV banner's number and name views; null while the key is unset. */
    private LiveTvBanner.Ids bannerIds;
    /** The number and name read last, so a banner that only redraws is not counted again. */
    private String bannerSeen;
    /** When bannerSeen was last on screen (uptime). */
    private long bannerSeenAt;
    /** Runs bannerSettled. */
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Records the station read last, once no other one followed it for BANNER_SETTLE_MS. */
    private Runnable bannerSettled;
    /** Reads the channel table and writes Recent TV, one station at a time. */
    private final ExecutorService records = Executors.newSingleThreadExecutor();

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        loadConfig();
        UserSettings.addListener(reload);
        state().registerOnSharedPreferenceChangeListener(consent);
    }

    private SharedPreferences state() {
        return getSharedPreferences(MainActivity.STATE_NAME, MODE_PRIVATE);
    }

    /** From config.xml, a theme's config.json (theme.sh rebinds this service after a push) or Settings. */
    private void loadConfig() {
        Config config = Config.load(this);
        inputKeycodes = config.get(ConfigKeys.INPUT_KEY_KEYCODES);
        consumeVolumeKeys = config.get(ConfigKeys.CONSUME_VOLUME_KEYS);
        RemoteKeys.reloadDispatch(config.get(ConfigKeys.APP_KEYS), config.get(ConfigKeys.APP_BUTTON_SCANCODE));
        RemoteKeys.applyKeyFilter(this, config.get(ConfigKeys.KEY_FILTER));
        // gamepad_passthrough, off by default. Only with key_filter on: off, the service never filters keys.
        if (config.get(ConfigKeys.GAMEPAD_PASSTHROUGH) && config.get(ConfigKeys.KEY_FILTER) && gamepads == null) {
            gamepads = new GamepadPassthrough(this);
            gamepads.start();
        }
        // live_tv_banner, off by default: content changes of the Live TV app only, and nothing while unset or
        // before the viewer agreed to a consent that named the banner (KeyConsent), whatever the profile says.
        LiveTvBanner.Ids asked = LiveTvBanner.ids(config.get(ConfigKeys.LIVE_TV_BANNER),
                config.get(ConfigKeys.LIVE_TV_PACKAGE));
        bannerIds = KeyConsent.mayReadBanner(asked != null, KeyConsent.agreedBanner(this)) ? asked : null;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        if (bannerIds != null) {
            info.eventTypes |= AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
            info.packageNames = new String[]{config.get(ConfigKeys.LIVE_TV_PACKAGE)};
            info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            // One event per half second is enough to catch a banner; a channel change sends several.
            info.notificationTimeout = 500;
            setServiceInfo(info);
        } else if ((info.eventTypes & AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) != 0) {
            // The key was taken out while the helper runs: no more events, and no station still waiting.
            handler.removeCallbacks(bannerSettled);
            info.eventTypes &= ~AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
            info.packageNames = null;
            info.flags &= ~AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            info.notificationTimeout = 0;
            setServiceInfo(info);
        }
    }

    /** The first text among the views with this id in the window, trimmed; null for none. */
    private static String text(AccessibilityNodeInfo root, String viewId) {
        String found = null;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(viewId)) {
            CharSequence t = n.getText();
            if (found == null && t != null && t.toString().trim().length() > 0) found = t.toString().trim();
            n.recycle();
        }
        return found;
    }

    /** Off the main thread: the channel table is read. A banner that names no known station is dropped. */
    private void recordStation(String number, String name) {
        records.execute(() -> {
            // shortcut: reads the whole channel table per watched station; cache it if a zap ever shows in a trace.
            TvChannels.Channel c = LiveTvBanner.match(number, name, TvChannels.list(this));
            if (c != null) RecentTv.record(this, RecentTv.CHANNEL, String.valueOf(c.id));
        });
    }

    private boolean isInputKey(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_TV || keyCode == KeyEvent.KEYCODE_TV_INPUT) return true;
        for (int code : inputKeycodes) if (keyCode == code) return true;
        return false;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (RemoteKeys.handle(this, event, consumeVolumeKeys)) return true;
        if (!isInputKey(event.getKeyCode())) return false;
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
            try {
                startActivity(new Intent(ACTION_VIEW_INPUTS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException ignored) {
            }
        }
        return true;
    }

    @Override
    public void onDestroy() {
        UserSettings.removeListener(reload);
        state().unregisterOnSharedPreferenceChangeListener(consent);
        handler.removeCallbacksAndMessages(null);
        records.shutdown();
        if (gamepads != null) gamepads.stop();
        if (consumeVolumeKeys) VolumeKeys.stop();
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (bannerIds == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        String name = text(root, bannerIds.name);
        String number = name == null ? null : text(root, bannerIds.number);
        root.recycle();
        if (name == null) return;
        String seen = number + "\n" + name;
        long now = SystemClock.uptimeMillis();
        boolean fresh = LiveTvBanner.fresh(seen, bannerSeen, now - bannerSeenAt);
        bannerSeen = seen;
        bannerSeenAt = now;
        if (!fresh) return;
        handler.removeCallbacks(bannerSettled);
        bannerSettled = () -> recordStation(number, name);
        handler.postDelayed(bannerSettled, BANNER_SETTLE_MS);
    }

    @Override
    public void onInterrupt() {
    }
}
