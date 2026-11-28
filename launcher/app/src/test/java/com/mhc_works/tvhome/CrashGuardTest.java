package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class CrashGuardTest {
    @Test
    public void threeCrashesInsideTheWindowTrip() {
        List<Long> t = CrashGuard.record(Collections.emptyList(), 1_000);
        assertFalse(CrashGuard.tripped(t));
        t = CrashGuard.record(t, 30_000);
        assertFalse(CrashGuard.tripped(t));
        t = CrashGuard.record(t, 100_000);
        assertTrue(CrashGuard.tripped(t));
    }

    @Test
    public void oldCrashesFallOutOfTheWindow() {
        List<Long> t = CrashGuard.record(Arrays.asList(0L, 10_000L), 200_000);
        assertEquals(Collections.singletonList(200_000L), t);
        assertFalse(CrashGuard.tripped(t));
    }

    @Test
    public void clockGoingBackwardsDropsFutureEntries() {
        assertEquals(Collections.singletonList(5L), CrashGuard.record(Arrays.asList(9_000_000L), 5));
    }

    @Test
    public void fileRoundTripSkipsTornLines() {
        assertEquals(Arrays.asList(1L, 2L), CrashGuard.parse("1\n2\n3x"));
        assertEquals("1\n2\n", CrashGuard.format(Arrays.asList(1L, 2L)));
        assertTrue(CrashGuard.parse("").isEmpty());
    }

    @Test
    public void onlyAnotherAppsRealHomeStandsIn() {
        String ours = "com.mhc_works.tvhome";
        assertTrue(CrashGuard.standsIn("com.example.stock", "com.example.stock.Home", 0, ours));
        assertFalse(CrashGuard.standsIn(ours, ours + ".MainActivity", 0, ours));
        assertFalse(CrashGuard.standsIn("com.example.vendor", "com.example.vendor.Home", -1000, ours));
        assertFalse(CrashGuard.standsIn("com.example.vendor", "com.example.vendor.FallbackHome", 0, ours));
        assertFalse(CrashGuard.standsIn("com.google.android.tungsten.setupwraith", "x.Setup", 0, ours));
    }
}
