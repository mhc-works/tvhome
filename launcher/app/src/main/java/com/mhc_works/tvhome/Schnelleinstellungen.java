package com.mhc_works.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The Schnelleinstellungen panel as data: device state in, the ordered tiles with their targets out. No Android
 * classes, so the order, "Google Home only when installed" and "every tile has a target" are JVM-tested; the
 * panel (QuickSettingsActivity) only renders this and resolves the targets on the TV.
 *
 * A target lists system actions best first; the view takes the first one that resolves, and every system page
 * ends in the TV's main settings, so a tile never leads nowhere.
 */
final class Schnelleinstellungen {
    static final String GOOGLE_HOME_PACKAGE = "com.google.android.apps.chromecast.app";

    private static final String SETTINGS = "android.settings.SETTINGS";

    private Schnelleinstellungen() {}

    enum Id { SOURCES, WIFI, PICTURE, SOUND, GOOGLE_HOME, SLEEP_TIMER, ACCESSIBILITY, LAUNCHER, VPN }

    static final class Target {
        enum Kind {
            /** The first resolvable system action. */
            ACTIONS,
            /** The TV's own source picker (the Sources key's); Home's Inputs menu when nothing answers. */
            SOURCES,
            /** The launcher intent of an installed app. */
            APP,
            /** Launcher-Einstellungen, through Home so it rebuilds when they close. */
            LAUNCHER_SETTINGS,
            /** The accessibility page, after the key services' consent (KeyConsent); the actions when it has none. */
            KEY_CONSENT
        }

        final Kind kind;
        final List<String> actions;
        final String pkg;

        private Target(Kind kind, List<String> actions, String pkg) {
            this.kind = kind;
            this.actions = Collections.unmodifiableList(actions);
            this.pkg = pkg;
        }

        /** Opens the app pkg; when it is not installed, the first of these actions (best first) that answers. */
        static Target app(String pkg, List<String> fallbackActions) {
            return new Target(Kind.APP, new ArrayList<>(fallbackActions), pkg);
        }

        /** These actions best first, then the TV's main settings. */
        static Target page(String... actions) {
            List<String> list = new ArrayList<>(Arrays.asList(actions));
            if (!list.contains(SETTINGS)) list.add(SETTINGS);
            return new Target(Kind.ACTIONS, list, null);
        }
    }

    static final class Tile {
        final Id id;
        final Target target;

        Tile(Id id, Target target) {
            this.id = id;
            this.target = target;
        }
    }

    /** What the model needs to know about the TV. */
    static final class State {
        final boolean googleHomeInstalled;
        final boolean vpnConnected;
        /** The package of the configured VPN app (vpn_app); empty when none is. */
        final String vpnApp;

        State(boolean googleHomeInstalled, boolean vpnConnected, String vpnApp) {
            this.googleHomeInstalled = googleHomeInstalled;
            this.vpnConnected = vpnConnected;
            this.vpnApp = vpnApp;
        }
    }

    static final class Panel {
        final List<Tile> tiles;
        /** The "Alle Einstellungen" gear. */
        final Target allSettings;
        /** The notification-style entry under the tiles; null unless a VPN is connected. The slot the VPN ticket
         *  styles; its target is the system VPN page. */
        final Tile vpnEntry;

        Panel(List<Tile> tiles, Target allSettings, Tile vpnEntry) {
            this.tiles = Collections.unmodifiableList(tiles);
            this.allSettings = allSettings;
            this.vpnEntry = vpnEntry;
        }
    }

    static Panel build(State state) {
        List<Tile> tiles = new ArrayList<>();
        tiles.add(new Tile(Id.SOURCES, new Target(Target.Kind.SOURCES,
                Collections.singletonList("com.android.tv.action.VIEW_INPUTS"), null)));
        tiles.add(new Tile(Id.WIFI, Target.page("android.settings.WIFI_SETTINGS")));
        tiles.add(new Tile(Id.PICTURE, Target.page("android.settings.DISPLAY_SETTINGS")));
        // TPV's own sound page first (TA5: SoundActivity); the standard one is Android's display-and-sound.
        tiles.add(new Tile(Id.SOUND, Target.page("android.settings.TPV_SOUND_SETTINGS", "android.settings.SOUND_SETTINGS")));
        if (state.googleHomeInstalled) {
            tiles.add(new Tile(Id.GOOGLE_HOME, new Target(Target.Kind.APP, Collections.<String>emptyList(), GOOGLE_HOME_PACKAGE)));
        }
        // Android has no standard action: Philips' settings answer this one (TA5: SleepTimerActivity).
        tiles.add(new Tile(Id.SLEEP_TIMER, Target.page("android.settings.SLEEP_TIMER_SETTINGS")));
        tiles.add(new Tile(Id.ACCESSIBILITY, new Target(Target.Kind.KEY_CONSENT,
                Target.page("android.settings.ACCESSIBILITY_SETTINGS").actions, null)));
        tiles.add(new Tile(Id.LAUNCHER, new Target(Target.Kind.LAUNCHER_SETTINGS, Collections.<String>emptyList(), null)));
        // Many TVs (Philips TA5) have no VPN page in their settings, so the action falls through to the main
        // settings: with a VPN app configured the entry opens that app, which is where the VPN is disconnected.
        Target vpnPage = Target.page("android.settings.VPN_SETTINGS");
        Target vpnTarget = state.vpnApp.isEmpty() ? vpnPage : Target.app(state.vpnApp, vpnPage.actions);
        Tile vpn = state.vpnConnected ? new Tile(Id.VPN, vpnTarget) : null;
        return new Panel(tiles, Target.page(SETTINGS), vpn);
    }
}
