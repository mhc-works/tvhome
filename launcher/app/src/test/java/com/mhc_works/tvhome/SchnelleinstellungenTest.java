package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class SchnelleinstellungenTest {
    private static List<Schnelleinstellungen.Id> ids(Schnelleinstellungen.Panel panel) {
        List<Schnelleinstellungen.Id> out = new ArrayList<>();
        for (Schnelleinstellungen.Tile t : panel.tiles) out.add(t.id);
        return out;
    }

    @Test public void tilesComeInTheOwnersOrder() {
        Schnelleinstellungen.Panel p = Schnelleinstellungen.build(state(true, false));
        assertEquals(java.util.Arrays.asList(
                Schnelleinstellungen.Id.SOURCES, Schnelleinstellungen.Id.WIFI, Schnelleinstellungen.Id.PICTURE,
                Schnelleinstellungen.Id.SOUND, Schnelleinstellungen.Id.GOOGLE_HOME,
                Schnelleinstellungen.Id.SLEEP_TIMER, Schnelleinstellungen.Id.ACCESSIBILITY,
                Schnelleinstellungen.Id.LAUNCHER), ids(p));
    }

    @Test public void googleHomeOnlyWhenInstalled() {
        Schnelleinstellungen.Panel p = Schnelleinstellungen.build(state(false, false));
        assertFalse(ids(p).contains(Schnelleinstellungen.Id.GOOGLE_HOME));
        assertEquals(7, p.tiles.size());
        assertEquals(Schnelleinstellungen.Id.SOUND, p.tiles.get(3).id);
        assertEquals(Schnelleinstellungen.Id.SLEEP_TIMER, p.tiles.get(4).id);
    }

    @Test public void googleHomeOpensItsApp() {
        for (Schnelleinstellungen.Tile t : Schnelleinstellungen.build(state(true, false)).tiles) {
            if (t.id != Schnelleinstellungen.Id.GOOGLE_HOME) continue;
            assertEquals(Schnelleinstellungen.Target.Kind.APP, t.target.kind);
            assertEquals(Schnelleinstellungen.GOOGLE_HOME_PACKAGE, t.target.pkg);
            return;
        }
        fail("no Google Home tile");
    }

    @Test public void everyTileAndTheGearHaveATarget() {
        for (boolean home : new boolean[] {false, true}) {
            Schnelleinstellungen.Panel p = Schnelleinstellungen.build(state(home, true));
            for (Schnelleinstellungen.Tile t : p.tiles) assertHasTarget(t.target);
            assertHasTarget(p.allSettings);
            assertHasTarget(p.vpnEntry.target);
        }
    }

    private static void assertHasTarget(Schnelleinstellungen.Target target) {
        assertNotNull(target);
        switch (target.kind) {
            case ACTIONS: case KEY_CONSENT: assertFalse(target.actions.isEmpty()); break;
            case APP: assertNotNull(target.pkg); break;
            default: break;
        }
    }

    @Test public void systemPagesFallBackToTheTvSettings() {
        for (Schnelleinstellungen.Tile t : Schnelleinstellungen.build(state(false, false)).tiles) {
            if (t.target.kind != Schnelleinstellungen.Target.Kind.ACTIONS) continue;
            assertEquals(t.id.name(), "android.settings.SETTINGS",
                    t.target.actions.get(t.target.actions.size() - 1));
        }
    }

    @Test public void theAccessibilityTileGoesThroughTheKeyConsent() {
        for (Schnelleinstellungen.Tile t : Schnelleinstellungen.build(state(false, false)).tiles) {
            if (t.id != Schnelleinstellungen.Id.ACCESSIBILITY) continue;
            assertEquals(Schnelleinstellungen.Target.Kind.KEY_CONSENT, t.target.kind);
            assertEquals("android.settings.ACCESSIBILITY_SETTINGS", t.target.actions.get(0));
            return;
        }
        fail("no accessibility tile");
    }

    @Test public void sleepTimerUsesThePhilipsAction() {
        for (Schnelleinstellungen.Tile t : Schnelleinstellungen.build(state(false, false)).tiles)
            if (t.id == Schnelleinstellungen.Id.SLEEP_TIMER)
                assertEquals("android.settings.SLEEP_TIMER_SETTINGS", t.target.actions.get(0));
    }

    @Test public void sourcesOpenTheSystemSourcePicker() {
        Schnelleinstellungen.Tile t = Schnelleinstellungen.build(state(false, false)).tiles.get(0);
        assertEquals(Schnelleinstellungen.Target.Kind.SOURCES, t.target.kind);
        assertEquals("com.android.tv.action.VIEW_INPUTS", t.target.actions.get(0));
    }

    @Test public void launcherTileOpensLauncherSettings() {
        java.util.List<Schnelleinstellungen.Tile> tiles =
                Schnelleinstellungen.build(state(false, false)).tiles;
        assertEquals(Schnelleinstellungen.Target.Kind.LAUNCHER_SETTINGS, tiles.get(tiles.size() - 1).target.kind);
    }

    @Test public void vpnEntryOnlyWhileConnected() {
        assertNull(Schnelleinstellungen.build(state(false, false)).vpnEntry);
        Schnelleinstellungen.Panel p = Schnelleinstellungen.build(state(false, true));
        assertNotNull(p.vpnEntry);
        assertEquals("android.settings.VPN_SETTINGS", p.vpnEntry.target.actions.get(0));
    }

    /** TV firmware like the Philips TA5 has no VPN page, so the system action falls back to the main
     *  settings; with a VPN app configured the entry must open that app, where the VPN is disconnected. */
    @Test public void vpnEntryOpensTheConfiguredVpnApp() {
        Schnelleinstellungen.Panel p = Schnelleinstellungen.build(
                new Schnelleinstellungen.State(false, true, "ch.protonvpn.android"));
        assertEquals(Schnelleinstellungen.Target.Kind.APP, p.vpnEntry.target.kind);
        assertEquals("ch.protonvpn.android", p.vpnEntry.target.pkg);
        assertEquals("android.settings.VPN_SETTINGS", p.vpnEntry.target.actions.get(0));
    }

    private static Schnelleinstellungen.State state(boolean googleHome, boolean vpn) {
        return new Schnelleinstellungen.State(googleHome, vpn, "");
    }
}
