package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class LastAppsTest {
    private static final Set<String> EXCLUDED = new HashSet<>(Arrays.asList("home", "settings"));

    /** Events from "pkg" names in the order they came to the foreground, ten seconds apart. */
    private static List<LastApps.Event> events(String... pkgs) {
        List<LastApps.Event> out = new ArrayList<>();
        for (int i = 0; i < pkgs.length; i++) out.add(new LastApps.Event(pkgs[i], 10_000L * (i + 1)));
        return out;
    }

    private static List<String> order(int limit, String... pkgs) {
        return LastApps.order(events(pkgs), EXCLUDED, p -> !p.equals("gone"), limit);
    }

    private static String previous(String... pkgs) {
        return LastApps.previous(events(pkgs), EXCLUDED, p -> !p.equals("gone"));
    }

    @Test public void theNewestAppComesFirstAndEachAppOnce() {
        assertEquals(Arrays.asList("c", "a", "b"), order(8, "a", "b", "a", "c", "b", "a", "c"));
    }

    @Test public void eventsOutOfOrderAreSortedByTime() {
        List<LastApps.Event> late = Arrays.asList(new LastApps.Event("b", 30), new LastApps.Event("a", 10),
                new LastApps.Event("c", 20));
        assertEquals(Arrays.asList("b", "c", "a"), LastApps.order(late, EXCLUDED, p -> true, 8));
    }

    @Test public void homeTheLauncherAndSystemDialogsNeverCount() {
        assertEquals(Arrays.asList("a", "b"),
                order(8, "b", "home", "a", "com.android.systemui", "settings", "home"));
        assertEquals(Collections.emptyList(), order(8, "home", "settings"));
    }

    @Test public void appsThatCannotBeStartedAreLeftOut() {
        assertEquals(Arrays.asList("b", "a"), order(8, "a", "gone", "b", "gone"));
    }

    @Test public void atMostEightAppsAreShown() {
        String[] pkgs = new String[12];
        for (int i = 0; i < pkgs.length; i++) pkgs[i] = "app" + i;
        List<String> shown = order(LastApps.LIMIT, pkgs);
        assertEquals(8, shown.size());
        assertEquals("app11", shown.get(0));
        assertEquals("app4", shown.get(7));
    }

    @Test public void noEventsOrOneAppLeaveNothingToGoBackTo() {
        assertNull(previous());
        assertNull(previous("a"));
        assertNull(previous("a", "a", "home", "a"));
    }

    @Test public void previousIsTheAppBeforeTheFrontOne() {
        assertEquals("a", previous("a", "b"));
        assertEquals("a", previous("c", "b", "a", "b"));
    }

    @Test public void fromHomeItIsTheAppUsedLast() {
        assertEquals("b", previous("a", "b", "home"));
        assertEquals("b", previous("a", "b", "settings"));
    }

    @Test public void aDialogOverTheFrontAppDoesNotChangeWhichOneIsInFront() {
        assertEquals("a", previous("a", "b", "com.android.permissioncontroller"));
    }

    @Test public void switchingBackAndForthKeepsTheRightOrder() {
        List<String> seen = new ArrayList<>(Arrays.asList("a", "b"));
        String front = "b";
        for (int i = 0; i < 6; i++) {
            String target = previous(seen.toArray(new String[0]));
            assertEquals(front.equals("b") ? "a" : "b", target);
            seen.add(target);
            front = target;
        }
    }

    @Test public void threeAppsAlternateBetweenTheLastTwo() {
        assertEquals("b", previous("a", "b", "c"));
        assertEquals("c", previous("a", "b", "c", "b"));
        assertEquals("b", previous("a", "b", "c", "b", "c"));
    }
}
