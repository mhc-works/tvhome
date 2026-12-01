package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.*;

public class ArtworkTest {
    private static final String IMAGES = "[" +
            "{\"id\":1,\"type\":\"poster\",\"main\":true,\"resolutions\":{\"original\":{\"url\":\"https://x/poster.jpg\",\"width\":680,\"height\":1000}}}," +
            "{\"id\":2,\"type\":\"background\",\"main\":false,\"resolutions\":{\"original\":{\"url\":\"https://x/bg-small.jpg\",\"width\":1280,\"height\":720}}}," +
            "{\"id\":3,\"type\":\"background\",\"main\":false,\"resolutions\":{\"original\":{\"url\":\"https://x/bg-large.jpg\",\"width\":3840,\"height\":2160}}}," +
            "{\"id\":4,\"type\":\"background\",\"main\":false,\"resolutions\":{\"original\":{\"url\":\"https://x/bg-nodims.jpg\"}}}," +
            "{\"id\":5,\"type\":\"banner\",\"main\":false,\"resolutions\":{\"original\":{\"url\":\"https://x/banner.jpg\",\"width\":758,\"height\":140}}}]";

    @Test public void cacheNameIsTheSha256OfTheKey() {
        // FIPS 180-2 test vector for "abc".
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Artwork.sha256("abc"));
    }

    @Test public void normaliseStripsMarksPunctuationAndCase() {
        assertEquals("the witcher 3 wild hunt", ArtworkPick.normalise("The Witcher® 3: Wild Hunt"));
        assertEquals("portal 2", ArtworkPick.normalise("  PORTAL™   2 "));
        assertEquals("", ArtworkPick.normalise(null));
        assertEquals("", ArtworkPick.normalise("™!"));
    }

    @Test public void backdropIsTheLargestBackground() {
        assertEquals("https://x/bg-large.jpg", backdropUrl(IMAGES));
    }

    @Test public void backdropFallsBackToLandscapeBanner() {
        String json = "[" +
                "{\"type\":\"poster\",\"resolutions\":{\"original\":{\"url\":\"https://x/p.jpg\",\"width\":680,\"height\":1000}}}," +
                "{\"type\":\"banner\",\"resolutions\":{\"original\":{\"url\":\"https://x/b.jpg\",\"width\":758,\"height\":140}}}]";
        assertEquals("https://x/b.jpg", backdropUrl(json));
    }

    @Test public void postersAndBrokenJsonGiveNothing() {
        String posters = "[{\"type\":\"poster\",\"resolutions\":{\"original\":{\"url\":\"https://x/p.jpg\",\"width\":680,\"height\":1000}}}]";
        assertNull(backdropUrl(posters));
        assertNull(backdropUrl("[]"));
        assertNull(backdropUrl("not json"));
    }

    @Test public void hitsLast60DaysAndMissesSeven() {
        long t0 = 1_000_000L;
        long day = 24L * 60 * 60 * 1000;
        ArtworkIndex.Entry hit = new ArtworkIndex.Entry("u", "f.jpg", t0, false);
        ArtworkIndex.Entry miss = new ArtworkIndex.Entry("", null, t0, true);
        assertTrue(hit.fresh(t0 + 59 * day));
        assertFalse(hit.fresh(t0 + 61 * day));
        assertTrue(miss.fresh(t0 + 6 * day));
        assertFalse(miss.fresh(t0 + 8 * day));
    }

    @Test public void pruneDropsExpiredAndReturnsTheirFiles() {
        long day = 24L * 60 * 60 * 1000;
        ArtworkIndex index = new ArtworkIndex();
        index.put("a", new ArtworkIndex.Entry("u", "a.jpg", 0, false));
        index.put("b", new ArtworkIndex.Entry("", null, 0, true));
        index.put("c", new ArtworkIndex.Entry("u", "c.jpg", 70 * day, false));
        assertEquals(Collections.singletonList("a.jpg"), index.prune(70 * day));
        assertNull(index.get("a"));
        assertNull(index.get("b"));
        assertNotNull(index.get("c"));
    }

    @Test public void evictionDropsOldestFirstUntilUnderBudgetAndSparesKeep() {
        List<ArtworkIndex.CacheFile> files = Arrays.asList(
                new ArtworkIndex.CacheFile("new", 10, 300),
                new ArtworkIndex.CacheFile("old", 10, 100),
                new ArtworkIndex.CacheFile("mid", 10, 200));
        assertEquals(Collections.emptyList(), ArtworkIndex.evict(files, 30, null));
        assertEquals(Collections.singletonList("old"), ArtworkIndex.evict(files, 20, null));
        assertEquals(Arrays.asList("old", "mid"), ArtworkIndex.evict(files, 10, null));
        assertEquals(Arrays.asList("mid", "new"), ArtworkIndex.evict(files, 10, "old"));
    }

    @Test public void forgetMissingKeepsMissesAndDropsEvictedHits() {
        ArtworkIndex index = new ArtworkIndex();
        index.put("gone", new ArtworkIndex.Entry("u", "gone.jpg", 1, false));
        index.put("here", new ArtworkIndex.Entry("u", "here.jpg", 1, false));
        index.put("miss", new ArtworkIndex.Entry("", null, 1, true));
        index.forgetMissing(new HashSet<>(Collections.singletonList("here.jpg")));
        assertNull(index.get("gone"));
        assertNotNull(index.get("here"));
        assertNotNull(index.get("miss"));
    }

    @Test public void indexSurvivesAJsonRoundTrip() {
        ArtworkIndex index = new ArtworkIndex();
        index.put("show:breaking bad", new ArtworkIndex.Entry("https://x/a.jpg", "a.jpg", 42, false));
        index.put("tmdb:nothing", new ArtworkIndex.Entry("", null, 7, true));
        ArtworkIndex back = ArtworkIndex.fromJson(index.toJson());
        assertEquals("a.jpg", back.get("show:breaking bad").file);
        assertEquals(42, back.get("show:breaking bad").fetchedAt);
        assertTrue(back.get("tmdb:nothing").miss);
        assertNull(back.get("tmdb:nothing").file);
        assertNull(ArtworkIndex.fromJson("garbage").get("x"));
    }

    @Test public void titleVariantsDropEpisodeNoiseThenSplitAtSeparators() {
        assertEquals(Arrays.asList("Folge 1 | Vanished \u2013 Vertraust du ihm (S01/E01)", "Vanished \u2013 Vertraust du ihm", "Vanished", "Vertraust du ihm"),
                ArtworkPick.titleVariants("Folge 1 | Vanished \u2013 Vertraust du ihm (S01/E01)"));
        assertEquals(Arrays.asList("Das Vergessen \u00B7 Spurlos im Moor", "Das Vergessen", "Spurlos im Moor"),
                ArtworkPick.titleVariants("Das Vergessen \u00B7 Spurlos im Moor"));
        assertEquals(Arrays.asList("Lupin S4E2", "Lupin"), ArtworkPick.titleVariants("Lupin S4E2"));
        assertEquals(Arrays.asList("Natur - die Geschichte unseres Planeten - Natur - die Geschichte unseres Planeten",
                "Natur - die Geschichte unseres Planeten", "die Geschichte unseres Planeten"),
                ArtworkPick.titleVariants("Natur - die Geschichte unseres Planeten - Natur - die Geschichte unseres Planeten"));
        assertEquals(Arrays.asList("Dune (2021)", "Dune"), ArtworkPick.titleVariants("Dune (2021)"));
    }

    @Test public void titleVariantsKeepPlainTitlesAndSkipShortParts() {
        assertEquals(Collections.singletonList("Crystal Wall"), ArtworkPick.titleVariants("Crystal Wall"));
        assertEquals(Collections.singletonList("Up - 2"), ArtworkPick.titleVariants("Up - 2"));
        assertTrue(ArtworkPick.titleVariants(null).isEmpty());
        assertTrue(ArtworkPick.titleVariants("  ").isEmpty());
    }

    private static final String TMDB_SEARCH = "{\"results\":[" +
            "{\"id\":7,\"media_type\":\"tv\",\"name\":\"Mayday \u2013 Alarm im Cockpit\",\"original_name\":\"Mayday\",\"first_air_date\":\"2003-01-01\",\"backdrop_path\":\"/old.jpg\"}," +
            "{\"id\":7,\"media_type\":\"movie\",\"title\":\"Mayday\",\"original_title\":\"Mayday\",\"release_date\":\"2026-05-01\",\"backdrop_path\":\"/film.jpg\"}," +
            "{\"id\":7,\"media_type\":\"person\",\"name\":\"Mayday\",\"backdrop_path\":\"/person.jpg\"}," +
            "{\"id\":7,\"media_type\":\"tv\",\"name\":\"Mayday\",\"first_air_date\":\"1998-01-01\",\"backdrop_path\":null}]}";

    @Test public void tmdbNeedsTheSameNameNotTheFirstResult() {
        assertEquals("/film.jpg", tmdbBackdrop(TMDB_SEARCH, "Mayday", Recommendations.UNKNOWN, 0));
        assertEquals("/old.jpg", tmdbBackdrop(TMDB_SEARCH, "Mayday \u2013 Alarm im Cockpit", Recommendations.UNKNOWN, 0));
        assertNull(tmdbBackdrop(TMDB_SEARCH, "Alarm", Recommendations.UNKNOWN, 0));
    }

    @Test public void tmdbHonoursKindAndFilmYear() {
        assertEquals("/film.jpg", tmdbBackdrop(TMDB_SEARCH, "Mayday", Recommendations.FILM, 2026));
        assertEquals("/film.jpg", tmdbBackdrop(TMDB_SEARCH, "Mayday", Recommendations.FILM, 2025));
        assertNull(tmdbBackdrop(TMDB_SEARCH, "Mayday", Recommendations.FILM, 2019));
        // An app's kind is a hint: a series asked for still finds the film when no series is called that.
        assertEquals("/film.jpg", tmdbBackdrop(TMDB_SEARCH, "Mayday", Recommendations.SERIES, 0));
        assertEquals("/old.jpg", tmdbBackdrop(TMDB_SEARCH, "Mayday \u2013 Alarm im Cockpit", Recommendations.FILM, 2026));
        assertNull(tmdbBackdrop("not json", "Mayday", Recommendations.UNKNOWN, 0));
    }

    @Test public void tvmazeVariantMustBeNamedExactly() {
        assertTrue(ArtworkPick.showNamed("{\"id\":1,\"name\":\"Vanished\"}", "vanished"));
        assertFalse(ArtworkPick.showNamed("{\"id\":1,\"name\":\"Vanished Planet\"}", "Vanished"));
        assertFalse(ArtworkPick.showNamed("oops", "Vanished"));
    }

    @Test public void tmdbWidestBackdropPrefersTextFreeThenWidth() {
        String images = "{\"backdrops\":[" +
                "{\"file_path\":\"/de-wide.jpg\",\"width\":3840,\"height\":2160,\"iso_639_1\":\"de\"}," +
                "{\"file_path\":\"/plain-small.jpg\",\"width\":1280,\"height\":720,\"iso_639_1\":null}," +
                "{\"file_path\":\"/plain-wide.jpg\",\"width\":1920,\"height\":1080,\"iso_639_1\":null}," +
                "{\"file_path\":\"/portrait.jpg\",\"width\":1000,\"height\":1500,\"iso_639_1\":null}]}";
        assertEquals("/plain-wide.jpg", ArtworkPick.widestTmdbBackdrop(images));
        assertEquals("/de-wide.jpg", ArtworkPick.widestTmdbBackdrop(
                "{\"backdrops\":[{\"file_path\":\"/de-wide.jpg\",\"width\":3840,\"height\":2160,\"iso_639_1\":\"de\"}]}"));
        assertNull(ArtworkPick.widestTmdbBackdrop("{\"backdrops\":[]}"));
        assertNull(ArtworkPick.widestTmdbBackdrop("nope"));
    }

    @Test public void tmdbMatchGivesTypeIdAndPath() {
        String json = "{\"results\":[{\"id\":84193,\"media_type\":\"tv\",\"name\":\"Crystal Wall\",\"first_air_date\":\"2025-04-27\",\"backdrop_path\":\"/c.jpg\"}]}";
        ArtworkPick.TmdbMatch match = ArtworkPick.tmdbMatch(json, "crystal wall", Recommendations.SERIES, 0);
        assertEquals("tv", match.type);
        assertEquals("84193", match.id);
        assertEquals("/c.jpg", match.backdrop);
    }

    @Test public void backdropPickSaysHowWideThePictureIs() {
        assertEquals(3840, ArtworkPick.backdropPick(IMAGES).width);
        assertNull(ArtworkPick.backdropPick("[]"));
    }

    private static String backdropUrl(String imagesJson) {
        ArtworkPick.Pick pick = ArtworkPick.backdropPick(imagesJson);
        return pick == null ? null : pick.url;
    }

    private static String tmdbBackdrop(String searchJson, String wanted, int kind, int year) {
        ArtworkPick.TmdbMatch match = ArtworkPick.tmdbMatch(searchJson, wanted, kind, year);
        return match == null ? null : match.backdrop;
    }

    @Test public void withoutAKeyANonSeriesRecommendationAsksNobody() {
        assertFalse(ArtworkPick.asksAnyone(false, false));
        assertTrue(ArtworkPick.asksAnyone(true, false));
        assertTrue(ArtworkPick.asksAnyone(false, true));
        assertTrue(ArtworkPick.asksAnyone(true, true));
    }

    @Test public void theIndexKeyHoldsTitleKindYearAndTheSourcesAsked() {
        String plain = ArtworkPick.showKey("Crystal Wall", Recommendations.SERIES, 0, true, false);
        assertEquals("show:crystal wall|2|0|tvmaze", plain);
        assertEquals("show:crystal wall|2|0|tvmaze|tmdb", ArtworkPick.showKey("Crystal Wall", Recommendations.SERIES, 0, true, true));
        assertEquals("show:mayday|1|2026|tmdb", ArtworkPick.showKey("Mayday", Recommendations.FILM, 2026, false, true));
        assertEquals(plain, ArtworkPick.showKey("  CRYSTAL wall ", Recommendations.SERIES, 0, true, false));
    }

    @Test public void aSmallTvmazePictureWaitsForTmdbOnlyWhenThereIsAKey() {
        assertTrue(ArtworkPick.tvmazeSuffices(1000, false));
        assertFalse(ArtworkPick.tvmazeSuffices(1000, true));
        assertTrue(ArtworkPick.tvmazeSuffices(ArtworkPick.MIN_BACKDROP_WIDTH, true));
        assertTrue(ArtworkPick.tvmazeSuffices(3840, true));
    }

    /** Prime Video bakes "NEUE SERIE", "NEUER FILM" or "TOP 10" into its artwork; other apps' pictures are clean. */
    @Test public void primeVideoArtworkCarriesLabels() {
        assertTrue(ArtworkPick.labelledArt("com.amazon.amazonvideo.livingroom"));
        assertFalse(ArtworkPick.labelledArt("com.netflix.ninja"));
        assertFalse(ArtworkPick.labelledArt(null));
    }

    @Test public void theHeroAsksOnlineForASmallPictureOrALabelledOne() {
        // fillsScreen, labelled, has a title to look up
        assertTrue(ArtworkPick.looksUpOnline(false, false, true));
        assertTrue(ArtworkPick.looksUpOnline(true, true, true));
        assertFalse("a clean full-screen picture asks nobody", ArtworkPick.looksUpOnline(true, false, true));
        assertFalse("nothing to look up", ArtworkPick.looksUpOnline(true, true, false));
        assertFalse(ArtworkPick.looksUpOnline(false, false, false));
    }

    /** TVmaze's backdrops often carry the title and "new series" lettering; TMDB's lookup picks one without text. */
    @Test public void labelledArtSkipsTvmazeWhenTmdbCanAnswer() {
        // tvmaze allowed, labelled art, has a TMDB key
        assertFalse(ArtworkPick.asksTvmaze(true, true, true));
        assertTrue("no key: TVmaze is still better than the badge", ArtworkPick.asksTvmaze(true, true, false));
        assertTrue("clean art keeps the usual order", ArtworkPick.asksTvmaze(true, false, true));
        assertFalse(ArtworkPick.asksTvmaze(false, false, true));
    }

    @Test public void onlyHttpsAddressesMayBeLoaded() {
        assertTrue(Artwork.mayLoad("https://image.tmdb.org/t/p/original/a.jpg"));
        assertTrue(Artwork.mayLoad("HTTPS://example.org/a.jpg"));
        assertFalse(Artwork.mayLoad("http://example.org/a.jpg"));
        assertFalse(Artwork.mayLoad("ftp://example.org/a.jpg"));
        assertFalse(Artwork.mayLoad(""));
    }

    @Test public void aWebAddressInAnySpellingIsNeverReadAsAFile() {
        for (String web : new String[] {"http://example.org/a.jpg", "HTTP://example.org/a.jpg",
                "https://example.org/a.jpg", "Https://example.org/a.jpg"}) {
            assertTrue(web, Artwork.isWeb(web));
        }
        for (String local : new String[] {"/data/a.jpg", "content://media/1", "android.resource://x/1", ""}) {
            assertFalse(local, Artwork.isWeb(local));
        }
    }
}
