package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** The press-to-Aktion path, driven through KeyDispatch only: presses and clock steps in, Aktionen out. */
public class KeyDispatchTest {

    private static final int APP_SCAN = 801;
    private static final int KEY = 190;
    private static final int OTHER_SCAN = 490;

    /** A clock that runs scheduled tasks when it is advanced, and a list of what ran. */
    private static final class Fake implements KeyDispatch.Scheduler, KeyDispatch.Executor {
        long now;
        final List<String> ran = new ArrayList<>();
        final List<String> logs = new ArrayList<>();
        final List<Long> delays = new ArrayList<>();
        private final List<Object[]> queue = new ArrayList<>();

        @Override public void postDelayed(Runnable task, long delayMs) {
            delays.add(delayMs);
            queue.add(new Object[] {task, now + delayMs});
        }

        @Override public void remove(Runnable task) {
            queue.removeIf(e -> e[0] == task);
        }

        @Override public void run(String target, String log) {
            ran.add(target);
            logs.add(log);
        }

        void advance(long ms) {
            now += ms;
            for (Object[] e : new ArrayList<>(queue)) {
                if ((long) e[1] <= now && queue.remove(e)) ((Runnable) e[0]).run();
            }
        }
    }

    /** A intercept that takes nothing, for the tests that only drive the mapped keys. */
    private static final KeyDispatch.Intercept NONE = new KeyDispatch.Intercept() {
        @Override public boolean capture() {
            return false;
        }

        @Override public boolean volume() {
            return false;
        }
    };

    /** A intercept that records the order it is asked in, taking the keys it is told to. */
    private static final class Asked implements KeyDispatch.Intercept {
        final List<String> order = new ArrayList<>();
        boolean takeCapture;
        boolean takeVolume;

        @Override public boolean capture() {
            order.add("capture");
            return takeCapture;
        }

        @Override public boolean volume() {
            order.add("volume");
            return takeVolume;
        }
    }

    private final Fake fake = new Fake();
    private final KeyDispatch dispatch = new KeyDispatch(fake);

    private void reload(String... entries) {
        dispatch.reload(Arrays.asList(entries), name -> 0);
    }

    private boolean up(int key, int scan, long downTime, long heldMs) {
        KeyDispatch.Press press = new KeyDispatch.Press(true, key, scan, downTime + heldMs, downTime, false);
        return dispatch.handle(press, "Test", fake, NONE);
    }

    private boolean tap(int key, int scan, long at) {
        return up(key, scan, at, 50);
    }

    @Test public void aTapRunsTheTapAktion() {
        reload("scan:490:com.wbd.hbomax");
        assertTrue(tap(0, OTHER_SCAN, 1000));
        assertEquals(Collections.singletonList("com.wbd.hbomax"), fake.ran);
    }

    @Test public void aHoldPastTheThresholdRunsTheHoldAktion() {
        reload("scan:490:tap.app", "hold:scan:490:hold.app");
        up(0, OTHER_SCAN, 1000, RemoteKeys.HOLD_MS);
        assertEquals(Collections.singletonList("hold.app"), fake.ran);
    }

    @Test public void aHoldUnderTheThresholdIsATap() {
        reload("scan:490:tap.app", "hold:scan:490:hold.app");
        up(0, OTHER_SCAN, 1000, RemoteKeys.HOLD_MS - 1);
        assertEquals(Collections.singletonList("tap.app"), fake.ran);
    }

    @Test public void aKeyWithNoEntryIsNotConsumed() {
        reload("scan:490:tap.app");
        assertFalse(tap(30, 30, 1000));
        assertTrue(fake.ran.isEmpty());
    }

    @Test public void keyDownDoesNothingButIsConsumed() {
        reload("scan:490:tap.app");
        assertTrue(dispatch.handle(new KeyDispatch.Press(false, 0, OTHER_SCAN, 1000, 1000, false), "Test", fake, NONE));
        assertTrue(fake.ran.isEmpty());
    }

    @Test public void aCanceledReleaseDoesNothingButIsConsumed() {
        reload("scan:490:tap.app");
        assertTrue(dispatch.handle(new KeyDispatch.Press(true, 0, OTHER_SCAN, 1050, 1000, true), "Test", fake, NONE));
        assertTrue(fake.ran.isEmpty());
    }

    @Test public void theSameReleaseSeenByBothServicesRunsOnce() {
        reload("scan:490:tap.app");
        KeyDispatch.Press release = new KeyDispatch.Press(true, 0, OTHER_SCAN, 1050, 1000, false);
        assertTrue(dispatch.handle(release, "HomeKeyService", fake, NONE));
        assertTrue(dispatch.handle(release, "InputKeyService", fake, NONE));
        assertEquals(1, fake.ran.size());
        assertTrue(fake.logs.get(0).endsWith("via HomeKeyService"));
        tap(0, OTHER_SCAN, 2000);
        assertEquals(2, fake.ran.size());
    }

    @Test public void aScancodeEntryBeatsAKeycodeEntry() {
        reload("190:key.app", "scan:490:scan.app");
        tap(KEY, OTHER_SCAN, 1000);
        assertEquals(Collections.singletonList("scan.app"), fake.ran);
    }

    @Test public void aKeycodeEntryRunsWhenTheScancodeHasNone() {
        reload("190:key.app", "scan:490:scan.app");
        tap(KEY, 99, 1000);
        assertEquals(Collections.singletonList("key.app"), fake.ran);
    }

    @Test public void aKeycodeEntryHasNoDoppelklick() {
        reload("190:key.app", "double:190:other.app");
        tap(KEY, 99, 1000);
        assertEquals(Collections.singletonList("key.app"), fake.ran);
        assertTrue(fake.delays.isEmpty());
    }

    @Test public void theAppButtonWaitsBehindTheFirmwareAppList() {
        reload("scan:801:quicksettings");
        tap(0, APP_SCAN, 1000);
        assertTrue(fake.ran.isEmpty());
        assertEquals(Collections.singletonList(400L), fake.delays);
        fake.advance(399);
        assertTrue(fake.ran.isEmpty());
        fake.advance(1);
        assertEquals(Collections.singletonList("quicksettings"), fake.ran);
    }

    @Test public void theNetflixPrimeAndYoutubeButtonsWaitBehindTheFirmwareAppList() {
        reload("scan:772:quicksettings", "scan:774:quicksettings", "scan:776:quicksettings", "scan:141:quicksettings");
        int[] firmwareButtons = {-KeyMappings.NETFLIX_BUTTON, -KeyMappings.PRIME_BUTTON, -KeyMappings.YOUTUBE_BUTTON};
        for (int scan : firmwareButtons) {
            tap(0, scan, 1000L * scan);
        }
        assertTrue(fake.ran.isEmpty());
        assertEquals(Arrays.asList(400L, 400L, 400L), fake.delays);
        fake.advance(400);
        assertEquals(3, fake.ran.size());
        fake.ran.clear();
        tap(0, 141, 5000);
        assertEquals(Collections.singletonList("quicksettings"), fake.ran);
    }

    @Test public void theAppsTabDoesNotWait() {
        reload("scan:801:apps");
        tap(0, APP_SCAN, 1000);
        assertEquals(Collections.singletonList("apps"), fake.ran);
    }

    @Test public void aSinglePressWithADoppelklickRunsItsTapAfterTheWindow() {
        reload("scan:801:apps", "double:scan:801:prevapp");
        tap(0, APP_SCAN, 1000);
        assertTrue(fake.ran.isEmpty());
        fake.advance(RemoteKeys.DOUBLE_MS);
        assertEquals(Collections.singletonList("apps"), fake.ran);
    }

    @Test public void aSecondPressInTheWindowRunsTheDoppelklickOnly() {
        reload("scan:801:apps", "double:scan:801:prevapp");
        tap(0, APP_SCAN, 1000);
        fake.advance(200);
        tap(0, APP_SCAN, 1200);
        fake.advance(1000);
        assertEquals(Collections.singletonList("prevapp"), fake.ran);
    }

    @Test public void aHoldNeverWaitsNorCancelsTheWaitingTap() {
        reload("scan:801:apps", "hold:scan:801:lastapps", "double:scan:801:prevapp");
        tap(0, APP_SCAN, 1000);
        fake.advance(100);
        up(0, APP_SCAN, 1100, RemoteKeys.HOLD_MS);
        assertTrue(fake.ran.isEmpty());
        // The hold waits behind the firmware's app list, like any App-Taste Aktion; the tap still comes.
        fake.advance(RemoteKeys.DOUBLE_MS);
        assertEquals(Arrays.asList("apps", "lastapps"), fake.ran);
    }

    @Test public void anotherKeyDoesNotCancelTheWaitingTap() {
        reload("scan:801:apps", "double:scan:801:prevapp", "scan:490:other.app");
        tap(0, APP_SCAN, 1000);
        fake.advance(100);
        tap(0, OTHER_SCAN, 1100);
        assertEquals(Collections.singletonList("other.app"), fake.ran);
        fake.advance(RemoteKeys.DOUBLE_MS);
        assertEquals(Arrays.asList("other.app", "apps"), fake.ran);
    }

    @Test public void reloadSwapsTheMaps() {
        reload("scan:490:old.app");
        reload("scan:490:new.app");
        tap(0, OTHER_SCAN, 1000);
        assertEquals(Collections.singletonList("new.app"), fake.ran);
        reload();
        assertFalse(tap(0, OTHER_SCAN, 2000));
    }

    @Test public void theLaunchLinesNameKeyScanTargetAndService() {
        reload("scan:490:tap.app", "scan:801:apps", "double:scan:801:prevapp");
        tap(KEY, OTHER_SCAN, 1000);
        assertEquals("key=190 scan=490 -> tap.app via Test", fake.logs.get(0));
        tap(0, APP_SCAN, 2000);
        fake.advance(RemoteKeys.DOUBLE_MS - 1);
        assertEquals(1, fake.logs.size());
        fake.advance(1);
        assertEquals("scan=801 -> apps (single)", fake.logs.get(1));
        tap(0, APP_SCAN, 3000);
        fake.advance(100);
        tap(0, APP_SCAN, 3100);
        fake.advance(RemoteKeys.DOUBLE_MS);
        assertEquals("scan=801 -> prevapp (double) via Test", fake.logs.get(2));
    }

    @Test public void theDoppelklickAlsoWaitsBehindTheFirmwareAppList() {
        reload("scan:801:apps", "double:scan:801:quicksettings");
        tap(0, APP_SCAN, 1000);
        fake.advance(100);
        fake.delays.clear();
        tap(0, APP_SCAN, 1100);
        assertEquals(Collections.singletonList(400L), fake.delays);
        fake.advance(399);
        assertTrue(fake.ran.isEmpty());
        fake.advance(1);
        assertEquals(Collections.singletonList("quicksettings"), fake.ran);
    }

    @Test public void aHoldOnlyAppButtonEntryWaitsBehindTheFirmwareToo() {
        reload("hold:scan:801:quicksettings");
        up(0, APP_SCAN, 1000, RemoteKeys.HOLD_MS);
        assertTrue(fake.ran.isEmpty());
        assertEquals(Collections.singletonList(400L), fake.delays);
        fake.advance(400);
        assertEquals(Collections.singletonList("quicksettings"), fake.ran);
    }

    @Test public void keyNamesAreResolvedOnReload() {
        dispatch.reload(Arrays.asList("KEYCODE_BUTTON_3:named.app"), name -> name.equals("KEYCODE_BUTTON_3") ? 190 : 0);
        tap(KEY, 99, 1000);
        assertEquals(Collections.singletonList("named.app"), fake.ran);
    }

    private static KeyDispatch.Press release() {
        return new KeyDispatch.Press(true, KEY, OTHER_SCAN, 1050, 1000, false);
    }

    @Test public void aCapturedKeyIsConsumedBeforeVolumeAndAnyMappedKey() {
        reload("scan:" + OTHER_SCAN + ":com.example.tap");
        Asked asked = new Asked();
        asked.takeCapture = true;
        assertTrue(dispatch.handle(release(), "Test", fake, asked));
        assertEquals(Collections.singletonList("capture"), asked.order);
        assertTrue(fake.ran.isEmpty());
    }

    @Test public void aVolumeKeyIsConsumedBeforeAnyMappedKey() {
        reload("scan:" + OTHER_SCAN + ":com.example.tap");
        Asked asked = new Asked();
        asked.takeVolume = true;
        assertTrue(dispatch.handle(release(), "Test", fake, asked));
        assertEquals(Arrays.asList("capture", "volume"), asked.order);
        assertTrue(fake.ran.isEmpty());
    }

    @Test public void aMappedKeyIsReachedOnlyWhenCaptureAndVolumeLetItThrough() {
        reload("scan:" + OTHER_SCAN + ":com.example.tap");
        Asked asked = new Asked();
        assertTrue(dispatch.handle(release(), "Test", fake, asked));
        assertEquals(Arrays.asList("capture", "volume"), asked.order);
        assertEquals(Collections.singletonList("com.example.tap"), fake.ran);
    }

    @Test public void aKeyNothingTakesFallsThroughToTheService() {
        Asked asked = new Asked();
        KeyDispatch.Press press = new KeyDispatch.Press(true, KEY, OTHER_SCAN, 1050, 1000, false);
        assertFalse(dispatch.handle(press, "Test", fake, asked));
        assertEquals(Arrays.asList("capture", "volume"), asked.order);
    }
}
