package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.mhc_works.tvhome.Zugriffshinweis.Access;
import com.mhc_works.tvhome.Zugriffshinweis.Target;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class ZugriffshinweisTest {
    private static final Set<Access> ALL = EnumSet.allOf(Access.class);
    private static final Set<Access> NONE = EnumSet.noneOf(Access.class);

    @Test public void everythingThereShowsNoHint() {
        assertTrue(Zugriffshinweis.decide(ALL, ALL, ALL, NONE, true).isEmpty());
    }

    @Test public void nothingThereAsksForEachInOrder() {
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, NONE, ALL, NONE, false);
        assertEquals(5, hints.size());
        assertHint(hints.get(0), Access.HOME_CHOICE, Target.PAGE);
        // The key services lead to the consent screen first, never straight to the accessibility page.
        assertHint(hints.get(1), Access.KEY_SERVICES, Target.CONSENT);
        assertHint(hints.get(2), Access.NOTIFICATIONS, Target.PAGE);
        assertHint(hints.get(3), Access.USAGE, Target.PAGE);
        assertHint(hints.get(4), Access.CHANNELS, Target.DIALOG);
    }

    @Test public void aMissingPageSaysItCannotBeDoneOnThisTv() {
        Set<Access> pages = EnumSet.of(Access.NOTIFICATIONS, Access.USAGE);
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, NONE, pages, NONE, false);
        // Without a Home-choice page the key services take the Home button, so the hint leads to Permissions.
        assertHint(hints.get(0), Access.HOME_CHOICE, Target.PERMISSIONS);
        assertHint(hints.get(1), Access.KEY_SERVICES, Target.UNAVAILABLE);
        assertHint(hints.get(2), Access.NOTIFICATIONS, Target.PAGE);
        // The platform dialog needs no page of the TV.
        assertHint(hints.get(4), Access.CHANNELS, Target.DIALOG);
    }

    @Test public void noHomePageAndKeysGrantedGivesNoHint() {
        Set<Access> pages = EnumSet.complementOf(EnumSet.of(Access.HOME_CHOICE));
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, EnumSet.of(Access.KEY_SERVICES), pages, NONE, true);
        assertEquals(Access.NOTIFICATIONS, hints.get(0).access);
    }

    @Test public void aFunctionSwitchedOffAsksForNothing() {
        // Recent apps switched off: usage access is not needed, so no hint for it.
        Set<Access> needed = EnumSet.complementOf(EnumSet.of(Access.USAGE));
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(needed, EnumSet.complementOf(EnumSet.of(Access.USAGE)),
                ALL, NONE, true);
        assertTrue(hints.isEmpty());
    }

    @Test public void aDismissedHintStaysAway() {
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, NONE, ALL, EnumSet.of(Access.HOME_CHOICE), false);
        assertEquals(4, hints.size());
        assertHint(hints.get(0), Access.KEY_SERVICES, Target.CONSENT);
    }

    @Test public void aLostAccessAsksAgainThoughOnceDismissed() {
        Set<Access> dismissed = EnumSet.of(Access.USAGE);
        // Usage access granted at one start: the dismissal ends with it.
        dismissed = Zugriffshinweis.stillDismissed(dismissed, ALL);
        // Lost again at the next start: the hint is back.
        Set<Access> lost = EnumSet.complementOf(EnumSet.of(Access.USAGE));
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, lost, ALL, dismissed, true);
        assertEquals(1, hints.size());
        assertHint(hints.get(0), Access.USAGE, Target.PAGE);
    }

    @Test public void aDismissalOfAnAccessNeverGrantedIsKept() {
        Set<Access> dismissed = EnumSet.of(Access.USAGE);
        assertEquals(dismissed, Zugriffshinweis.stillDismissed(dismissed, EnumSet.of(Access.CHANNELS)));
    }

    @Test public void everyFunctionOnNeedsEveryAccess() {
        assertEquals(ALL, Zugriffshinweis.needed(HomeRows.ALL, true, true));
    }

    @Test public void aProfileThatReadsTheBannerNeedsItsConsent() {
        assertTrue(Zugriffshinweis.needed(HomeRows.ALL, true, true).contains(Access.BANNER));
        assertTrue(!Zugriffshinweis.needed(HomeRows.ALL, true, false).contains(Access.BANNER));
    }

    @Test public void theBannerConsentIsAskedOnceTheKeyServicesAreOn() {
        Set<Access> granted = EnumSet.complementOf(EnumSet.of(Access.BANNER));
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, granted, NONE, NONE, true);
        assertEquals(1, hints.size());
        // The consent dialog needs no page of the TV.
        assertHint(hints.get(0), Access.BANNER, Target.CONSENT);
    }

    @Test public void withTheKeyServicesOffTheirConsentNamesTheBannerAlready() {
        Set<Access> granted = EnumSet.complementOf(EnumSet.of(Access.KEY_SERVICES, Access.BANNER));
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, granted, ALL, NONE, false);
        assertEquals(1, hints.size());
        assertHint(hints.get(0), Access.KEY_SERVICES, Target.CONSENT);
    }

    @Test public void theBannerReaderAloneOnAsksForTheBanner() {
        // INPUT_KEY_SERVICE=1 only: the Home button service is off, but the service that reads the banner is on.
        Set<Access> granted = EnumSet.complementOf(EnumSet.of(Access.KEY_SERVICES, Access.BANNER));
        Set<Access> keysDismissed = EnumSet.of(Access.KEY_SERVICES);
        List<Zugriffshinweis> hints = Zugriffshinweis.decide(ALL, granted, ALL, keysDismissed, true);
        assertEquals(1, hints.size());
        assertHint(hints.get(0), Access.BANNER, Target.CONSENT);
    }

    @Test public void aDeclinedBannerConsentStaysAway() {
        Set<Access> granted = EnumSet.complementOf(EnumSet.of(Access.BANNER));
        assertTrue(Zugriffshinweis.decide(ALL, granted, ALL, EnumSet.of(Access.BANNER), true).isEmpty());
    }

    @Test public void noRowThatReadsTheChannelListAndNoTvTabNeedsNoChannelList() {
        Set<Access> needed = Zugriffshinweis.needed(Arrays.asList(HomeRows.RECENT_APPS, HomeRows.WATCHLIST), false,
                true);
        assertEquals(EnumSet.complementOf(EnumSet.of(Access.CHANNELS)), needed);
    }

    @Test public void eachRowThatReadsTheChannelListNeedsIt() {
        for (String row : Arrays.asList(HomeRows.CONTINUE_WATCHING, HomeRows.RECOMMENDATIONS, HomeRows.RECENT_TV)) {
            Set<Access> needed = Zugriffshinweis.needed(Collections.singletonList(row), false, false);
            assertTrue(row, needed.contains(Access.CHANNELS));
        }
        // The TV tab lists the channels too.
        assertTrue(Zugriffshinweis.needed(Collections.<String>emptyList(), true, false).contains(Access.CHANNELS));
    }

    @Test public void recentAppsOffNeedsNoUsageAccess() {
        Set<Access> needed = Zugriffshinweis.needed(Collections.singletonList(HomeRows.RECENT_TV), true, false);
        assertTrue(!needed.contains(Access.USAGE));
    }

    private static void assertHint(Zugriffshinweis hint, Access access, Target target) {
        assertEquals(access, hint.access);
        assertEquals(target, hint.target);
    }
}
