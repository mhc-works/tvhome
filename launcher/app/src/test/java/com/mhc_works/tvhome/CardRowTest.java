package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class CardRowTest {
    private static final int ITEM_WATCH = 0x7f0e0031, ITEM_TV = 0x7f0e0032;

    /** Weiterschauen (row 1) and Empfehlungen (row 3) both show watch cards from one shared pool. */
    @Test public void twoRowsOfTheSameCardKindNeverShareAViewType() {
        assertNotEquals(CardRow.viewType(ITEM_WATCH, MainActivity.ROW_WATCHING),
                CardRow.viewType(ITEM_WATCH, MainActivity.ROW_RECOMMENDED));
        // The Home TV strip and the TV tab's inputs strip are both strips of TV cards.
        assertNotEquals(CardRow.viewType(-ITEM_TV, MainActivity.ROW_TV),
                CardRow.viewType(-ITEM_TV, MainActivity.TV_INPUTS));
    }

    @Test public void aViewTypeStaysTheSameForTheSameRowAndKind() {
        assertEquals(CardRow.viewType(ITEM_WATCH, 3), CardRow.viewType(ITEM_WATCH, 3));
    }

    @Test public void differentKindsStayApartInEveryRow() {
        for (int row = 0; row < 104; row++) {
            assertNotEquals(CardRow.viewType(ITEM_WATCH, row), CardRow.viewType(ITEM_TV, row));
            assertNotEquals(CardRow.viewType(ITEM_TV, row), CardRow.viewType(-ITEM_TV, row));
        }
    }
}
