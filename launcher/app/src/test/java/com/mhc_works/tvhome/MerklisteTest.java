package com.mhc_works.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class MerklisteTest {
    private static Merkliste.Entry entry(String pkg, String id, String title) {
        return new Merkliste.Entry(pkg, id, title, null, null, Recommendations.UNKNOWN, 0);
    }

    private static List<String> titles(List<Merkliste.Entry> list) {
        List<String> out = new ArrayList<>();
        for (Merkliste.Entry e : list) out.add(e.title);
        return out;
    }

    @Test public void addingPutsTheNewestFirst() {
        List<Merkliste.Entry> list = Merkliste.add(Collections.<Merkliste.Entry>emptyList(), entry("a.b", "1", "One"));
        list = Merkliste.add(list, entry("a.b", "2", "Two"));
        list = Merkliste.add(list, entry("c.d", "3", "Three"));
        assertEquals(Arrays.asList("Three", "Two", "One"), titles(list));
    }

    @Test public void addingTheSameTitleTwiceKeepsOneEntryInPlace() {
        List<Merkliste.Entry> list = Merkliste.add(Collections.<Merkliste.Entry>emptyList(), entry("a.b", "1", "One"));
        list = Merkliste.add(list, entry("a.b", "2", "Two"));
        List<Merkliste.Entry> again = Merkliste.add(list, entry("a.b", "1", "One"));
        assertEquals(Arrays.asList("Two", "One"), titles(again));
    }

    @Test public void theListHasNoLimit() {
        List<Merkliste.Entry> list = new ArrayList<>();
        for (int i = 0; i < 1000; i++) list = Merkliste.add(list, entry("a.b", "id" + i, "Title " + i));
        assertEquals(1000, list.size());
        assertEquals("Title 999", list.get(0).title);
    }

    @Test public void sameAppAndSameIdIsTheSameTitleWhateverItIsCalled() {
        assertTrue(Merkliste.same(entry("a.b", "42", "Show"), entry("a.b", "42", "Show, new name")));
        assertFalse(Merkliste.same(entry("a.b", "42", "Show"), entry("a.b", "43", "Show")));
        assertFalse(Merkliste.same(entry("a.b", "42", "Show"), entry("c.d", "42", "Show")));
    }

    @Test public void withoutAnIdTheTitleDecidesIgnoringCaseAndSpacing() {
        assertTrue(Merkliste.same(entry("a.b", null, "The Show"), entry("a.b", null, " the  SHOW ")));
        assertTrue(Merkliste.same(entry("a.b", "", "The Show"), entry("a.b", "7", "the show")));
        assertFalse(Merkliste.same(entry("a.b", null, "The Show"), entry("a.b", null, "Other")));
    }

    @Test public void whenOnlyOneEntryHasAnIdTheTitleDecides() {
        assertTrue(Merkliste.same(entry("a.b", "7", "The Show"), entry("a.b", null, "the show")));
        assertFalse(Merkliste.same(entry("a.b", "7", "The Show"), entry("a.b", null, "Other")));
    }

    @Test public void theSameTitleInTwoAppsIsTwoEntries() {
        List<Merkliste.Entry> list = Merkliste.add(
                Collections.<Merkliste.Entry>emptyList(), entry("a.b", null, "Film"));
        list = Merkliste.add(list, entry("c.d", null, "Film"));
        assertEquals(2, list.size());
    }

    @Test public void removingTakesOutTheSameTitleOnly() {
        List<Merkliste.Entry> list = Arrays.asList(entry("a.b", null, "Film"), entry("c.d", null, "Film"),
                entry("a.b", null, "Other"));
        List<Merkliste.Entry> out = Merkliste.remove(list, entry("a.b", "9", "film"));
        assertEquals(Arrays.asList("Film", "Other"), titles(out));
        assertEquals("c.d", out.get(0).pkg);
        assertEquals(3, list.size());
        assertTrue(Merkliste.contains(list, entry("c.d", null, " FILM")));
        assertFalse(Merkliste.contains(out, entry("a.b", null, "Film")));
    }

    @Test public void aCardRoundTripsToAnEntryAndBack() {
        WatchItem card = new WatchItem("a.b", "id-1", "Show", "S1E2", "https://x/art.jpg", "app://show/1", 5L, 0.4f);
        card.kind = Recommendations.SERIES;
        card.year = 2020;
        Merkliste.Entry e = Merkliste.Entry.of(card);
        WatchItem back = e.card();
        assertEquals("a.b", back.pkg);
        assertEquals("id-1", back.id);
        assertEquals("Show", back.title);
        assertNull(back.subtitle);
        assertEquals("https://x/art.jpg", back.artwork);
        assertEquals("app://show/1", back.deepLink);
        assertEquals(-1f, back.progress, 0f);
        assertEquals(Recommendations.SERIES, back.kind);
        assertEquals(2020, back.year);
    }

    @Test public void jsonRoundTripKeepsOrderAndFieldsAndSkipsBadEntries() throws Exception {
        Merkliste.Entry full = new Merkliste.Entry("a.b", "7", "Show", "file:///art.png", "app://x",
                Recommendations.FILM, 1999);
        List<Merkliste.Entry> list = Merkliste.add(Merkliste.add(Collections.<Merkliste.Entry>emptyList(),
                entry("c.d", null, "Plain")), full);
        JSONArray a = Merkliste.encode(list);
        a.put("not an object").put(new JSONObject().put("pkg", "a.b")).put(new JSONObject().put("title", "no app"))
                .put(new JSONObject().put("pkg", "c.d").put("title", "plain"));
        List<Merkliste.Entry> back = Merkliste.decode(a);
        assertEquals(Arrays.asList("Show", "Plain"), titles(back));
        Merkliste.Entry e = back.get(0);
        assertEquals("7", e.id);
        assertEquals("file:///art.png", e.artwork);
        assertEquals("app://x", e.deepLink);
        assertEquals(Recommendations.FILM, e.kind);
        assertEquals(1999, e.year);
        assertTrue(Merkliste.decode(null).isEmpty());
    }

    // ---- Nicht verfügbar ----

    private static Merkliste.Entry linked(String pkg, String link) {
        return new Merkliste.Entry(pkg, "1", "One", null, link, Recommendations.UNKNOWN, 0);
    }

    @Test public void anUninstalledAppIsNichtVerfuegbar() {
        assertTrue(Merkliste.unavailable(linked("a.b", "x://1"), pkg -> false, e -> true));
    }

    @Test public void aLinkThatNoLongerOpensIsNichtVerfuegbar() {
        assertTrue(Merkliste.unavailable(linked("a.b", "x://1"), pkg -> true, e -> false));
    }

    @Test public void anInstalledAppWithAWorkingLinkIsAvailable() {
        assertFalse(Merkliste.unavailable(linked("a.b", "x://1"), pkg -> true, e -> true));
    }

    @Test public void anEntryWithoutALinkIsNeverNichtVerfuegbarWhileTheAppIsInstalled() {
        assertFalse(Merkliste.unavailable(linked("a.b", null), pkg -> true, e -> false));
        assertFalse(Merkliste.unavailable(linked("a.b", "  "), pkg -> true, e -> false));
    }

    @Test public void theLinkIsNotAskedWhenThereIsNone() {
        Merkliste.unavailable(linked("a.b", null), pkg -> true, e -> {
            throw new AssertionError("asked");
        });
    }

    // --- Weiterschauen removes a title from the Merkliste ---

    @Test public void aTitleInWeiterschauenLeavesTheMerklisteById() {
        List<Merkliste.Entry> list = Arrays.asList(entry("a.b", "1", "One"), entry("a.b", "2", "Two"));
        List<Merkliste.Entry> started = Arrays.asList(entry("a.b", "2", "Other text"));
        assertEquals(Arrays.asList("One"), titles(Merkliste.withoutStarted(list, started)));
    }

    @Test public void aTitleInWeiterschauenLeavesTheMerklisteByTitleWhenThereIsNoId() {
        List<Merkliste.Entry> list = Arrays.asList(entry("a.b", null, "One"), entry("a.b", null, "Two"));
        List<Merkliste.Entry> started = Arrays.asList(entry("a.b", null, "  two "));
        assertEquals(Arrays.asList("One"), titles(Merkliste.withoutStarted(list, started)));
    }

    @Test public void theSameTitleInAnotherAppStaysGemerkt() {
        List<Merkliste.Entry> list = Arrays.asList(entry("a.b", "1", "One"));
        List<Merkliste.Entry> started = Arrays.asList(entry("c.d", "1", "One"));
        assertEquals(Arrays.asList("One"), titles(Merkliste.withoutStarted(list, started)));
    }

    @Test public void anEmptyWeiterschauenChangesNothing() {
        List<Merkliste.Entry> list = Arrays.asList(entry("a.b", "1", "One"));
        assertEquals(Arrays.asList("One"),
                titles(Merkliste.withoutStarted(list, Collections.<Merkliste.Entry>emptyList())));
    }

    @Test public void theAppNameSurvivesSavingAndLoading() throws Exception {
        List<Merkliste.Entry> list = Arrays.asList(entry("a.b", "1", "One").withAppLabel("Mediathek"));
        List<Merkliste.Entry> back = Merkliste.decode(Merkliste.encode(list));
        assertEquals("Mediathek", back.get(0).appLabel);
        assertNull(Merkliste.decode(Merkliste.encode(Arrays.asList(entry("a.b", "1", "One")))).get(0).appLabel);
    }
}
