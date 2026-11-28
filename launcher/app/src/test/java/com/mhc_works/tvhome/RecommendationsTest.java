package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.Assert.*;

public class RecommendationsTest {
    private static final long NOW = 1_000_000L;

    private static Recommendations.Program program(String pkg, long channel, boolean visible, long order, String title) {
        return program(pkg, channel, visible, order, title, 0, null);
    }

    private static Recommendations.Program program(String pkg, long channel, boolean visible, long order, String title,
                                                   long endTime, String contentId) {
        return new Recommendations.Program(pkg, channel, visible, channel, order, title, null, null, null, endTime,
                contentId, Recommendations.UNKNOWN, 0);
    }

    private static List<String> titles(List<Recommendations.Program> row) {
        List<String> out = new ArrayList<>();
        for (Recommendations.Program p : row) out.add(p.title);
        return out;
    }

    private static List<String> select(List<Recommendations.Program> programs, List<WatchItem> watching, int limit) {
        return titles(Recommendations.select(programs, watching, pkg -> true, p -> false, NOW, limit, Recommendations.STATIC_DAY));
    }

    @Test public void appsTakeTurnsKeepingTheirOwnOrder() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("a", 1, true, 2, "A2"), program("a", 1, true, 1, "A1"), program("a", 1, true, 3, "A3"),
                program("b", 5, true, 1, "B1"), program("b", 5, true, 2, "B2"),
                program("c", 7, true, 1, "C1"));
        assertEquals(Arrays.asList("A1", "B1", "C1", "A2", "B2", "A3"),
                select(programs, Collections.<WatchItem>emptyList(), 20));
    }

    @Test public void theRowStopsAtTheLimit() {
        List<Recommendations.Program> programs = new ArrayList<>();
        for (int i = 0; i < 30; i++) programs.add(program("a", 1, true, i, "A" + i));
        for (int i = 0; i < 30; i++) programs.add(program("b", 2, true, i, "B" + i));
        List<String> row = select(programs, Collections.<WatchItem>emptyList(), Recommendations.LIMIT);
        assertEquals(20, row.size());
        assertEquals(Arrays.asList("A0", "B0", "A1", "B1"), row.subList(0, 4));
        assertEquals("B9", row.get(19));
    }

    @Test public void onlyVisibleChannelsElseTheFirstOne() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("a", 3, false, 1, "A hidden channel"), program("a", 4, true, 1, "A visible"),
                program("b", 9, false, 1, "B second channel"), program("b", 8, false, 1, "B first channel"),
                program("b", 8, false, 2, "B first channel 2"));
        assertEquals(Arrays.asList("A visible", "B first channel", "B first channel 2"),
                select(programs, Collections.<WatchItem>emptyList(), 20));
    }

    @Test public void visibleChannelsOfAnAppFollowOneAnother() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("a", 2, true, 1, "Second channel"), program("a", 1, true, 1, "First channel"),
                program("a", 1, true, 2, "First channel 2"));
        assertEquals(Arrays.asList("First channel", "First channel 2", "Second channel"),
                select(programs, Collections.<WatchItem>emptyList(), 20));
    }

    @Test public void weiterschauenTitlesAreLeftOutByContentIdAndByTitle() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("a", 1, true, 1, "Other name", 0, "id-7"), program("a", 1, true, 2, "  the SHOW "),
                program("a", 1, true, 3, "New"), program("b", 2, true, 1, "The Show"));
        List<WatchItem> watching = Arrays.asList(
                new WatchItem("a", "id-7", "Film", null, null, null, 1, 0.5f),
                new WatchItem("a", null, "The Show", "S1E2", null, null, 1, 0.5f));
        // The same title from another App is a different title.
        assertEquals(Arrays.asList("New", "The Show"), select(programs, watching, 20));
    }

    @Test public void endedProgrammesAreLeftOut() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("a", 1, true, 1, "Ended", NOW - 1, null), program("a", 1, true, 2, "Ends now", NOW, null),
                program("a", 1, true, 3, "Live", NOW + 60_000, null), program("a", 1, true, 4, "On demand"));
        assertEquals(Arrays.asList("Live", "On demand"), select(programs, Collections.<WatchItem>emptyList(), 20));
    }

    @Test public void appsThatCannotLaunchAreLeftOutAndTakeNoSlot() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("gone", 1, true, 1, "G1"), program("gone", 1, true, 2, "G2"),
                program("b", 2, true, 1, "B1"), program("b", 2, true, 2, "B2"));
        assertEquals(Arrays.asList("B1", "B2"), titles(Recommendations.select(programs,
                Collections.<WatchItem>emptyList(), pkg -> !pkg.equals("gone"), p -> false, NOW, 2, Recommendations.STATIC_DAY)));
    }

    @Test public void hiddenTitlesAndAppsTakeNoSlot() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("a", 1, true, 1, "A1"), program("a", 1, true, 2, "A2"), program("a", 1, true, 3, "A3"),
                program("b", 2, true, 1, "B1"), program("b", 2, true, 2, "B2"),
                program("c", 3, true, 1, "C1"), program("c", 3, true, 2, "C2"));
        java.util.Set<String> hidden = new java.util.HashSet<>(Arrays.asList(
                HiddenItems.recommended("a", null, "A1"), HiddenItems.recommendedApp("b")));
        assertEquals(Arrays.asList("A2", "C1", "A3", "C2"), titles(Recommendations.select(programs,
                Collections.<WatchItem>emptyList(), pkg -> true, HomeData.hiddenRecommendations(hidden), NOW, 4, Recommendations.STATIC_DAY)));
    }

    @Test public void untitledAndRepeatedTitlesShowOnce() {
        List<Recommendations.Program> programs = Arrays.asList(
                program("a", 1, true, 1, " "), program("a", 1, true, 2, null), program("a", 1, true, 3, "Film"),
                program("a", 2, true, 1, "film"));
        assertEquals(Collections.singletonList("Film"), select(programs, Collections.<WatchItem>emptyList(), 20));
    }

    @Test public void kindAndYearFromTheProvider() {
        assertEquals(Recommendations.FILM, Recommendations.kind(android.media.tv.TvContract.PreviewPrograms.TYPE_MOVIE));
        assertEquals(Recommendations.SERIES,
                Recommendations.kind(android.media.tv.TvContract.PreviewPrograms.TYPE_TV_EPISODE));
        assertEquals(Recommendations.UNKNOWN, Recommendations.kind(android.media.tv.TvContract.PreviewPrograms.TYPE_CLIP));
        assertEquals(2019, Recommendations.year("2019-05-01"));
        assertEquals(2019, Recommendations.year("2019"));
        assertEquals(0, Recommendations.year("May 2019"));
        assertEquals(0, Recommendations.year(null));
    }

    private static List<String> shownAfterHiding(Set<String> hidden, int reserve, int limit) {
        List<Recommendations.Program> programs = new ArrayList<>();
        for (int i = 0; i < 6; i++) programs.add(program("a", 1, true, i, "A" + i));
        for (int i = 0; i < 6; i++) programs.add(program("b", 2, true, i, "B" + i));
        List<Recommendations.Program> loaded = Recommendations.select(programs, Collections.<WatchItem>emptyList(),
                pkg -> true, p -> false, NOW, reserve, Recommendations.STATIC_DAY);
        return titles(HiddenItems.visible(loaded, HomeData.hiddenRecommendations(hidden), limit));
    }

    @Test public void hidingATitleKeepsTheOthersInPlaceAndAppendsTheNext() {
        assertEquals(Arrays.asList("A0", "B0", "A1", "B1"), shownAfterHiding(Collections.<String>emptySet(), 8, 4));
        assertEquals(Arrays.asList("A0", "A1", "B1", "A2"),
                shownAfterHiding(Collections.singleton(HiddenItems.recommended("b", null, "B0")), 8, 4));
    }

    @Test public void hidingAWholeAppKeepsTheOthersInPlaceAndAppendsTheNext() {
        assertEquals(Arrays.asList("B0", "B1", "B2", "B3"),
                shownAfterHiding(Collections.singleton(HiddenItems.recommendedApp("a")), 8, 4));
    }

    @Test public void withTooLittleReserveTheRowIsShorter() {
        assertEquals(Arrays.asList("B0", "B1"),
                shownAfterHiding(Collections.singleton(HiddenItems.recommendedApp("a")), 4, 4));
    }

    private static List<Recommendations.Program> pool(String pkg, int n) {
        List<Recommendations.Program> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(program(pkg, 1, true, i, pkg.toUpperCase() + i));
        return out;
    }

    private static List<String> onDay(List<Recommendations.Program> programs, long day, Predicate<Recommendations.Program> hidden) {
        return titles(Recommendations.select(programs, Collections.<WatchItem>emptyList(), pkg -> true, hidden, NOW,
                Recommendations.RESERVE, day));
    }

    @Test public void aLargePoolShowsADifferentWindowEachDayAndTheSameWithinOne() {
        List<Recommendations.Program> programs = pool("a", 100);
        assertEquals(onDay(programs, 5, p -> false), onDay(programs, 5, p -> false));
        assertNotEquals(onDay(programs, 5, p -> false).subList(0, 20), onDay(programs, 6, p -> false).subList(0, 20));
        assertEquals("A5", onDay(programs, 5, p -> false).get(0));
    }

    @Test public void aSmallPoolKeepsAllItsTitles() {
        List<Recommendations.Program> programs = pool("a", 5);
        programs.addAll(pool("b", 5));
        assertEquals(10, onDay(programs, 3, p -> false).size());
        List<Recommendations.Program> single = pool("a", 5);
        assertEquals(Arrays.asList("A0", "A1", "A2", "A3", "A4"), onDay(single, 0, p -> false));
        assertEquals(onDay(single, 0, p -> false), onDay(single, 9, p -> false));
    }

    @Test public void theAppsTakeTurnsInADifferentOrderEachDayButTheSameWithinOne() {
        List<Recommendations.Program> programs = new ArrayList<>();
        for (String pkg : new String[]{"a", "b", "c", "d"}) programs.addAll(pool(pkg, 100));
        java.util.Set<String> firsts = new java.util.HashSet<>();
        for (long day = 0; day < 20; day++) {
            List<String> row = onDay(programs, day, p -> false);
            assertEquals(row, onDay(programs, day, p -> false));
            firsts.add(row.get(0).substring(0, 1));
        }
        assertTrue(firsts.size() > 1);
    }

    @Test public void hidingRefillsFromTheSameTurnedPool() {
        List<Recommendations.Program> programs = pool("a", 100);
        List<String> row = onDay(programs, 10, p -> p.title.equals("A10"));
        assertEquals("A11", row.get(0));
        assertFalse(row.contains("A10"));
    }

    @Test public void theDayStartsAtFourByTheTvsClock() {
        java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
        long day = 86_400_000L * 100;
        assertEquals(99, Recommendations.day(day + 3 * 3_600_000L + 59 * 60_000L, utc));
        assertEquals(100, Recommendations.day(day + 4 * 3_600_000L, utc));
    }

    @Test public void theWholeOrderOfTheAppsChangesAcrossDays() {
        List<Recommendations.Program> programs = new ArrayList<>();
        for (String pkg : new String[]{"a", "b", "c", "d"}) programs.addAll(pool(pkg, 100));
        java.util.Set<String> orders = new java.util.HashSet<>();
        java.util.Set<String> seconds = new java.util.HashSet<>(), thirds = new java.util.HashSet<>();
        for (long day = 0; day < 30; day++) {
            List<String> row = onDay(programs, day, p -> false);
            orders.add(row.get(0).charAt(0) + "" + row.get(1).charAt(0) + row.get(2).charAt(0) + row.get(3).charAt(0));
            seconds.add(row.get(1).substring(0, 1));
            thirds.add(row.get(2).substring(0, 1));
        }
        assertTrue(orders.size() > 4);
        assertTrue(seconds.size() > 1);
        assertTrue(thirds.size() > 1);
    }

    @Test public void theDayBoundaryHoldsInTheTvsOwnZoneAcrossTheClockChange() {
        java.util.TimeZone berlin = java.util.TimeZone.getTimeZone("Europe/Berlin");
        // 2026-10-25 is the day the clocks go back; 03:59:59 local is 02:59:59 UTC.
        long before = 1_792_897_199_000L, after = before + 1_000L;
        assertEquals(Recommendations.day(before, berlin) + 1, Recommendations.day(after, berlin));
    }

    @Test public void hidingAWholeAppKeepsTheOthersWindowsOnARotatedPool() {
        List<Recommendations.Program> programs = pool("a", 100);
        programs.addAll(pool("b", 100));
        programs.addAll(pool("c", 100));
        List<String> all = onDay(programs, 9, p -> false);
        List<String> noB = onDay(programs, 9, p -> p.pkg.equals("b"));
        List<String> expected = new ArrayList<>(all);
        expected.removeIf(t -> t.startsWith("B"));
        assertEquals(expected, noB.subList(0, expected.size()));
    }
}
