package com.mhc_works.tvhome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KeyConsentTest {
    @Test public void neverAgreedShowsTheConsent() {
        assertTrue(KeyConsent.needed(false, false, false));
        assertTrue(KeyConsent.needed(false, false, true));
    }

    @Test public void agreedToTheKeysOpensThePageDirectly() {
        assertFalse(KeyConsent.needed(true, false, false));
    }

    @Test public void aProfileThatNowReadsTheBannerAsksAgain() {
        // Agreed while the text named key presses only; the banner reading is new, so the viewer is asked again.
        assertTrue(KeyConsent.needed(true, false, true));
    }

    @Test public void agreedToTheBannerCoversBothTexts() {
        assertFalse(KeyConsent.needed(true, true, true));
        assertFalse(KeyConsent.needed(true, true, false));
    }

    @Test public void theBannerIsReadOnlyAfterTheViewerAgreedToIt() {
        assertTrue(KeyConsent.mayReadBanner(true, true));
        // The profile asks, but nobody agreed to a text naming the banner: nothing is read from the screen.
        assertFalse(KeyConsent.mayReadBanner(true, false));
        // An agreement does not turn the reading on when the profile does not ask for it.
        assertFalse(KeyConsent.mayReadBanner(false, true));
        assertFalse(KeyConsent.mayReadBanner(false, false));
    }

    @Test public void onlyTheBannerHintStoresTheAnswerWithoutThePage() {
        // Services on over ADB, profile reads no banner: the Permissions row and the tile still open the page.
        assertFalse(KeyConsent.answerOnly(Zugriffshinweis.Access.KEY_SERVICES));
        assertTrue(KeyConsent.answerOnly(Zugriffshinweis.Access.BANNER));
    }
}
