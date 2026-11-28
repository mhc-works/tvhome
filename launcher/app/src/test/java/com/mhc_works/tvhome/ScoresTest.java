package com.mhc_works.tvhome;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

/** OMDb answers as recorded (trimmed to the fields read); no network. */
public class ScoresTest {
    private static final int FILM = Recommendations.FILM, SERIES = Recommendations.SERIES, UNKNOWN = Recommendations.UNKNOWN;

    private static final String INCEPTION = "{\"Title\":\"Inception\",\"Year\":\"2010\",\"Type\":\"movie\","
            + "\"Ratings\":[{\"Source\":\"Internet Movie Database\",\"Value\":\"8.8/10\"},"
            + "{\"Source\":\"Rotten Tomatoes\",\"Value\":\"87%\"},{\"Source\":\"Metacritic\",\"Value\":\"74/100\"}],"
            + "\"Metascore\":\"74\",\"imdbRating\":\"8.8\",\"imdbVotes\":\"2,600,000\",\"Response\":\"True\"}";
    private static final String SEVERANCE = "{\"Title\":\"Severance\",\"Year\":\"2022–\",\"Type\":\"series\","
            + "\"Ratings\":[{\"Source\":\"Internet Movie Database\",\"Value\":\"8.7/10\"}],"
            + "\"Metascore\":\"N/A\",\"imdbRating\":\"8.7\",\"Response\":\"True\"}";
    private static final String FARGO_FILM = "{\"Title\":\"Fargo\",\"Year\":\"1996\",\"Type\":\"movie\","
            + "\"Ratings\":[{\"Source\":\"Internet Movie Database\",\"Value\":\"8.1/10\"},"
            + "{\"Source\":\"Rotten Tomatoes\",\"Value\":\"94%\"},{\"Source\":\"Metacritic\",\"Value\":\"86/100\"}],"
            + "\"Metascore\":\"86\",\"imdbRating\":\"8.1\",\"Response\":\"True\"}";
    private static final String NOTHING = "{\"Title\":\"Some Doc\",\"Year\":\"2021\",\"Type\":\"movie\","
            + "\"Ratings\":[],\"Metascore\":\"N/A\",\"imdbRating\":\"N/A\",\"Response\":\"True\"}";
    private static final String NOT_FOUND = "{\"Response\":\"False\",\"Error\":\"Movie not found!\"}";

    @Test public void exactMatchWithAllThreeSources() {
        assertEquals("IMDb 8.8 · RT 87 % · MC 74", Scores.line("Inception", FILM, 2010, INCEPTION));
        // Case and spacing do not matter; an unknown kind and year do not stop a match.
        assertEquals("IMDb 8.8 · RT 87 % · MC 74", Scores.line("  inception ", UNKNOWN, 0, INCEPTION));
    }

    @Test public void aSeriesWithImdbOnly() {
        assertEquals("IMDb 8.7", Scores.line("Severance", SERIES, 0, SEVERANCE));
        // A season from within the run still matches the series.
        assertEquals("IMDb 8.7", Scores.line("Severance", SERIES, 2025, SEVERANCE));
        assertNull(Scores.line("Severance", SERIES, 2019, SEVERANCE));
    }

    @Test public void aDifferentTitleGivesNothing() {
        assertNull(Scores.line("Inception 2", FILM, 0, INCEPTION));
        assertNull(Scores.line("Incepti0n", UNKNOWN, 0, INCEPTION));
    }

    @Test public void aFilmIsNotTheSeriesOfTheSameName() {
        assertNull(Scores.line("Fargo", SERIES, 0, FARGO_FILM));
        assertEquals("IMDb 8.1 · RT 94 % · MC 86", Scores.line("Fargo", FILM, 0, FARGO_FILM));
    }

    @Test public void anotherYearGivesNothing() {
        assertNull(Scores.line("Inception", FILM, 2011, INCEPTION));
    }

    @Test public void valuesNotAvailableGiveNothing() {
        assertNull(Scores.line("Some Doc", FILM, 2021, NOTHING));
    }

    @Test public void anErrorAnswerGivesNothing() {
        assertNull(Scores.line("Inception", FILM, 0, NOT_FOUND));
        assertNull(Scores.line("Inception", FILM, 0, "{\"Response\":\"False\",\"Error\":\"Invalid API key!\"}"));
    }

    @Test public void malformedTextGivesNothing() {
        assertNull(Scores.line("Inception", FILM, 0, "<html>502 Bad Gateway</html>"));
        assertNull(Scores.line("Inception", FILM, 0, ""));
        assertNull(Scores.line("Inception", FILM, 0, null));
        assertNull(Scores.line(null, FILM, 0, INCEPTION));
        assertNull(Scores.line("Inception", FILM, 0, "{\"Title\":\"Inception\",\"Type\":\"movie\",\"Response\":\"True\","
                + "\"imdbRating\":\"great\",\"Ratings\":\"none\"}"));
    }

    @Test public void answersAndMissesAreKeptThenExpire() throws Exception {
        JSONObject cache = new JSONObject();
        String hit = Scores.cacheKey("Inception", FILM, 2010), miss = Scores.cacheKey("Nope", FILM, 0);
        Scores.remember(cache, hit, "IMDb 8.8", 1000);
        Scores.remember(cache, miss, null, 1000);
        assertEquals("IMDb 8.8", Scores.cached(cache, hit, 2000));
        assertEquals("", Scores.cached(cache, miss, 2000));
        assertNull(Scores.cached(cache, miss, 1000 + Scores.MISS_MS));
        assertNull(Scores.cached(cache, hit, 1000 + Scores.HIT_MS));
        assertNull(Scores.cached(cache, Scores.cacheKey("Other", FILM, 0), 2000));
        assertEquals(Scores.cacheKey(" inception", FILM, 2010), hit);
    }

    @Test public void theCacheDropsTheOldestPastItsSize() throws Exception {
        JSONObject cache = new JSONObject();
        for (int i = 0; i <= Scores.MAX_ENTRIES; i++) Scores.remember(cache, "t" + i, "IMDb 7", 1000 + i);
        assertEquals(Scores.MAX_ENTRIES, cache.length());
        assertFalse(cache.has("t0"));
        assertTrue(cache.has("t" + Scores.MAX_ENTRIES));
    }
}
