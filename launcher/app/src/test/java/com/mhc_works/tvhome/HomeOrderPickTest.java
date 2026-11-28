package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class HomeOrderPickTest {
    private static final HomeRows.State BASE = HomeRows.defaults(HomeRows.ALL);

    private static List<String> l(String... ids) {
        return Arrays.asList(ids);
    }

    @Test public void okOnARowPicksItUp() {
        HomeOrderPick.Result r = HomeOrderPick.press(BASE, null, HomeOrderPick.Key.OK, "watchlist");
        assertEquals("watchlist", r.picked);
        assertTrue(r.handled);
        assertFalse(r.save);
        assertEquals(BASE.order(), r.state.order());
    }

    @Test public void upAndDownMoveThePickedRowAndSaveNothingYet() {
        HomeOrderPick.Result up = HomeOrderPick.press(BASE, "watchlist", HomeOrderPick.Key.UP, "watchlist");
        assertEquals(l("continue_watching", "recent_apps", "watchlist", "recommendations", "recent_tv"),
                up.state.order());
        assertEquals("watchlist", up.picked);
        assertTrue(up.handled);
        assertFalse(up.save);
        HomeOrderPick.Result down = HomeOrderPick.press(up.state, "watchlist", HomeOrderPick.Key.DOWN, "watchlist");
        assertEquals(BASE.order(), down.state.order());
    }

    @Test public void atTheEndsTheKeyIsUsedUpAndNothingMoves() {
        HomeOrderPick.Result top = HomeOrderPick.press(BASE, "continue_watching", HomeOrderPick.Key.UP,
                "continue_watching");
        assertEquals(BASE.order(), top.state.order());
        assertTrue(top.handled);
        HomeOrderPick.Result bottom = HomeOrderPick.press(BASE, "recent_tv", HomeOrderPick.Key.DOWN, "recent_tv");
        assertEquals(BASE.order(), bottom.state.order());
        assertTrue(bottom.handled);
    }

    @Test public void okOrBackPutsTheRowDownAndSaves() {
        for (HomeOrderPick.Key key : new HomeOrderPick.Key[]{HomeOrderPick.Key.OK, HomeOrderPick.Key.BACK}) {
            HomeOrderPick.Result r = HomeOrderPick.press(BASE, "recent_apps", key, "recent_apps");
            assertNull(r.picked);
            assertTrue(r.handled);
            assertTrue(r.save);
        }
    }

    @Test public void withNothingPickedTheArrowsAndBackAreLeftToTheList() {
        for (HomeOrderPick.Key key : new HomeOrderPick.Key[]{HomeOrderPick.Key.UP, HomeOrderPick.Key.DOWN,
                HomeOrderPick.Key.BACK}) {
            HomeOrderPick.Result r = HomeOrderPick.press(BASE, null, key, "recent_apps");
            assertFalse(r.handled);
            assertFalse(r.save);
            assertNull(r.picked);
        }
    }

    @Test public void aRowSwitchedOffMovesLikeAnyOther() {
        HomeRows.State off = BASE.toggle("recommendations", false);
        HomeOrderPick.Result r = HomeOrderPick.press(off, "recommendations", HomeOrderPick.Key.UP, "recommendations");
        assertEquals(l("continue_watching", "recommendations", "recent_apps", "watchlist", "recent_tv"),
                r.state.order());
        assertFalse(r.state.isShown("recommendations"));
    }
}
