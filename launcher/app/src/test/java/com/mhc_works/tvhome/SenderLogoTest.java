package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public class SenderLogoTest {
    private static final long DAY = 24L * 60 * 60 * 1000;

    @Test public void plainNameBecomesItsFileStem() {
        assertEquals(Arrays.asList("rtl"), SenderLogo.candidates("RTL"));
        assertEquals(Arrays.asList("kabel-eins"), SenderLogo.candidates("kabel eins"));
    }

    @Test public void qualitySuffixesAreIgnored() {
        assertEquals(Arrays.asList("das-erste"), SenderLogo.candidates("Das Erste HD"));
        assertEquals(Arrays.asList("das-erste"), SenderLogo.candidates("Das Erste"));
        assertEquals(Arrays.asList("das-erste"), SenderLogo.candidates("Das Erste (UHD)"));
        assertEquals(Arrays.asList("vox"), SenderLogo.candidates("VOX FHD"));
        assertEquals(Arrays.asList("arte"), SenderLogo.candidates("arte 4K"));
        assertEquals(Arrays.asList("sixx"), SenderLogo.candidates("sixx SD"));
    }

    @Test public void qualityMarksInTheMiddleAndBracketsGoToo() {
        assertEquals(Arrays.asList("wdr-koln", "wdr"), SenderLogo.candidates("WDR HD Köln HD (Internet)"));
        assertEquals(Arrays.asList("ndr-fernsehen-hh", "ndr-fernsehen", "ndr"), SenderLogo.candidates("NDR Fernsehen HH HD"));
        assertEquals(Arrays.asList("hr-fernsehen", "hr"), SenderLogo.candidates("hr-fernsehen HD"));
        assertEquals(Arrays.asList("ndr-fs-nds", "ndr-fs", "ndr"), SenderLogo.candidates("NDR FS NDS HD"));
    }

    @Test public void trailingPlusGoesButRtlPlusStays() {
        assertEquals(Arrays.asList("sport1"), SenderLogo.candidates("Sport1+"));
        assertEquals(Arrays.asList("rtl-plus"), SenderLogo.candidates("RTL+"));
    }

    @Test public void umlautsAreFolded() {
        assertEquals(Arrays.asList("munchen-tv"), SenderLogo.candidates("München TV"));
    }

    @Test public void punctuationBecomesOneDash() {
        assertEquals(Arrays.asList("sat-1"), SenderLogo.candidates("SAT.1 HD"));
    }

    @Test public void regionalVariantFallsBackToTheStation() {
        assertEquals(Arrays.asList("wdr-koln", "wdr"), SenderLogo.candidates("WDR Köln HD"));
        assertEquals(Arrays.asList("ndr-hamburg", "ndr"), SenderLogo.candidates("NDR Hamburg"));
    }

    @Test public void aliasesMapNamesThatDiffer() {
        assertEquals(Arrays.asList("das-erste"), SenderLogo.candidates("ARD"));
        assertEquals(Arrays.asList("zdf-neo"), SenderLogo.candidates("ZDFneo HD"));
        assertEquals(Arrays.asList("one"), SenderLogo.candidates("ONE"));
        assertEquals(Arrays.asList("hse"), SenderLogo.candidates("HSE24 HD"));
        assertEquals(Arrays.asList("zdf-info"), SenderLogo.candidates("ZDFinfo HD"));
        assertEquals(Arrays.asList("qvc"), SenderLogo.candidates("QVC 2 HD"));
        assertEquals(Arrays.asList("euronews-deutsch"), SenderLogo.candidates("Euronews HD (connect)"));
        assertEquals(Arrays.asList("deluxe-music"), SenderLogo.candidates("DELUXE MUSIK TV"));
        assertEquals(Arrays.asList("br-fernsehen-nord", "br-fernsehen", "br"), SenderLogo.candidates("BR Fernsehen Nord HD"));
    }

    @Test public void nothingUsableGivesNoCandidates() {
        assertEquals(Collections.emptyList(), SenderLogo.candidates(null));
        assertEquals(Collections.emptyList(), SenderLogo.candidates("  "));
        assertEquals(Collections.emptyList(), SenderLogo.candidates("HD"));
    }

    @Test public void alternativeVariantsAreNeverPicked() {
        assertEquals(Collections.emptyList(), SenderLogo.candidates("Foo Alt"));
        assertEquals(Collections.emptyList(), SenderLogo.candidates("Foo HZ"));
    }

    @Test public void urlPointsAtTheGermanFolder() {
        assertEquals("https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/germany/das-erste-de.png",
                SenderLogo.url("das-erste"));
    }

    @Test public void logoHitsLive90DaysMissesSeven() {
        long ttl = ArtworkIndex.hitTtl("logo2:das-erste");
        ArtworkIndex.Entry hit = new ArtworkIndex.Entry("u", "f.png", 0, false);
        ArtworkIndex.Entry miss = new ArtworkIndex.Entry("", null, 0, true);
        assertTrue(hit.fresh(89 * DAY, ttl));
        assertFalse(hit.fresh(91 * DAY, ttl));
        assertTrue(miss.fresh(6 * DAY, ttl));
        assertFalse(miss.fresh(8 * DAY, ttl));
    }

    @Test public void otherKeysKeepTheirSixtyDays() {
        assertEquals(60 * DAY, ArtworkIndex.hitTtl("tmdb:portal 2"));
    }

    @Test public void pruneKeepsA70DayOldLogoButDropsA70DayOldOther() {
        ArtworkIndex index = new ArtworkIndex();
        index.put("logo2:rtl", new ArtworkIndex.Entry("u", "a.png", 0, false));
        index.put("tmdb:portal 2", new ArtworkIndex.Entry("u", "b.jpg", 0, false));
        assertEquals(Arrays.asList("b.jpg"), index.prune(70 * DAY));
        assertNotNull(index.get("logo2:rtl"));
        assertNull(index.get("tmdb:portal 2"));
    }

    @Test public void cachedLogoFileIsOnlyAFreshHit() {
        String key = "logo2:das-erste";
        ArtworkIndex index = new ArtworkIndex();
        index.put(key, new ArtworkIndex.Entry("u", "f.png", 0, false));
        index.put("logo2:zzz", new ArtworkIndex.Entry("", null, 0, true));
        assertEquals("f.png", ArtworkIndex.cachedFile(index.get(key), key, 89 * DAY));
        assertNull(ArtworkIndex.cachedFile(index.get(key), key, 91 * DAY));
        assertNull(ArtworkIndex.cachedFile(index.get("logo2:zzz"), "logo2:zzz", DAY));
        assertNull(ArtworkIndex.cachedFile(null, key, 0));
    }

    @Test public void onlyNotFoundAnswersAreMisses() {
        assertTrue(ArtworkIndex.isMiss(404));
        assertTrue(ArtworkIndex.isMiss(403));
        // no network, a rate limit or a server error is a failure, asked again at the next focus
        assertFalse(ArtworkIndex.isMiss(429));
        assertFalse(ArtworkIndex.isMiss(500));
        assertFalse(ArtworkIndex.isMiss(503));
        assertFalse(ArtworkIndex.isMiss(0));
    }
}
