package com.mhc_works.tvhome;

import org.junit.Test;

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
}
