package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BackRuleTest {
    @Test public void homeMidRowJumpsToTheRowStart() {
        assertEquals(BackRule.ROW_START, BackRule.decide(true, false, false));
    }

    @Test public void homeOnTheRowStartDoesNothing() {
        assertEquals(BackRule.NOTHING, BackRule.decide(true, false, true));
    }

    @Test public void appsMidLineJumpsToTheLineStart() {
        assertEquals(BackRule.ROW_START, BackRule.decide(false, false, false));
    }

    @Test public void appsOnTheLineStartGoesHome() {
        assertEquals(BackRule.HOME, BackRule.decide(false, false, true));
    }

    @Test public void headerKeepsTodaysBehaviour() {
        assertEquals(BackRule.NOTHING, BackRule.decide(true, true, false));
        assertEquals(BackRule.HOME, BackRule.decide(false, true, false));
    }

    @Test public void gridJumpsToTheStartOfItsOwnLine() {
        assertEquals(0, BackRule.rowStart(3, 4));
        assertEquals(4, BackRule.rowStart(6, 4));
        assertEquals(8, BackRule.rowStart(8, 4));
    }

    @Test public void aSingleTileRowIsAlreadyAtItsStart() {
        int start = BackRule.rowStart(0, 1);
        assertEquals(BackRule.NOTHING, BackRule.decide(true, false, start == 0));
        assertEquals(BackRule.HOME, BackRule.decide(false, false, start == 0));
    }

    @Test public void aStripAndASingleTileStayAtZero() {
        assertEquals(0, BackRule.rowStart(9, 1));
        assertEquals(0, BackRule.rowStart(0, 1));
    }
}
