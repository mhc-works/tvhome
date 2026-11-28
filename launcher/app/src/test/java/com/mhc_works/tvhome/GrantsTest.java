package com.mhc_works.tvhome;

import org.junit.Test;

import static org.junit.Assert.*;

public class GrantsTest {
    private static final String PKG = "com.mhc_works.tvhome";
    private static final String INPUT = PKG + "/" + PKG + ".InputKeyService";

    @Test public void componentListedInLongOrShortForm() {
        assertTrue(Grants.componentListed("x.y/x.y.S:" + INPUT, PKG, PKG + ".InputKeyService"));
        assertTrue(Grants.componentListed(PKG + "/.InputKeyService", PKG, PKG + ".InputKeyService"));
        assertFalse(Grants.componentListed(PKG + "/.HomeKeyService", PKG, PKG + ".InputKeyService"));
        assertFalse(Grants.componentListed(null, PKG, PKG + ".InputKeyService"));
    }

    @Test public void theKeyServicesPageIsOnlyReachedThroughTheConsent() {
        // KeyConsent opens the accessibility page; a plain page lookup must not hand it out.
        assertNull(Grants.page(Zugriffshinweis.Access.KEY_SERVICES));
    }
}
