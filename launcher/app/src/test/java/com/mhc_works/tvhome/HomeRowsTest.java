package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class HomeRowsTest {
    private static final List<String> NONE = Collections.<String>emptyList();

    private static List<String> l(String... ids) {
        return Arrays.asList(ids);
    }

    private static HomeRows.State state(List<String> order, List<String> off) {
        return HomeRows.resolve(HomeRows.defaults(HomeRows.ALL), order, off, null);
    }

    private static List<String> shown(HomeRows.State s) {
        List<String> out = new ArrayList<>(s.order());
        out.removeAll(s.off());
        return out;
    }

    /** The owner's order (2026-11-08): the Merkliste sits below the Empfehlungen, above Recent TV. */
    @Test public void theBaseOrderPutsTheMerklisteBelowRecommendationsAndAboveRecentTv() {
        assertEquals(l("continue_watching", "recent_apps", "recommendations", "watchlist", "recent_tv"), HomeRows.ALL);
    }

    @Test public void aRowSwitchedOffAndOnAgainReturnsToItsPlace() {
        HomeRows.State s = state(l("recent_tv", "watchlist", "continue_watching", "recommendations", "recent_apps"),
                NONE);
        HomeRows.State off = s.toggle("watchlist", false);
        assertEquals(l("recent_tv", "continue_watching", "recommendations", "recent_apps"), shown(off));
        assertFalse(off.isShown("watchlist"));
        assertEquals("the hidden row keeps its place", s.order(), off.order());
        assertEquals(shown(s), shown(off.toggle("watchlist", true)));
    }

    @Test public void switchingARowToItsCurrentStateChangesNothing() {
        HomeRows.State s = state(HomeRows.ALL, l("recent_tv"));
        assertEquals(shown(s), shown(s.toggle("recent_tv", false)));
        assertEquals(shown(s), shown(s.toggle("continue_watching", true)));
        assertEquals(shown(s), shown(s.toggle("weather", true)));
    }

    @Test public void movingARowByOneStep() {
        HomeRows.State s = state(HomeRows.ALL, NONE);
        assertEquals(l("continue_watching", "recommendations", "recent_apps", "watchlist", "recent_tv"),
                s.moveDown("recent_apps").order());
        assertEquals(l("recent_apps", "continue_watching", "recommendations", "watchlist", "recent_tv"),
                s.moveUp("recent_apps").order());
    }

    @Test public void movingPastTheEndsDoesNothing() {
        HomeRows.State s = state(HomeRows.ALL, NONE);
        assertEquals(HomeRows.ALL, s.moveUp("continue_watching").order());
        assertEquals(HomeRows.ALL, s.moveDown("recent_tv").order());
        assertEquals(HomeRows.ALL, s.moveDown("weather").order());
    }

    @Test public void aHiddenRowMovesLikeAnyOtherAndKeepsBeingHidden() {
        HomeRows.State s = state(HomeRows.ALL, l("recent_apps")).moveDown("recent_apps");
        assertEquals(l("continue_watching", "recommendations", "recent_apps", "watchlist", "recent_tv"), s.order());
        assertFalse(s.isShown("recent_apps"));
        assertEquals(l("continue_watching", "recommendations", "watchlist", "recent_tv"), shown(s));
    }

    @Test public void resettingTheOrderTakesTheDefaultOrderAndKeepsWhatIsSwitchedOff() {
        HomeRows.State s = state(l("recent_tv", "watchlist", "continue_watching", "recommendations", "recent_apps"),
                l("watchlist"));
        HomeRows.State defaults = HomeRows.defaults(l("recent_apps", "continue_watching", "recent_tv", "watchlist"));
        HomeRows.State reset = s.resetOrder(defaults);
        assertEquals(defaults.order(), reset.order());
        assertEquals(l("recent_apps", "recommendations", "continue_watching", "recent_tv", "watchlist"), reset.order());
        assertFalse("off in the TV's choice stays off, whatever the default says", reset.isShown("watchlist"));
        assertEquals(l("recent_apps", "recommendations", "continue_watching", "recent_tv"), shown(reset));
        assertEquals(s.off(), reset.off());
    }

    @Test public void aPartialConfiguredListPutsTheMissingRowsAfterTheirBasePredecessor() {
        HomeRows.State d = HomeRows.defaults(l("watchlist", "recent_apps"));
        assertEquals(l("watchlist", "recent_apps"), shown(d));
        // continue_watching has no predecessor: first; recommendations follows recent_apps; recent_tv, watchlist.
        assertEquals(l("continue_watching", "watchlist", "recent_tv", "recent_apps", "recommendations"), d.order());
        assertEquals(l("continue_watching", "recent_tv", "recommendations"), d.off());
    }

    @Test public void everyRowHasItsOwnSlotAndNameAndAnUnknownIdHasNone() {
        java.util.Set<Integer> slots = new java.util.HashSet<>();
        java.util.Set<Integer> names = new java.util.HashSet<>();
        for (String id : HomeRows.ALL) {
            assertTrue(slots.add(HomeRows.slot(id)));
            assertTrue(names.add(HomeRows.nameRes(id)));
        }
        try {
            HomeRows.slot("weather");
            fail();
        } catch (IllegalArgumentException expected) { }
        try {
            HomeRows.nameRes("weather");
            fail();
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void unknownAndRepeatedIdsAreDroppedAndMissingRowsFilledInAtTheirBasePlace() {
        assertEquals(l("recent_tv", "continue_watching", "recent_apps", "recommendations", "watchlist"),
                state(l("games", "recent_tv", "nope", "continue_watching", "recent_tv"), NONE).order());
        // watchlist is missing: it goes after recommendations, as in the base order
        assertEquals(HomeRows.ALL,
                state(l("continue_watching", "recent_apps", "recommendations", "recent_tv"), NONE).order());
        assertEquals(HomeRows.ALL, state(NONE, NONE).order());
        assertEquals(l("recent_apps"), state(HomeRows.ALL, l("games", "recent_apps", "recent_apps")).off());
    }

    @Test public void theConfiguredListGivesTheDefaultOrderAndWhatIsOn() {
        HomeRows.State d = HomeRows.defaults(l("watchlist", "continue_watching", "recent_tv"));
        assertEquals(l("watchlist", "continue_watching", "recent_tv"), shown(d));
        assertFalse(d.isShown("recent_apps"));
        assertFalse(d.isShown("recommendations"));
        // the rows left out sit at their place in the base order
        assertEquals(l("watchlist", "continue_watching", "recent_apps", "recommendations", "recent_tv"), d.order());
    }

    @Test public void aTvWithNoChoiceFollowsTheDefaults() {
        HomeRows.State d = HomeRows.defaults(l("recommendations", "continue_watching"));
        HomeRows.State r = HomeRows.resolve(d, null, null, null);
        assertEquals(d.order(), r.order());
        assertEquals(shown(d), shown(r));
    }

    @Test public void theChoiceOnTheTvBeatsTheConfigAndTheTheme() {
        HomeRows.State d = HomeRows.defaults(l("recommendations", "continue_watching"));
        HomeRows.State r = HomeRows.resolve(d,
                l("recent_tv", "watchlist", "recent_apps", "recommendations", "continue_watching"),
                l("watchlist"), null);
        assertEquals(l("recent_tv", "watchlist", "recent_apps", "recommendations", "continue_watching"), r.order());
        assertEquals(l("recent_tv", "recent_apps", "recommendations", "continue_watching"), shown(r));
    }

    @Test public void aChosenOrderWithoutChosenSwitchesKeepsTheDefaultSwitches() {
        HomeRows.State d = HomeRows.defaults(l("recommendations", "continue_watching"));
        HomeRows.State r = HomeRows.resolve(d, HomeRows.ALL, null, null);
        assertEquals(HomeRows.ALL, r.order());
        assertEquals(l("continue_watching", "recommendations"), shown(r));
    }

    @Test public void chosenSwitchesWithoutAChosenOrderKeepTheDefaultOrder() {
        HomeRows.State d = HomeRows.defaults(l("recommendations", "continue_watching"));
        HomeRows.State r = HomeRows.resolve(d, null, HomeRows.ALL, null);
        assertEquals(d.order(), r.order());
        assertTrue(shown(r).isEmpty());
    }

    @Test public void aChosenOrderMissingARowGetsItBackAtItsPlaceInTheDefaultOrder() {
        HomeRows.State d = HomeRows.defaults(l("recent_tv", "watchlist", "continue_watching"));
        HomeRows.State r = HomeRows.resolve(d, l("recent_apps", "recent_tv"), NONE, null);
        // each missing row follows the row that precedes it in the default order
        assertEquals(l("recent_apps", "recommendations", "recent_tv", "watchlist", "continue_watching"), r.order());
    }

    /** Until now the TV stored only the rows that are on. */
    @Test public void anOldChoiceCountsAsTheRowsThatAreOnAndKeepsTheDefaultOrder() {
        HomeRows.State d = HomeRows.defaults(l("recent_tv", "continue_watching", "recent_apps"));
        HomeRows.State r = HomeRows.resolve(d, null, null, l("continue_watching", "watchlist", "games"));
        assertEquals(d.order(), r.order());
        assertEquals(l("continue_watching", "watchlist"), shown(r));
    }

    @Test public void theNewChoiceBeatsAnOldOneLeftInTheFile() {
        HomeRows.State d = HomeRows.defaults(HomeRows.ALL);
        HomeRows.State r = HomeRows.resolve(d, HomeRows.ALL, l("recent_tv"), l("recent_tv"));
        assertEquals(l("continue_watching", "recent_apps", "recommendations", "watchlist"), shown(r));
    }

    /** The strips' row ids are their places on screen: D-pad Down goes to the next id. */
    @Test public void theScreenRowsFollowTheSameOrder() {
        assertTrue(MainActivity.ROW_WATCHING < MainActivity.ROW_RECENT);
        assertTrue(MainActivity.ROW_RECENT < MainActivity.ROW_RECOMMENDED);
        assertTrue(MainActivity.ROW_RECOMMENDED < MainActivity.ROW_WATCHLIST);
        assertTrue(MainActivity.ROW_WATCHLIST < MainActivity.ROW_TV);
    }
}
