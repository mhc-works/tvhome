package com.mhc_works.tvhome;

import android.accessibilityservice.AccessibilityService;
import java.util.Arrays;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RemoteKeysTest {
    // Key names resolved by a stand-in: android.view.KeyEvent isn't available in JVM tests.
    private static int keyCode(String name) {
        if (name.equals("KEYCODE_BUTTON_3")) return 190;
        if (name.equals("KEYCODE_BUTTON_8")) return 195;
        return 0;
    }

    private static Map<Integer, String> parse(String... entries) {
        return RemoteKeys.parseAppKeys(Arrays.asList(entries), RemoteKeysTest::keyCode);
    }

    private static Map<Integer, String> parseHold(String... entries) {
        return RemoteKeys.parseHoldAppKeys(Arrays.asList(entries), RemoteKeysTest::keyCode);
    }

    @Test public void aRemotesAppButtonReadsAsTheShippedOne() {
        assertEquals(801, RemoteKeys.scanOf(580, 580));
        assertEquals(801, RemoteKeys.scanOf(801, 801));
        assertEquals(138, RemoteKeys.scanOf(138, 580));
        // The TA5 default: a remote that sends 580 is left alone.
        assertEquals(580, RemoteKeys.scanOf(580, 801));
        // A real 801 on a remote whose App button is 580 still reads as 801: the two cannot be told apart.
        assertEquals(801, RemoteKeys.scanOf(801, 580));
    }

    @Test public void keyNamesWorkLikeNumbers() {
        Map<Integer, String> keys = parse("KEYCODE_BUTTON_3:com.google.android.youtube.tv", "KEYCODE_NOT_A_KEY:a.b");
        assertEquals(1, keys.size());
        assertEquals("com.google.android.youtube.tv", keys.get(190));
    }

    @Test public void keycodeAndPackage() {
        Map<Integer, String> keys = parse(
                "190:com.google.android.youtube.tv", " 193 : com.netflix.ninja ");
        assertEquals(2, keys.size());
        assertEquals("com.google.android.youtube.tv", keys.get(190));
        assertEquals("com.netflix.ninja", keys.get(193));
    }

    @Test public void badEntriesAreSkipped() {
        Map<Integer, String> keys = parse(
                "com.google.android.youtube.tv", "youtube:com.google.android.youtube.tv", "190:", "");
        assertTrue(keys.isEmpty());
    }

    @Test public void theLastEntryForAKeycodeWins() {
        Map<Integer, String> keys = parse("190:a.b", "190:c.d");
        assertEquals("c.d", keys.get(190));
    }

    @Test public void scancodeEntries() {
        java.util.List<String> entries = Arrays.asList(
                "scan:490:com.wbd.hbomax", " scan : 491 : a.b ", "scan:x:a.b", "scan:12:", "190:c.d", "scan:491:e.f");
        Map<Integer, String> scans = RemoteKeys.parseAppScancodes(entries);
        assertEquals(2, scans.size());
        assertEquals("com.wbd.hbomax", scans.get(490));
        assertEquals("e.f", scans.get(491));
        // and the keycode parser leaves scancode entries alone
        assertEquals(1, parse(entries.toArray(new String[0])).size());
    }
    @Test public void inputTargets() {
        String hdmi = "com.tcl.tvinput/.passthroughinput.TvPassThroughService/HW1413743104";
        Map<Integer, String> keys = parse("4062:input:" + hdmi);
        assertEquals(hdmi, RemoteKeys.inputId(keys.get(4062)));
        assertEquals(hdmi, RemoteKeys.inputId(RemoteKeys.parseAppScancodes(
                java.util.Arrays.asList("scan:586:input:" + hdmi)).get(586)));
        assertEquals(null, RemoteKeys.inputId("com.netflix.ninja"));
        assertEquals(null, RemoteKeys.inputId("input: "));
    }

    @Test public void holdEntriesGetTheirOwnMap() {
        Map<Integer, String> holds = parseHold(
                "hold:KEYCODE_BUTTON_8:org.xbmc.kodi", " hold:190:a.b ", "hold:KEYCODE_NOT_A_KEY:x.y",
                "hold:195:", "190:c.d", "hold:scan:490:d.e", "hold:");
        assertEquals(2, holds.size());
        assertEquals("org.xbmc.kodi", holds.get(195));
        assertEquals("a.b", holds.get(190));
        // the normal parser leaves hold entries alone
        assertTrue(parse("hold:190:a.b").isEmpty());
    }

    @Test public void holdScancodeEntries() {
        Map<Integer, String> scans = RemoteKeys.parseHoldAppScancodes(Arrays.asList(
                "hold:scan:490:com.wbd.hbomax", "hold:scan:491:", "hold:190:a.b", "scan:492:c.d"));
        assertEquals(1, scans.size());
        assertEquals("com.wbd.hbomax", scans.get(490));
    }

    @Test public void inputsTargetKeptForAScancode() {
        Map<Integer, String> scans = RemoteKeys.parseAppScancodes(Arrays.asList("scan:365:inputs"));
        assertEquals(RemoteKeys.INPUTS, scans.get(365));
        assertNull(RemoteKeys.inputId(RemoteKeys.INPUTS));
    }

    @Test public void actionWordsAreTargets() {
        Map<Integer, String> keys = parse("190:mute", "KEYCODE_BUTTON_8:screensaver");
        assertEquals("mute", keys.get(190));
        assertEquals("screensaver", keys.get(195));
        assertEquals("sleep", parseHold("hold:190:sleep").get(190));
        for (String word : new String[] {"back", "home", "recents", "mute", "sleep", "screensaver", "settings", "wifi",
                "quicksettings", "launcher", "lastapps", "prevapp"}) {
            assertTrue(word, RemoteKeys.isAction(word));
        }
        assertFalse(RemoteKeys.isAction("com.netflix.ninja"));
        assertFalse(RemoteKeys.isAction("input:com.tcl.tvinput/.passthroughinput.TvPassThroughService/HW1"));
        assertFalse(RemoteKeys.isAction("Mute"));
    }

    @Test public void globalActions() {
        assertEquals(AccessibilityService.GLOBAL_ACTION_BACK, RemoteKeys.globalAction("back", 26));
        assertEquals(AccessibilityService.GLOBAL_ACTION_HOME, RemoteKeys.globalAction("home", 26));
        assertEquals(AccessibilityService.GLOBAL_ACTION_RECENTS, RemoteKeys.globalAction("recents", 26));
        assertEquals(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, RemoteKeys.globalAction("sleep", 28));
        // No lock-screen action before Android 9: the key is consumed and nothing happens.
        assertEquals(0, RemoteKeys.globalAction("sleep", 27));
        assertEquals(0, RemoteKeys.globalAction("mute", 34));
        assertEquals(0, RemoteKeys.globalAction("com.netflix.ninja", 34));
    }

    @Test public void chosenPrefersTheScancodeEntryOverTheKeycodeOne() {
        java.util.List<String> entries = Arrays.asList("190:com.example.key", "scan:772:launcher", "191:quicksettings");
        assertEquals("launcher", RemoteKeys.chosen(entries, 772, 190));
        assertEquals("com.example.key", RemoteKeys.chosen(entries, 5, 190));
        assertEquals("quicksettings", RemoteKeys.chosen(entries, 0, 191));
        assertNull(RemoteKeys.chosen(entries, 0, 99));
    }

    @Test public void doubleEntriesAreReadForTheAppButtonScancodeOnly() {
        Map<Integer, String> doubles = RemoteKeys.parseDoubleAppScancodes(Arrays.asList("scan:801:apps",
                " double:scan:801:prevapp ", "double:scan:490:wifi", "double:190:mute", "hold:scan:801:lastapps",
                "double:scan:801:"));
        assertEquals(1, doubles.size());
        assertEquals("prevapp", doubles.get(801));
        assertTrue(RemoteKeys.parseDoubleAppScancodes(Arrays.asList("scan:801:apps")).isEmpty());
        // Neither the tap nor the hold parsers read a double entry.
        assertTrue(RemoteKeys.parseAppScancodes(Arrays.asList("double:scan:801:prevapp")).isEmpty());
        assertTrue(RemoteKeys.parseHoldAppScancodes(Arrays.asList("double:scan:801:prevapp")).isEmpty());
    }
}
