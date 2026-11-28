package com.mhc_works.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The long-press pop-up sits below its card, or above when there is no room. */
public class PopupPlacementTest {

    @Test
    public void belowWhenItFits() {
        assertTrue(PopupPlacement.below(200, 400, 300, 1080, 10));
    }

    @Test
    public void aboveForACardAtTheBottomEdge() {
        assertFalse(PopupPlacement.below(700, 900, 300, 1080, 10));
    }

    @Test
    public void belowWhenItFitsNeitherWay() {
        assertTrue(PopupPlacement.below(100, 300, 900, 1080, 10));
    }

    @Test
    public void exactFitIsBelow() {
        assertTrue(PopupPlacement.below(0, 700, 360, 1080, 10));
    }

    @Test
    public void xIsKeptOnScreen() {
        assertEquals(0, PopupPlacement.clampX(-50, 300, 1920));
        assertEquals(1620, PopupPlacement.clampX(1800, 300, 1920));
        assertEquals(500, PopupPlacement.clampX(500, 300, 1920));
    }
}
