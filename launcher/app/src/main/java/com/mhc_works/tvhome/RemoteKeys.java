package com.mhc_works.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.tv.TvContract;
import android.media.tv.TvInputManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.provider.Settings;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;

/**
 * Remote buttons that only the stock launcher answered, for InputKeyService and HomeKeyService: app_keys
 * (config.xml or a theme) maps a keycode to the app it opens, as "190:com.google.android.youtube.tv" or
 * "KEYCODE_BUTTON_3:com.google.android.youtube.tv", or a scancode as "scan:490:com.wbd.hbomax". A "hold:"
 * prefix makes an entry the long-press action instead: "hold:KEYCODE_BUTTON_8:org.xbmc.kodi" opens Kodi when
 * that button is held for HOLD_MS, while the unprefixed entry still opens on a tap; "hold:scan:490:..." does
 * the same for a scancode. One set of maps for both services; whichever filters the key first consumes it.
 * A target of "input:<input id>" switches to that TV input (an HDMI port) instead of opening an app, a target
 * of "inputs" opens the input switcher, for a remote whose source button sends a key Android does not map, and
 * one of the action words (back, home, recents, mute, sleep, screensaver, settings, quicksettings, wifi, launcher,
 * lastapps, prevapp) does that action. A "double:" prefix is the action of two quick presses of the App button.
 */
final class RemoteKeys {

    /** How long a button is held before its "hold:" entry wins (Android's long-press timeout). */
    static final long HOLD_MS = 500;

    /** The app_keys target that opens the input switcher, as "scan:365:inputs". */
    static final String INPUTS = "inputs";

    /** How long the Apps tab waits after its key, so it lands after an app the firmware opens for the same key. */
    private static final long APPS_DELAY_MS = 400;

    /** The app_keys target that opens the Apps tab, as "scan:801:apps". */
    static final String APPS = "apps";

    /** How long the first press of a button with a "double:" entry waits for a second one (the Apps tab delay). */
    static final long DOUBLE_MS = APPS_DELAY_MS;

    /** Pre-compiled regex patterns to avoid re-compiling Patterns on every entry during key parsing. */
    private static final Pattern NUMERIC_KEY = Pattern.compile("[0-9]{1,6}");
    private static final Pattern KEYCODE_KEY = Pattern.compile("KEYCODE_[A-Z0-9_]+");

    private RemoteKeys() { }

    /** keycode -> package, with key names resolved by Android. */
    static Map<Integer, String> parseAppKeys(Iterable<String> entries) {
        return parseAppKeys(entries, KeyEvent::keyCodeFromString);
    }

    /**
     * keycode -> package. The key is a number or a KEYCODE_ name (resolved by {@code names}; 0, KEYCODE_UNKNOWN,
     * means it isn't one). Entries without a colon, with an unknown key or with no package are skipped; for a
     * keycode listed twice the last entry wins.
     */
    static Map<Integer, String> parseAppKeys(Iterable<String> entries, ToIntFunction<String> names) {
        Map<Integer, String> keys = new HashMap<>();
        for (String entry : entries) {
            if (entry == null) continue;
            String[] parts = entry.split(":", 2);
            if (parts.length != 2 || parts[1].trim().isEmpty()) continue;
            String key = parts[0].trim();
            int code;
            if (NUMERIC_KEY.matcher(key).matches()) {
                code = Integer.parseInt(key);
            } else if (KEYCODE_KEY.matcher(key).matches()) {
                code = names.applyAsInt(key);   // keyCodeFromString takes digits only from API 29, names always
            } else {
                continue;
            }
            if (code > 0) keys.put(code, parts[1].trim());
        }
        return keys;
    }

    /**
     * Whether the TV's firmware opens an app by itself for this scancode even when a helper took the key: the
     * Philips TA5's Netflix, YouTube and Prime Video buttons.
     */
    private static boolean firmwareLaunchesApp(int scanCode) {
        return -scanCode == KeyMappings.NETFLIX_BUTTON || -scanCode == KeyMappings.YOUTUBE_BUTTON
                || -scanCode == KeyMappings.PRIME_BUTTON;
    }

    /**
     * How long to hold an action back so it lands after what the firmware starts for the same key (the TA5 opens its
     * app list a moment after the App button, which closes a panel opened before it). The Apps tab itself survives it.
     */
    static long delayFor(int scanCode, String target) {
        if (firmwareLaunchesApp(scanCode)) return APPS_DELAY_MS;
        return -scanCode == KeyMappings.APP_BUTTON && !APPS.equals(target) ? APPS_DELAY_MS : 0;
    }

    /** The app_keys target a button has, the scancode entry before the keycode one; null for none. */
    static String chosen(Iterable<String> entries, int scanCode, int keyCode) {
        String target = parseAppScancodes(entries).get(scanCode);
        return target != null ? target : parseAppKeys(entries).get(keyCode);
    }

    /** keycode -> package from the "hold:" entries; the rest of each entry reads as it does in parseAppKeys. */
    static Map<Integer, String> parseHoldAppKeys(Iterable<String> entries, ToIntFunction<String> names) {
        return parseAppKeys(prefixed(entries, "hold:"), names);
    }

    /**
     * Applies the key_filter choice (config.xml or a theme): when false the service drops
     * FLAG_REQUEST_FILTER_KEY_EVENTS at runtime, so it stays enabled for nothing but stops filtering.
     * Some firmware (TCL Google TV on Android 12) drops key auto-repeat once ANY service filters keys:
     * long-pressing volume then steps once per press. Filtering can only be skipped while the service
     * runs, since the flag is also declared in the manifest metadata.
     */
    static void applyKeyFilter(AccessibilityService service, boolean keyFilter) {
        if (keyFilter) return;
        AccessibilityServiceInfo info = service.getServiceInfo();
        if (info == null) return;
        info.flags &= ~AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        service.setServiceInfo(info);
    }

    /**
     * scancode -> package, from the "scan:490:com.wbd.hbomax" entries of the same list. For remotes that send
     * several app buttons as one keycode and tell them apart by scancode (Sony BRAVIA: YouTube, Prime Video and
     * Disney+ are all keycode 196, scancodes 485, 490 and 491). Find it with `getevent -lt` while pressing the
     * button: the EV_KEY code, in hex. Other entries are skipped; for a scancode listed twice the last entry wins.
     */
    static Map<Integer, String> parseAppScancodes(Iterable<String> entries) {
        Map<Integer, String> keys = new HashMap<>();
        for (String entry : entries) {
            if (entry == null) continue;
            String[] parts = entry.split(":", 3);
            if (parts.length != 3 || !parts[0].trim().equals("scan") || parts[2].trim().isEmpty()) continue;
            String code = parts[1].trim();
            if (!NUMERIC_KEY.matcher(code).matches()) continue;
            int scan = Integer.parseInt(code);
            if (scan > 0) keys.put(scan, parts[2].trim());
        }
        return keys;
    }

    /** scancode -> package from the "hold:scan:..." entries; the rest reads as it does in parseAppScancodes. */
    static Map<Integer, String> parseHoldAppScancodes(Iterable<String> entries) {
        return parseAppScancodes(prefixed(entries, "hold:"));
    }

    /**
     * scancode -> target from the "double:scan:801:prevapp" entries: the action of two quick presses. Only the App
     * button (scancode 801) has one; the rest reads as it does in parseAppScancodes.
     */
    static Map<Integer, String> parseDoubleAppScancodes(Iterable<String> entries) {
        Map<Integer, String> doubles = new HashMap<>();
        for (Map.Entry<Integer, String> e : parseAppScancodes(prefixed(entries, "double:")).entrySet()) {
            if (-e.getKey() == KeyMappings.APP_BUTTON) doubles.put(e.getKey(), e.getValue());
        }
        return doubles;
    }


    /** The entries that start with the prefix, without it. */
    static List<String> prefixed(Iterable<String> entries, String prefix) {
        List<String> out = new ArrayList<>();
        for (String entry : entries) {
            if (entry == null) continue;
            String text = entry.trim();
            if (text.startsWith(prefix)) out.add(text.substring(prefix.length()).trim());
        }
        return out;
    }

    private static Handler handler;

    /** One handler for every delayed action, so a pending tap can be cancelled. */
    private static Handler mainHandler() {
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        return handler;
    }

    private static final KeyDispatch.Scheduler MAIN = new KeyDispatch.Scheduler() {
        @Override public void postDelayed(Runnable task, long delayMs) {
            mainHandler().postDelayed(task, delayMs);
        }

        @Override public void remove(Runnable task) {
            mainHandler().removeCallbacks(task);
        }
    };

    /** The one dispatch both key services share, so the dedupe and the waiting tap are seen by both. */
    private static final KeyDispatch DISPATCH = new KeyDispatch(MAIN);

    /** The scancode the App button of the shipped remote has; every entry and Settings row speaks of it. */
    private static final int SHIPPED_APP_SCAN = -KeyMappings.APP_BUTTON;

    /** The scancode this TV's remote sends for the App button (app_button_scancode). */
    private static volatile int appScan = SHIPPED_APP_SCAN;

    /** The key's scancode, this remote's App button read as the shipped one: one set of entries fits every remote. */
    static int scanOf(KeyEvent event) {
        return scanOf(event.getScanCode(), appScan);
    }

    static int scanOf(int scanCode, int appButtonScancode) {
        return scanCode == appButtonScancode ? SHIPPED_APP_SCAN : scanCode;
    }

    /** Hands the app_keys entries to the shared dispatch, key names resolved by Android. */
    static void reloadDispatch(List<String> entries, int appButtonScancode) {
        appScan = appButtonScancode;
        DISPATCH.reload(entries, KeyEvent::keyCodeFromString);
    }

    /** For a key service: key capture, volume keys if on, then app_keys; false leaves the key to its fallbacks. */
    static boolean handle(Context ctx, KeyEvent event, boolean volumeKeys) {
        return handle(ctx, event, volumeKeys, () -> { });
    }

    /** As above; {@code afterCapture} runs once capture has let the key through (the power-on step). */
    static boolean handle(Context ctx, KeyEvent event, boolean volumeKeys, Runnable afterCapture) {
        KeyDispatch.Press press = new KeyDispatch.Press(event.getAction() == KeyEvent.ACTION_UP, event.getKeyCode(),
                scanOf(event), event.getEventTime(), event.getDownTime(), event.isCanceled());
        KeyDispatch.Intercept intercept = new KeyDispatch.Intercept() {
            @Override public boolean capture() {
                return KeyCapture.offer(event);
            }

            @Override public boolean volume() {
                afterCapture.run();
                return volumeKeys && VolumeKeys.handle(ctx, event);
            }
        };
        return DISPATCH.handle(press, ctx.getClass().getSimpleName(), (target, log) -> {
            Log.d("TvHome.Keys", log);
            launch(ctx, target);
        }, intercept);
    }

    /** The TV input id of an "input:<id>" target, e.g. "input:com.tcl.tvinput/.passthroughinput.TvPassThroughService/HW1413743104"; null for a package. */
    static String inputId(String target) {
        if (target == null || !target.startsWith("input:")) return null;
        String id = target.substring("input:".length()).trim();
        return id.isEmpty() ? null : id;
    }

    /**
     * The accessibility global action for an action word, or 0 when the target is something else. "sleep" is
     * GLOBAL_ACTION_LOCK_SCREEN, which puts a TV in standby (as the Sleep Timer add-on does); Android has it from 28.
     */
    static int globalAction(String target, int sdk) {
        switch (target) {
            case "back": return AccessibilityService.GLOBAL_ACTION_BACK;
            case "home": return AccessibilityService.GLOBAL_ACTION_HOME;
            case "recents": return AccessibilityService.GLOBAL_ACTION_RECENTS;
            case "sleep": return sdk >= 28 ? AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN : 0;
            default: return 0;
        }
    }

    /** Whether a target is an action word rather than an app or an input. A package name always has a dot. */
    static boolean isAction(String target) {
        switch (target) {
            case "back": case "home": case "recents": case "mute": case "sleep":
            case "screensaver": case "settings": case "wifi": case "apps": case "quicksettings": case "launcher":
            case "lastapps": case "prevapp":
                return true;
            default:
                return false;
        }
    }

    /** Runs an action word; false for an app or an input. Needs no permission the launcher does not already have. */
    private static boolean runAction(Context ctx, String target) {
        if (!isAction(target)) return false;
        int global = globalAction(target, Build.VERSION.SDK_INT);
        if (global != 0) {
            if (ctx instanceof AccessibilityService) ((AccessibilityService) ctx).performGlobalAction(global);
            return true;
        }
        switch (target) {
            case "mute":
                // The media stream a TV plays everything on, with its own volume bar, as a remote's mute button would.
                AudioManager audio = ctx.getSystemService(AudioManager.class);
                if (audio != null) audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI);
                break;
            case "screensaver":
                // The screensaver chosen in the TV's settings, through the system's "start now" shortcut; the
                // launcher's own clock where the firmware has no such shortcut.
                Intent dream = new Intent(Intent.ACTION_MAIN)
                        .setClassName("com.android.systemui", "com.android.systemui.Somnambulator");
                if (ctx.getPackageManager().resolveActivity(dream, 0) == null) dream = new Intent(ctx, ClockActivity.class);
                start(ctx, dream);
                break;
            case "settings":
                start(ctx, SystemSettings.intent(ctx, Settings.ACTION_SETTINGS));
                break;
            case "wifi":
                start(ctx, SystemSettings.intent(ctx, Settings.ACTION_WIFI_SETTINGS));
                break;
            case "quicksettings":
                start(ctx, new Intent(ctx, QuickSettingsActivity.class));
                break;
            case "launcher":
                start(ctx, new Intent(ctx, MainActivity.class).setAction(MainActivity.ACTION_LAUNCHER_SETTINGS));
                break;
            case "lastapps":
                LastAppsAction.panel(ctx);
                break;
            case "prevapp":
                LastAppsAction.previous(ctx);
                break;
            case "apps":
                // Home on its Apps tab, as Google TV's app-list button does.
                Intent apps = new Intent(ctx, MainActivity.class).setAction(MainActivity.ACTION_SHOW_APPS);
                start(ctx, apps);
                break;
            default:
                break;   // "sleep" below Android 9: consumed, nothing to do
        }
        return true;
    }

    private static void start(Context ctx, Intent intent) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException ignored) {
        }
    }

    /** Opens an app from a remote button: its TV entry if it has one, else its phone entry. An "input:<id>" target
     *  switches to that TV input (an HDMI port) instead, and an action word runs that action. */
    static void launch(Context ctx, String pkg) {
        if (pkg == null) return;
        if (runAction(ctx, pkg)) return;
        if (INPUTS.equals(pkg)) {
            // This launcher's own Inputs menu, as InputsRequestActivity opens it: addressed to Home directly, so a
            // vendor input picker that also answers VIEW_INPUTS never turns it into a chooser.
            try {
                ctx.startActivity(new Intent(ctx, MainActivity.class).setAction(MainActivity.ACTION_VIEW_INPUTS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException ignored) {
            }
            return;
        }
        String inputId = inputId(pkg);
        if (inputId != null) {
            // An input the TV no longer has, or one it cannot be asked about, does nothing rather than something else.
            try {
                TvInputManager tim = (TvInputManager) ctx.getSystemService(Context.TV_INPUT_SERVICE);
                if (tim == null || tim.getTvInputInfo(inputId) == null) return;
            } catch (RuntimeException unknown) {
                Log.w("TvHome.RemoteKeys", "Could not look up input " + inputId, unknown);
                return;
            }
            // The same passthrough URI the Inputs menu opens, which the Live TV app handles.
            Intent view = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(TvContract.buildChannelUriForPassthroughInput(inputId),
                            "vnd.android.cursor.item/channel")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(view);
            } catch (ActivityNotFoundException ignored) {
            }
            return;
        }
        Intent open = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (open == null) open = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (open == null) return;
        try {
            ctx.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException ignored) {
        }
    }
}
