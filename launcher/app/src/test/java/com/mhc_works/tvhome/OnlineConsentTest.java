package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class OnlineConsentTest {
    @Test public void aSwitchOnWithoutTheViewersAgreementSendsNothing() {
        // The default, a theme or a profile pushed over ADB can turn the switch on; none of them is the viewer's Agree.
        assertFalse(OnlineConsent.maySend(false, true));
    }

    @Test public void agreedButTheSwitchOffSendsNothing() {
        assertFalse(OnlineConsent.maySend(true, false));
        assertFalse(OnlineConsent.maySend(false, false));
    }

    @Test public void agreedAndTheSwitchOnSends() {
        assertTrue(OnlineConsent.maySend(true, true));
    }

    @Test public void declineStoresEveryOnlineSwitchOffAndNothingElse() throws Exception {
        // Settings shows them off after Decline; stored off too, a later Agree unlocks only what the viewer turns on.
        JSONObject config = new JSONObject().put("senderlogo", true).put("columns", 5);
        OnlineConsent.declined(config);
        assertFalse(config.getBoolean("senderlogo"));
        assertFalse(config.getBoolean("online_artwork"));
        assertFalse(config.getBoolean(ConfigKeys.RATINGS.name));
        assertEquals(5, config.getInt("columns"));
        assertEquals(4, config.length());
    }
}
