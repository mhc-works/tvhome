package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

/** Plain JVM tests for live_tv_banner: the key's two view ids, and the station a banner names. */
public class LiveTvBannerTest {
    private static final String PKG = "fake.livetv";

    private static TvChannels.Channel ch(long id, String number, String name) {
        return new TvChannels.Channel(id, "fake.pkg/.Tuner/HW0", number, name);
    }

    private static final List<TvChannels.Channel> CHANNELS = Arrays.asList(
            ch(11, "1", "Das Erste HD"), ch(12, "3", "RTL Television"), ch(13, "4", "Regional"),
            ch(14, "40", "Regional"));

    private static Long id(String number, String name) {
        TvChannels.Channel c = LiveTvBanner.match(number, name, CHANNELS);
        return c == null ? null : c.id;
    }

    @Test public void keyNamesTheNumberAndTheNameView() {
        LiveTvBanner.Ids ids = LiveTvBanner.ids("num, name", PKG);
        assertEquals(PKG + ":id/num", ids.number);
        assertEquals(PKG + ":id/name", ids.name);
    }

    @Test public void emptyOrHalfKeyIsOff() {
        assertNull(LiveTvBanner.ids("", PKG));
        assertNull(LiveTvBanner.ids("num", PKG));
        assertNull(LiveTvBanner.ids("num,", PKG));
        assertNull(LiveTvBanner.ids("num,name", ""));
    }

    @Test public void aBannerCountsAgainOnlyAfterItWasGone() {
        assertTrue(LiveTvBanner.fresh("3\nRTL", null, 0));
        assertTrue(LiveTvBanner.fresh("3\nRTL", "2\nZDF", 100));
        assertFalse(LiveTvBanner.fresh("3\nRTL", "3\nRTL", LiveTvBanner.GONE_MS));
        assertTrue(LiveTvBanner.fresh("3\nRTL", "3\nRTL", LiveTvBanner.GONE_MS + 1));
    }

    @Test public void numberAndNameFindTheStation() {
        assertEquals(Long.valueOf(12), id(" 3 ", "rtl television"));
    }

    @Test public void sameNameTwiceIsSettledByTheNumber() {
        assertEquals(Long.valueOf(14), id("40", "Regional"));
    }

    @Test public void uniqueNameIsEnoughWhenTheNumberDiffers() {
        assertEquals(Long.valueOf(11), id("101", "Das Erste HD"));
    }

    @Test public void noGuessWithoutAClearStation() {
        assertNull(id("7", "Regional"));
        assertNull(id("3", "Unknown"));
        assertNull(id("3", " "));
        assertNull(id(null, null));
        assertNull(LiveTvBanner.match("3", "RTL Television", Collections.emptyList()));
    }
}
