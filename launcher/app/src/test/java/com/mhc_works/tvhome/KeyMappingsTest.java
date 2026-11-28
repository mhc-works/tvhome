package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class KeyMappingsTest {
    private static final int[] FORMS = KeyMappings.settingsForms(new int[]{141}, new int[]{83});
    private static final KeyMappings.Mapping QUICK = m(-141, KeyMappings.Action.QUICKSETTINGS, null);

    private static List<KeyMappings.Mapping> from(List<String> apps, int[] inputs, boolean panel) {
        return KeyMappings.from(apps, inputs, FORMS, panel, name -> name.equals("KEYCODE_BUTTON_3") ? 190 : 0);
    }

    private static List<KeyMappings.Mapping> from(String... apps) {
        return from(Arrays.asList(apps), new int[0], true);
    }

    private static List<String> appKeys(List<KeyMappings.Mapping> list, boolean panel) {
        return KeyMappings.appKeys(list, Collections.<KeyMappings.Mapping>emptyList(), FORMS, panel);
    }

    private static KeyMappings.Mapping m(int code, KeyMappings.Action action, String pkg) {
        return new KeyMappings.Mapping(code, action, pkg);
    }

    @Test public void theSettingsButtonIsAlwaysThereWithItsDefault() {
        assertEquals(Collections.singletonList(QUICK), from());
        assertEquals(Collections.singletonList(m(-141, KeyMappings.Action.SETTINGS, null)),
                from(Collections.<String>emptyList(), new int[0], false));
    }

    @Test public void readsEveryKindOfTarget() {
        List<KeyMappings.Mapping> list = from("KEYCODE_BUTTON_3:com.example.tube", "scan:365:inputs",
                "scan:772:input:com.tv/.Hdmi/HW2", "192:wifi", "193:launcher", "194:back", "195:sleep", "197:mute",
                "198:screensaver", "199:recents", "200:home", "201:settings", "202:quicksettings");
        assertEquals(Arrays.asList(QUICK,
                m(190, KeyMappings.Action.APP, "com.example.tube"), m(192, KeyMappings.Action.WIFI, null),
                m(193, KeyMappings.Action.LAUNCHER, null), m(194, KeyMappings.Action.BACK, null),
                m(195, KeyMappings.Action.SLEEP, null), m(197, KeyMappings.Action.MUTE, null),
                m(198, KeyMappings.Action.SCREENSAVER, null), m(199, KeyMappings.Action.RECENTS, null),
                m(200, KeyMappings.Action.HOME, null), m(201, KeyMappings.Action.SETTINGS, null),
                m(202, KeyMappings.Action.QUICKSETTINGS, null),
                m(-365, KeyMappings.Action.INPUTS, null),
                m(-772, KeyMappings.Action.INPUT, "com.tv/.Hdmi/HW2")), list);
    }

    @Test public void everyActionWordIsOneRemoteKeysRuns() {
        for (KeyMappings.Action a : KeyMappings.Action.values()) {
            if (a.word != null && a != KeyMappings.Action.INPUTS) assertTrue(a.word, RemoteKeys.isAction(a.word));
        }
    }

    @Test public void onlyBackHomeRecentsAndSleepNeedTheHelper() {
        for (KeyMappings.Action a : KeyMappings.Action.values()) {
            boolean helper = a == KeyMappings.Action.BACK || a == KeyMappings.Action.HOME
                    || a == KeyMappings.Action.RECENTS || a == KeyMappings.Action.SLEEP;
            assertEquals(a.toString(), helper, a.needsHelper());
        }
    }

    @Test public void theSettingsButtonIsOneRowWhetherItComesAsScancode141OrKeycode176() {
        List<KeyMappings.Mapping> list = from("176:com.example.tube", "scan:141:wifi");
        assertEquals(Collections.singletonList(m(-141, KeyMappings.Action.APP, "com.example.tube")), list);
        assertEquals(Collections.singletonList(m(-141, KeyMappings.Action.WIFI, null)), from("scan:141:wifi"));
        assertEquals(-141, KeyMappings.canonical(176, FORMS));
        assertEquals(-141, KeyMappings.canonical(83, FORMS));
        assertEquals(190, KeyMappings.canonical(190, FORMS));
    }

    @Test public void theSettingsButtonWritesEveryFormAndNothingAtTheDefault() {
        List<KeyMappings.Mapping> list = Arrays.asList(m(-141, KeyMappings.Action.APP, "a.b"));
        assertEquals(Arrays.asList("scan:141:a.b", "176:a.b", "83:a.b"), appKeys(list, true));
        assertTrue(appKeys(Collections.singletonList(QUICK), true).isEmpty());
        // The default follows settings_key_panel, so a TV that turned it off keeps the TV's settings as its default.
        assertEquals(3, appKeys(Collections.singletonList(QUICK), false).size());
        assertTrue(appKeys(Collections.singletonList(m(-141, KeyMappings.Action.SETTINGS, null)),
                false).isEmpty());
    }

    @Test public void writesAndReadsBackEveryAction() {
        List<KeyMappings.Mapping> list = Arrays.asList(QUICK, m(190, KeyMappings.Action.APP, "a.b"),
                m(-801, KeyMappings.Action.APP, "apps"), m(193, KeyMappings.Action.INPUTS, null),
                m(-490, KeyMappings.Action.INPUT, "com.tv/.Hdmi/HW1"), m(194, KeyMappings.Action.BACK, null),
                m(-12, KeyMappings.Action.LAUNCHER, null));
        List<String> keys = appKeys(list, true);
        assertEquals(Arrays.asList("190:a.b", "scan:801:apps", "193:inputs", "scan:490:input:com.tv/.Hdmi/HW1",
                "194:back", "scan:12:launcher"), keys);
        List<KeyMappings.Mapping> back = from(keys, new int[0], true);
        assertEquals(list.size(), back.size());
        assertTrue(back.containsAll(list));
    }

    @Test public void aKeyInAppKeysBeatsTheLegacyInputKeycodes() {
        List<KeyMappings.Mapping> list = from(Collections.singletonList("193:com.example.tube"), new int[]{193, 194},
                true);
        assertEquals(Arrays.asList(QUICK, m(193, KeyMappings.Action.APP, "com.example.tube"),
                m(194, KeyMappings.Action.INPUTS, null)), list);
    }

    @Test public void putReplacesInPlaceAndAppendsNewKeys() {
        List<KeyMappings.Mapping> list = Arrays.asList(m(1, KeyMappings.Action.INPUTS, null),
                m(2, KeyMappings.Action.APP, "a.b"));
        list = KeyMappings.put(list, m(1, KeyMappings.Action.APP, "c.d"));
        list = KeyMappings.put(list, m(3, KeyMappings.Action.WIFI, null));
        assertEquals(Arrays.asList(m(1, KeyMappings.Action.APP, "c.d"), m(2, KeyMappings.Action.APP, "a.b"),
                m(3, KeyMappings.Action.WIFI, null)), list);
        assertEquals(Arrays.asList(m(1, KeyMappings.Action.APP, "c.d"), m(3, KeyMappings.Action.WIFI, null)),
                KeyMappings.remove(list, 2));
    }

    @Test public void navigationKeysCannotBeCaptured() {
        for (int code : new int[]{0, 3, 4, 19, 20, 21, 22, 23, 24, 25, 26, 66, 160, 164}) {
            assertFalse(String.valueOf(code), KeyMappings.capturable(code));
        }
        assertTrue(KeyMappings.capturable(190));
        assertTrue(KeyMappings.capturable(176));
    }

    @Test public void labels() {
        assertEquals("BUTTON 3 (190)", KeyMappings.label("KEYCODE_BUTTON_3", 190));
        assertEquals("4242", KeyMappings.label("4242", 4242));
        assertEquals("4242", KeyMappings.label(null, 4242));
    }

    @Test public void aKeycodeZeroEventIsCapturedByItsScancode() {
        int button = KeyMappings.buttonOf(0, 801);
        assertEquals(-801, button);
        assertTrue(KeyMappings.capturable(button));
        assertEquals(190, KeyMappings.buttonOf(190, 801));
        assertFalse(KeyMappings.capturable(KeyMappings.buttonOf(0, 0)));
        assertEquals("SCANCODE 801", KeyMappings.label(null, button));
    }

    @Test public void theTa5ScancodeButtonsAreCapturable() {
        for (int scan : new int[]{801, 141, 768, 772, 774, 776}) {
            assertTrue(String.valueOf(scan), KeyMappings.capturable(KeyMappings.buttonOf(0, scan)));
        }
    }

    @Test public void unlistedKeepsOnlyWhatNoRowReads() {
        List<String> entries = Arrays.asList("192:a.b", "scan:801:apps", "hold:KEYCODE_BUTTON_8:org.x",
                " hold:scan:12:c.d", "hold:scan: x:y", "hold:", "scan: x:y", "scan:5:", "KEYCODE_NOPE:z.z");
        assertEquals(Arrays.asList("hold:scan: x:y", "hold:", "scan: x:y", "scan:5:", "KEYCODE_NOPE:z.z"),
                KeyMappings.unlisted(entries, n -> n.equals("KEYCODE_BUTTON_8") ? 196 : 0));
    }

    @Test public void holdEntriesAreReadAsTheirOwnMappings() {
        List<String> entries = Arrays.asList("190:a.b", "hold:190:org.x", "hold:scan:490:wifi", "hold:scan:141:mute",
                "scan:490:c.d");
        assertEquals(Arrays.asList(m(190, KeyMappings.Action.APP, "org.x"), m(-141, KeyMappings.Action.MUTE, null),
                m(-490, KeyMappings.Action.WIFI, null)), KeyMappings.holds(entries, FORMS, n -> 0));
        assertEquals(Collections.emptyList(), KeyMappings.holds(Arrays.asList("190:a.b"), FORMS, n -> 0));
    }

    @Test public void holdsAreWrittenWithThePrefixAndTheSettingsButtonInEveryForm() {
        List<KeyMappings.Mapping> holds = Arrays.asList(m(190, KeyMappings.Action.APP, "org.x"),
                m(-490, KeyMappings.Action.WIFI, null), m(-141, KeyMappings.Action.MUTE, null));
        assertEquals(Arrays.asList("hold:190:org.x", "hold:scan:490:wifi", "hold:scan:141:mute", "hold:176:mute",
                "hold:83:mute"), KeyMappings.holdKeys(holds, FORMS));
    }

    @Test public void aSettingsButtonWithAHoldWritesItsTapToo() {
        List<KeyMappings.Mapping> list = Collections.singletonList(QUICK);
        assertTrue(appKeys(list, true).isEmpty());
        assertEquals(Arrays.asList("scan:141:quicksettings", "176:quicksettings", "83:quicksettings"),
                KeyMappings.appKeys(list, Collections.singletonList(m(-141, KeyMappings.Action.MUTE, null)), FORMS,
                        true));
    }

    @Test public void aHoldOnlyScancodeButtonSurvivesAWriteAndRead() {
        List<KeyMappings.Mapping> holds = Arrays.asList(m(-776, KeyMappings.Action.APP, "com.x"),
                m(-141, KeyMappings.Action.HOME, null), m(190, KeyMappings.Action.INPUT, "com.tv/.Hdmi/HW2"));
        List<KeyMappings.Mapping> read = KeyMappings.holds(KeyMappings.holdKeys(holds, FORMS), FORMS, n -> 0);
        assertEquals(3, read.size());
        assertTrue(read.containsAll(holds));
    }

    @Test public void aButtonWithOnlyAHoldIsStillListed() {
        List<KeyMappings.Mapping> all = Arrays.asList(QUICK, m(190, KeyMappings.Action.APP, "a.b"));
        List<KeyMappings.Mapping> holds = Arrays.asList(m(190, KeyMappings.Action.WIFI, null),
                m(-12, KeyMappings.Action.MUTE, null), m(-141, KeyMappings.Action.HOME, null));
        assertEquals(Collections.singletonList(m(-12, KeyMappings.Action.MUTE, null)),
                KeyMappings.holdOnly(all, holds));
    }

    @Test public void resetIsGreyAtTheDefaultRestoresAShippedButtonAndRemovesTheRest() {
        List<KeyMappings.Mapping> shipped = Arrays.asList(QUICK, m(-801, KeyMappings.Action.APP, "apps"));
        assertEquals(KeyMappings.Reset.NONE, KeyMappings.reset(shipped, QUICK));
        assertEquals(KeyMappings.Reset.RESTORE, KeyMappings.reset(shipped, m(-141, KeyMappings.Action.WIFI, null)));
        assertEquals(KeyMappings.Reset.RESTORE, KeyMappings.reset(shipped, m(-801, KeyMappings.Action.INPUTS, null)));
        assertEquals(KeyMappings.Reset.REMOVE, KeyMappings.reset(shipped, m(192, KeyMappings.Action.APP, "a.b")));
    }

    @Test public void fixedButtonsAreAppThenSettingsAndLearnedOnesLeaveTheListAtTheirDefault() {
        List<KeyMappings.Mapping> shipped = from(Arrays.asList("scan:801:apps"), new int[]{193}, true);
        List<KeyMappings.Mapping> all = from(Arrays.asList("scan:801:back", "scan:141:wifi", "193:inputs", "194:home"),
                new int[]{193}, true);
        assertEquals(Arrays.asList(m(-801, KeyMappings.Action.APP, "apps"), QUICK),
                KeyMappings.shippedButtons(shipped, shipped));
        assertEquals(Arrays.asList(m(-801, KeyMappings.Action.BACK, null), m(-141, KeyMappings.Action.WIFI, null)),
                KeyMappings.shippedButtons(all, shipped));
        // 193 is back at what config.xml ships, so it is not listed; 801 and Settings are fixed, never learned.
        assertEquals(Collections.singletonList(m(194, KeyMappings.Action.HOME, null)),
                KeyMappings.learned(all, shipped));
    }

    @Test public void otherShippedScancodeButtonsAreFixedToo() {
        List<KeyMappings.Mapping> shipped = from("scan:801:apps", "scan:772:com.netflix.ninja");
        List<KeyMappings.Mapping> all = from("scan:801:apps", "scan:772:com.example.other", "scan:5:wifi");
        assertEquals(Arrays.asList(m(-801, KeyMappings.Action.APP, "apps"),
                m(-772, KeyMappings.Action.APP, "com.example.other"), QUICK), KeyMappings.shippedButtons(all, shipped));
        assertEquals(Collections.singletonList(m(-5, KeyMappings.Action.WIFI, null)),
                KeyMappings.learned(all, shipped));
        assertEquals(KeyMappings.Reset.RESTORE, KeyMappings.reset(shipped, m(-772, KeyMappings.Action.WIFI, null)));
    }

    @Test public void aShippedScancodeButtonMissingFromTheSavedListStillShows() {
        List<KeyMappings.Mapping> shipped = from("scan:801:apps", "scan:772:com.netflix.ninja");
        List<KeyMappings.Mapping> saved = from("scan:801:wifi", "194:home");
        List<KeyMappings.Mapping> all = KeyMappings.withShipped(saved, shipped);
        assertEquals(m(-772, KeyMappings.Action.APP, "com.netflix.ninja"), KeyMappings.find(all, -772));
        assertEquals(m(-801, KeyMappings.Action.WIFI, null), KeyMappings.find(all, -801));
        assertEquals(saved.size() + 1, all.size());
    }

    @Test public void onlyAShippedScancode801IsTheAppButton() {
        List<KeyMappings.Mapping> shipped = Collections.singletonList(m(-801, KeyMappings.Action.APP, "apps"));
        assertTrue(KeyMappings.isShipped(shipped, -801));
        assertTrue(KeyMappings.isAppButton(shipped, -801));
        assertFalse(KeyMappings.isAppButton(Collections.<KeyMappings.Mapping>emptyList(), -801));
        assertFalse(KeyMappings.isAppButton(shipped, -490));
    }

    @Test public void aPressOnAKnownScancodeButtonIsFiledUnderTheScancode() {
        List<KeyMappings.Mapping> list = from("scan:801:apps");
        assertEquals(-801, KeyMappings.captured(816, 801, list));
        assertEquals(475, KeyMappings.captured(475, 772, list));
        assertEquals(-772, KeyMappings.captured(-772, 772, list));
    }

    @Test public void aKeyNoLongerDoingTheInputsLeavesTheLegacyInputList() {
        List<KeyMappings.Mapping> next = Arrays.asList(QUICK, m(193, KeyMappings.Action.APP, "a.b"),
                m(194, KeyMappings.Action.INPUTS, null));
        assertArrayEquals(new int[]{194}, KeyMappings.keptInputKeycodes(new int[]{193, 194, 195}, next));
    }

    private static final KeyMappings.Mapping APP_TAB = m(-801, KeyMappings.Action.APP, "apps");

    @Test public void theNewActionWordsAreReadAndRunWithoutTheHelper() {
        List<KeyMappings.Mapping> list = from("192:lastapps", "scan:801:prevapp");
        assertEquals(m(192, KeyMappings.Action.LASTAPPS, null), KeyMappings.find(list, 192));
        assertEquals(m(-801, KeyMappings.Action.PREVAPP, null), KeyMappings.find(list, -801));
        assertFalse(KeyMappings.Action.LASTAPPS.needsHelper());
        assertFalse(KeyMappings.Action.PREVAPP.needsHelper());
        assertEquals(Arrays.asList("192:lastapps", "scan:801:prevapp"), appKeys(list.subList(1, 3), true));
    }

    @Test public void theDoublePressIsReadForTheAppButtonOnly() {
        List<String> entries = Arrays.asList("scan:801:apps", "double:scan:801:prevapp", "double:scan:490:wifi",
                "double:190:mute", "hold:scan:801:lastapps");
        assertEquals(Collections.singletonList(m(-801, KeyMappings.Action.PREVAPP, null)),
                KeyMappings.doubles(entries));
        assertEquals(Collections.emptyList(), KeyMappings.doubles(Arrays.asList("scan:801:apps")));
        // The tap and the hold lists do not see it.
        assertEquals(APP_TAB, KeyMappings.find(from(entries.subList(0, 2).toArray(new String[0])), -801));
        assertEquals(Collections.singletonList(m(-801, KeyMappings.Action.LASTAPPS, null)),
                KeyMappings.holds(entries, FORMS, n -> 0));
    }

    @Test public void aDoublePressIsWrittenWithItsPrefixAndReadBack() {
        List<KeyMappings.Mapping> doubles = Collections.singletonList(m(-801, KeyMappings.Action.APP, "com.x"));
        assertEquals(Collections.singletonList("double:scan:801:com.x"), KeyMappings.doubleKeys(doubles));
        assertEquals(doubles, KeyMappings.doubles(KeyMappings.doubleKeys(doubles)));
        assertEquals(Collections.emptyList(), KeyMappings.doubleKeys(Collections.<KeyMappings.Mapping>emptyList()));
    }

    @Test public void unlistedKeepsADoubleEntryNoRowReads() {
        List<String> entries = Arrays.asList("double:scan:801:prevapp", " double:scan:801:wifi", "double:scan:490:wifi",
                "double:190:mute", "double:");
        assertEquals(Arrays.asList("double:scan:490:wifi", "double:190:mute", "double:"),
                KeyMappings.unlisted(entries, n -> 0));
    }

    @Test public void resetRestoresTheAppButtonsHoldAndDoubleToo() {
        List<KeyMappings.Mapping> shipped = Arrays.asList(QUICK, APP_TAB);
        List<KeyMappings.Mapping> shippedHolds = Collections.singletonList(m(-801, KeyMappings.Action.LASTAPPS, null));
        List<KeyMappings.Mapping> shippedDoubles = Collections.singletonList(m(-801, KeyMappings.Action.PREVAPP, null));
        List<KeyMappings.Mapping> none = Collections.emptyList();
        assertEquals(KeyMappings.Reset.NONE,
                KeyMappings.reset(shipped, APP_TAB, shippedHolds, shippedHolds, shippedDoubles, shippedDoubles));
        assertEquals(KeyMappings.Reset.RESTORE,
                KeyMappings.reset(shipped, APP_TAB, shippedHolds, none, shippedDoubles, shippedDoubles));
        assertEquals(KeyMappings.Reset.RESTORE,
                KeyMappings.reset(shipped, APP_TAB, shippedHolds, shippedHolds, shippedDoubles, none));
        assertEquals(KeyMappings.Reset.RESTORE, KeyMappings.reset(shipped, APP_TAB, shippedHolds, shippedHolds,
                shippedDoubles, Collections.singletonList(m(-801, KeyMappings.Action.WIFI, null))));
        // A TV whose config.xml ships no hold or double: nothing to restore while the viewer has none.
        assertEquals(KeyMappings.Reset.NONE, KeyMappings.reset(shipped, APP_TAB, none, none, none, none));
        // Another button's long press is not part of its reset.
        assertEquals(KeyMappings.Reset.NONE,
                KeyMappings.reset(shipped, QUICK, shippedHolds, none, shippedDoubles, none));
    }

    @Test public void restoredPutsBackWhatConfigShipsOrRemovesWhatItDoesNot() {
        List<KeyMappings.Mapping> shipped = Collections.singletonList(m(-801, KeyMappings.Action.PREVAPP, null));
        List<KeyMappings.Mapping> changed = Collections.singletonList(m(-801, KeyMappings.Action.WIFI, null));
        assertEquals(shipped, KeyMappings.restored(changed, shipped, -801));
        assertEquals(shipped, KeyMappings.restored(Collections.<KeyMappings.Mapping>emptyList(), shipped, -801));
        assertEquals(Collections.emptyList(),
                KeyMappings.restored(changed, Collections.<KeyMappings.Mapping>emptyList(), -801));
    }
}
