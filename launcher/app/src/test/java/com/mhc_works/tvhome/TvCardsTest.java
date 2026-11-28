package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TvCardsTest {
    private static TvCards.Tile channel(String number, String name) {
        return new TvCards.Tile(new TvChannels.Channel(1L, "input/tuner", number, name), null);
    }

    /** The card shows the number as its own figure beside the name; menus and TalkBack read both. */
    @Test public void aChannelShowsItsNumberApartFromItsName() {
        TvCards.Tile t = channel(" 7 ", " Das Erste ");
        assertEquals("7", t.number);
        assertEquals("Das Erste", t.name);
        assertEquals("7 Das Erste", t.title);
    }

    @Test public void aChannelWithoutANumberShowsOnlyItsName() {
        TvCards.Tile t = channel("", "Das Erste");
        assertNull(t.number);
        assertEquals("Das Erste", t.name);
        assertEquals("Das Erste", t.title);
    }

    /** A channel with only a number shows the number as its name, never twice. */
    @Test public void aChannelWithoutANameShowsItsNumberAsTheName() {
        TvCards.Tile t = channel("7", " ");
        assertNull(t.number);
        assertEquals("7", t.name);
        assertEquals("7", t.title);
    }

    @Test public void anInputHasNoNumber() {
        TvCards.Tile t = new TvCards.Tile(new TvInputs.Input("input/1", "HDMI 1", 1007), null, false);
        assertNull(t.number);
        assertEquals("HDMI 1", t.name);
        assertEquals("HDMI 1", t.title);
    }

    /** A station whose Senderlogo is on disk shows the logo in the logo box. */
    @Test public void aStationWithItsLogoShowsTheLogo() {
        assertEquals(TvCards.Face.LOGO, TvFacePick.of(true, true, channel("7", "Das Erste").number != null));
    }

    /** Without a logo, the station's number fills the same box, so logo and no-logo tiles line up. */
    @Test public void aStationWithoutALogoShowsItsNumberInTheLogoBox() {
        assertEquals(TvCards.Face.NUMBER, TvFacePick.of(true, false, channel("17", "KiKA").number != null));
    }

    /** With neither a logo nor a number of its own, a station keeps the TV icon. */
    @Test public void aStationWithoutLogoOrNumberShowsTheIcon() {
        assertEquals(TvCards.Face.ICON, TvFacePick.of(true, false, channel("", "phoenix").number != null));
    }

    @Test public void anInputShowsItsIcon() {
        TvCards.Tile t = new TvCards.Tile(new TvInputs.Input("input/1", "HDMI 1", 1007), null, false);
        assertEquals(TvCards.Face.ICON, TvFacePick.of(t.channel != null, false, t.number != null));
    }
}
