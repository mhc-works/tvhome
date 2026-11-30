package com.mhc_works.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class AppChoicesTest {
    private static final AppChoices.Row WATCH = AppChoices.Row.WATCH;

    private static String describe(List<AppChoices.Choice> choices) {
        StringBuilder sb = new StringBuilder();
        for (AppChoices.Choice c : choices) sb.append(c.pkg).append(c.checked ? "+" : "-").append(' ');
        return sb.toString().trim();
    }

    @Test public void feedingAppsThenHiddenOnesNewAppsChecked() {
        Set<String> hidden = new HashSet<>(Arrays.asList(HiddenItems.watchApp("b"), HiddenItems.watchApp("gone"),
                HiddenItems.app("a"), "recommendedapp:c", HiddenItems.watchApp("b")));
        assertEquals("a+ b- c+ gone-", describe(AppChoices.choices(WATCH, Arrays.asList("a", "b", "c"), hidden)));
    }

    @Test public void appsThatFeedNothingAndAreNotHiddenAreLeftOut() {
        assertEquals("", describe(AppChoices.choices(WATCH, Collections.<String>emptyList(),
                Collections.singleton(HiddenItems.app("vpn")))));
    }

    @Test public void aCheckmarkAndHoldOkWriteTheSameKey() {
        List<HiddenItems.Item> fromSettings = AppChoices.check(new ArrayList<>(), WATCH, "a.b", "App", false);
        // What holding OK on a Weiterschauen card writes: "hide all from" that App.
        List<HiddenItems.Item> fromMenu = HiddenItems.add(new ArrayList<>(), HiddenItems.watchApp("a.b"), "App");
        assertEquals(HiddenItems.keys(fromMenu), HiddenItems.keys(fromSettings));
        assertEquals(HiddenItems.watchApp("a.b"), AppChoices.key(WATCH, "a.b"));
        assertTrue(HiddenItems.watchHidden(HiddenItems.keys(fromSettings),
                new WatchItem("a.b", "Show", null, null, null, 1)));
        assertTrue(AppChoices.check(fromMenu, WATCH, "a.b", "App", true).isEmpty());
    }

    @Test public void aSingleHiddenTitleComesBackAppsStay() {
        WatchItem show = new WatchItem("a", "row-1", "Show", "S1E2", null, null, 1, -1f);
        List<HiddenItems.Item> items = new ArrayList<>();
        items = HiddenItems.add(items, HiddenItems.watchEntry(show), "Show");
        items = HiddenItems.add(items, HiddenItems.watch("a", "Old"), "Old");
        items = HiddenItems.add(items, HiddenItems.watchApp("b"), "B");
        items = HiddenItems.add(items, HiddenItems.app("c"), "C");
        assertEquals(2, AppChoices.hiddenTitles(items, WATCH).size());
        List<HiddenItems.Item> back = HiddenItems.remove(items, HiddenItems.watchEntry(show));
        assertEquals(1, AppChoices.hiddenTitles(back, WATCH).size());
        assertTrue(HiddenItems.keys(back).contains(HiddenItems.watchApp("b")));
        assertTrue(HiddenItems.keys(back).contains(HiddenItems.app("c")));
    }

    @Test public void empfehlungenHaveTheirOwnChoices() {
        AppChoices.Row row = AppChoices.Row.RECOMMENDED;
        Set<String> hidden = new HashSet<>(Arrays.asList(HiddenItems.recommendedApp("b"),
                HiddenItems.recommendedApp("gone"), HiddenItems.watchApp("a")));
        // A hidden Weiterschauen App stays checked here, and the other way round.
        assertEquals("a+ b- gone-", describe(AppChoices.choices(row, Arrays.asList("a", "b"), hidden)));
        assertEquals("a- b+", describe(AppChoices.choices(WATCH, Arrays.asList("a", "b"), hidden)));
    }

    @Test public void anEmpfehlungenCheckmarkAndHoldOkShareOneState() {
        AppChoices.Row row = AppChoices.Row.RECOMMENDED;
        List<HiddenItems.Item> fromSettings = AppChoices.check(new ArrayList<>(), row, "a.b", "App", false);
        // What "hide all Empfehlungen of App" by holding OK writes.
        List<HiddenItems.Item> fromMenu = HiddenItems.add(new ArrayList<>(), HiddenItems.recommendedApp("a.b"), "App");
        assertEquals(HiddenItems.keys(fromMenu), HiddenItems.keys(fromSettings));
        assertTrue(HiddenItems.recommendedHidden(HiddenItems.keys(fromSettings), "a.b", null, "Film"));
        assertTrue(AppChoices.check(fromMenu, row, "a.b", "App", true).isEmpty());
    }

    @Test public void hiddenEmpfehlungenComeBackTogether() {
        AppChoices.Row row = AppChoices.Row.RECOMMENDED;
        List<HiddenItems.Item> items = new ArrayList<>();
        items = HiddenItems.add(items, HiddenItems.recommended("a", null, "Film"), "Film");
        items = HiddenItems.add(items, HiddenItems.recommended("b", "7", "Show"), "Show");
        items = HiddenItems.add(items, HiddenItems.recommendedApp("c"), "C");
        items = HiddenItems.add(items, HiddenItems.watchEntry(new WatchItem("a", "1", "W", null, null, null, 1, -1f)), "W");
        assertEquals(2, AppChoices.hiddenTitles(items, row).size());
        assertEquals(1, AppChoices.hiddenTitles(items, WATCH).size());
        assertEquals(Arrays.asList("recommendations_hidden_apps", "recommendedapp:x"),
                Arrays.asList(row.presets.name, AppChoices.presets(row, Arrays.asList("x"),
                        Collections.<String>emptyList()).get(0)));
    }

    @Test public void aThemePresetHidesOnceSoTheTvWins() {
        List<String> preset = Arrays.asList("a", " b ", "", "a");
        assertEquals(Arrays.asList("watchapp:a", "watchapp:b"),
                AppChoices.presets(WATCH, preset, Collections.<String>emptyList()));
        // Checked again on the TV after the preset: the preset does not hide it a second time.
        assertEquals(Collections.singletonList("watchapp:b"),
                AppChoices.presets(WATCH, preset, Collections.singletonList("watchapp:a")));
        assertEquals("continue_watching_hidden_apps", WATCH.presets.name);
    }
}
