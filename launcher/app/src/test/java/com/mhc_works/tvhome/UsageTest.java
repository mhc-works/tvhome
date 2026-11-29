package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UsageTest {
    private static final long NOW = 1_000_000_000L;

    @Test
    public void aTimeInsideTheWindowCounts() {
        assertTrue(Usage.inWindow(NOW - 1000, NOW, Usage.DAY_MS));
        assertTrue(Usage.inWindow(NOW, NOW, Usage.DAY_MS));
    }

    @Test
    public void aTimeOlderThanTheWindowDoesNot() {
        assertFalse(Usage.inWindow(NOW - Usage.DAY_MS - 1, NOW, Usage.DAY_MS));
    }

    @Test
    public void aTimeInTheFutureDoesNot() {
        // Data the clock jump moved ahead of now: its time says nothing about when the app was used.
        assertFalse(Usage.inWindow(NOW + 1, NOW, Usage.DAY_MS));
    }

    @Test
    public void aMovedRecordDoesNotHideTheValidOneOfTheSamePackage() {
        Map<String, Long> latest = Usage.latestInWindow(Arrays.asList(
                new LastApps.Event("disney", NOW - 5000),
                new LastApps.Event("disney", NOW + 3 * Usage.DAY_MS),
                new LastApps.Event("disney", NOW - 9000),
                new LastApps.Event("moved", NOW + 1000)), NOW, Usage.DAY_MS);
        assertEquals(Long.valueOf(NOW - 5000), latest.get("disney"));
        assertFalse(latest.containsKey("moved"));
    }
}
