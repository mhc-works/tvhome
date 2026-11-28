package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HomeReturnTest {
    private static final int W = 1;
    private static final int H = HomeNav.HEADER;

    private static HomeReturn back(int[] lengths, int row, int column) {
        return HomeReturn.decide(false, false, lengths, W, row, column);
    }

    @Test public void inFrontOrWakeStartsOver() {
        int[] rows = {0, 3, 4, 2, 0, 0};
        assertTrue(HomeReturn.decide(true, false, rows, W, 3, 1).start);
        assertTrue(HomeReturn.decide(false, true, rows, W, 3, 1).start);
        assertTrue(HomeReturn.decide(true, true, rows, W, 3, 1).start);
    }

    @Test public void notInFrontReturnsToTheRememberedCard() {
        HomeReturn r = back(new int[] {0, 3, 4, 2, 0, 0}, 2, 3);
        assertFalse(r.start);
        assertEquals(2, r.row);
        assertEquals(3, r.column);
    }

    @Test public void aGoneCardFallsToTheLastColumnOfItsRow() {
        HomeReturn r = back(new int[] {0, 3, 2, 2, 0, 0}, 2, 3);
        assertEquals(2, r.row);
        assertEquals(1, r.column);
    }

    @Test public void anEmptyRowFallsToTheNextOneBelowThenAbove() {
        assertEquals(3, back(new int[] {0, 3, 0, 2, 0, 0}, 2, 0).row);
        assertEquals(3, back(new int[] {0, 3, 2, 2, 0, 0}, 3, 0).row);
        assertEquals(2, back(new int[] {0, 3, 2, 0, 0, 0}, 3, 0).row);
    }

    @Test public void weiterschauenComesLast() {
        assertEquals(2, back(new int[] {0, 3, 2, 0, 0, 0}, 5, 0).row);
        assertEquals(W, back(new int[] {0, 3, 0, 0, 0, 0}, 5, 0).row);
        assertEquals(W, back(new int[] {0, 3, 0, 0, 0, 0}, 2, 0).row);
    }

    @Test public void allRowsEmptyLeavesTheHeader() {
        HomeReturn r = back(new int[] {0, 0, 0, 0, 0, 0}, 2, 4);
        assertFalse(r.start);
        assertEquals(H, r.row);
    }

    // Lengths in screen order (top row first), as Home passes them when the rows are moved: the top row is index 0.
    @Test public void aMovedRowsCardsStartOnTheTopRowWithCards() {
        int[] screen = {0, 0, 4, 2, 3};
        assertEquals(2, HomeNav.homeKeyRow(screen, 0));
        assertEquals(2, HomeNav.restoreRow(screen, 0));
        assertEquals(2, back(screen, 0, 0).row);
    }

    @Test public void aMovedRowIsReturnedToWhereItNowStands() {
        HomeReturn r = HomeReturn.decide(false, false, new int[] {3, 4, 2, 5, 1}, 0, 3, 2);
        assertEquals(3, r.row);
        assertEquals(2, r.column);
    }

    @Test public void aGoneRowFallsBelowThenAboveThenToTheTopRow() {
        assertEquals(3, HomeReturn.decide(false, false, new int[] {3, 0, 0, 5, 1}, 0, 1, 0).row);
        assertEquals(1, HomeReturn.decide(false, false, new int[] {3, 2, 0, 0, 0}, 0, 2, 0).row);
        assertEquals(0, HomeReturn.decide(false, false, new int[] {3, 0, 0, 0, 0}, 0, 2, 0).row);
    }

    // The first row was empty when the viewer left, so the top row with cards was the second; now the first has cards.
    @Test public void leftAtTheTopReturnsToTheRowThatNowLeads() {
        HomeReturn r = HomeReturn.decide(false, false, new int[] {2, 7, 4}, 0, 1, 3, true);
        assertFalse(r.start);
        assertEquals(0, r.row);
        assertEquals(0, r.column);
    }

    @Test public void leftAtTheTopKeepsItsCardWhileItsRowStillLeads() {
        HomeReturn r = HomeReturn.decide(false, false, new int[] {0, 7, 4}, 0, 1, 3, true);
        assertEquals(1, r.row);
        assertEquals(3, r.column);
    }

    @Test public void theTopMovedOnlyForAViewerWhoLeftAtTheTop() {
        assertTrue(HomeReturn.topMoved(true, new int[] {2, 7, 4}, 1));
        assertTrue(HomeReturn.topMoved(true, new int[] {0, 7, 4}, 2));
        assertFalse(HomeReturn.topMoved(false, new int[] {2, 7, 4}, 1));
        assertFalse(HomeReturn.topMoved(true, new int[] {0, 7, 4}, 1));
        assertFalse(HomeReturn.topMoved(true, new int[] {2, 7, 4}, 0));
        assertFalse(HomeReturn.topMoved(true, new int[] {0, 0, 0}, 1));
    }

    @Test public void leftBelowTheTopIgnoresANewTopRow() {
        assertEquals(2, HomeReturn.decide(false, false, new int[] {2, 7, 4}, 0, 2, 0, false).row);
    }

    @Test public void homeInFrontStartsOverWhateverTheOrder() {
        assertTrue(HomeReturn.decide(true, false, new int[] {0, 4, 2}, 0, 2, 1).start);
    }
}
