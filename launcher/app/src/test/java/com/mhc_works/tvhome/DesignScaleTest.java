package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** The design scale in values/design_scale.xml, and the screens that must keep to it. */
public class DesignScaleTest {
    private static final File RES = new File("src/main/res");
    private static final DesignScale SCALE = DesignScale.load(RES);

    private static String layout(String attributes) {
        return "<FrameLayout xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                + "<TextView " + attributes + " /></FrameLayout>";
    }

    @Test public void theScaleIsSmall() {
        assertEquals(new TreeSet<>(Arrays.asList("#FFFFFFFF", "#D9FFFFFF", "#99FFFFFF", "#FF111111")),
                new TreeSet<>(SCALE.textColors));
        assertEquals(new TreeSet<>(Arrays.asList(120f, 34f, 22f, 16f, 14f, 12f)), new TreeSet<>(SCALE.textSizes));
        assertEquals(new TreeSet<>(Arrays.asList(4f, 8f, 12f, 16f, 18f, 22f)), new TreeSet<>(SCALE.radii));
    }

    @Test public void valuesOnTheScalePass() {
        assertEquals(new ArrayList<String>(), SCALE.violations("ok", layout(
                "android:textColor=\"@color/text_secondary\" android:textSize=\"@dimen/text_size_title\" "
                        + "android:paddingStart=\"@dimen/space_l\" android:layout_marginTop=\"28dp\" "
                        + "android:shadowRadius=\"6\"")));
    }

    @Test public void aTextColourOutsideTheRolesFails() {
        assertEquals(1, SCALE.violations("bad", layout("android:textColor=\"#E6FFFFFF\"")).size());
    }

    @Test public void aTextSizeOutsideTheStepsFails() {
        assertEquals(1, SCALE.violations("bad", layout("android:textSize=\"15sp\"")).size());
    }

    @Test public void aSpacingOffTheFourDpGridFails() {
        assertEquals(1, SCALE.violations("bad", layout("android:layout_marginTop=\"27dp\"")).size());
    }

    @Test public void aRadiusOutsideTheSetFails() {
        String shape = "<shape xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                + "<corners android:radius=\"21dp\" /></shape>";
        assertEquals(1, SCALE.violations("bad", shape).size());
    }

    /** A stroke is centred on the shape's edge, so its outer edge rounds at the radius plus half the stroke. */
    @Test public void aStrokedShapeIsMeasuredAtItsOuterEdge() {
        String ring = "<shape xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                + "<stroke android:width=\"4dp\" android:color=\"#FFFFFFFF\" />"
                + "<corners android:radius=\"%s\" /></shape>";
        assertEquals(new ArrayList<String>(), SCALE.violations("ok", String.format(ring, "10dp")));
        assertEquals(1, SCALE.violations("bad", String.format(ring, "12dp")).size());
    }

    @Test public void aTextColourInAStateListFails() {
        String selector = "<selector xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                + "<item android:state_focused=\"true\" android:color=\"#FF111111\" />"
                + "<item android:color=\"#CCFFFFFF\" /></selector>";
        assertEquals(1, SCALE.violations("bad", selector).size());
    }

    @Test public void onlyTheNamedStylesAreChecked() {
        String styles = "<resources><style name=\"Mine\"><item name=\"android:textSize\">15sp</item></style>"
                + "<style name=\"Other\"><item name=\"android:textSize\">13sp</item></style></resources>";
        assertEquals(1, SCALE.violations("bad", styles, "Mine").size());
    }

    @Test public void aNamedStyleIsCheckedWithWhatItInherits() {
        String styles = "<resources><style name=\"Base\"><item name=\"android:textSize\">15sp</item></style>"
                + "<style name=\"Mine\" parent=\"Base\"><item name=\"android:textColor\">#FFFFFFFF</item></style>"
                + "<style name=\"Mine.Small\"><item name=\"android:paddingStart\">8dp</item></style></resources>";
        assertEquals(1, SCALE.violations("bad", styles, "Mine").size());
        assertEquals(1, SCALE.violations("bad", styles, "Mine.Small").size());
    }

    /** Home: the header, the hero and the row titles. */
    @Test public void homeKeepsToTheScale() {
        List<String> found = new ArrayList<>();
        for (String path : new String[] {"layout/activity_main.xml",
                "layout/home_tv_tab.xml", "drawable/tabs_bg.xml", "drawable/tab_bg.xml",
                "drawable/header_button_bg.xml", "drawable/tab_text.xml", "drawable/pill_text.xml"}) {
            found.addAll(SCALE.violations(new File(RES, path)));
        }
        found.addAll(SCALE.violations(new File(RES, "values/styles.xml"),
                "HeaderTab", "HeaderTabIcon", "HeaderIcon", "RowTitle", "Row", "TabGrid"));
        found.addAll(SCALE.violations(new File(RES, "values/dimens.xml")));
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    /** The cards: app, Continue watching, See all and TV (inputs and stations), their focus ring and status dot. */
    @Test public void cardsKeepToTheScale() {
        List<String> found = new ArrayList<>();
        for (String path : new String[] {"layout/item_app.xml", "layout/item_watch.xml", "layout/item_see_all.xml",
                "layout/item_tv.xml", "layout/item_tv_input.xml", "drawable/tile_bg.xml", "drawable/tv_card_bg.xml",
                "drawable/card_focus.xml", "drawable/badge_bg.xml", "drawable/status_dot.xml",
                "drawable/banner_tv.xml"}) {
            found.addAll(SCALE.violations(new File(RES, path)));
        }
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    @Test public void aHairlineStrokeIsNotSpacing() {
        String shape = "<shape xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                + "<stroke android:width=\"1dp\" android:color=\"#14FFFFFF\" /></shape>";
        assertEquals(new ArrayList<String>(), SCALE.violations("ok", shape));
    }

    /** A hairline border is the shape's outline, so its radius is read as written, not at the stroke's outer edge. */
    @Test public void aHairlineBorderKeepsTheWrittenRadius() {
        String shape = "<shape xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                + "<stroke android:width=\"1.5dp\" android:color=\"#14FFFFFF\" />"
                + "<corners android:radius=\"@dimen/radius_control\" /></shape>";
        assertEquals(new ArrayList<String>(), SCALE.violations("ok", shape));
    }

    @Test public void theSettingsPaletteCountsOnlyWhereItIsAllowed() {
        String selector = "<selector xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                + "<item android:color=\"@color/settings_row_subtitle\" /></selector>";
        assertEquals(1, SCALE.violations("bad", selector).size());
        assertEquals(new ArrayList<String>(), SCALE.withTextColours("settings_").violations("ok", selector));
    }

    private static List<String> violations(DesignScale scale, String... paths) {
        List<String> found = new ArrayList<>();
        for (String path : paths) found.addAll(scale.violations(new File(RES, path)));
        return found;
    }

    /** Launcher-Einstellungen: sizes, radii and spacing on the scale; text keeps the measured settings palette
     *  (docs/settings-layout-spec.md), which tests/test_settings_colours.py pins. */
    @Test public void settingsKeepToTheScale() {
        List<String> found = violations(SCALE.withTextColours("settings_"),
                "layout/activity_settings_page.xml", "layout/item_setting.xml", "layout/item_category.xml",
                "drawable/settings_choice_bg.xml", "drawable/row_title.xml", "drawable/row_summary.xml",
                "drawable/category_icon_tint.xml", "drawable/popup_bg.xml");
        found.addAll(SCALE.violations(new File(RES, "values/styles.xml"), "SettingsDialog", "SettingsDialogButton"));
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    /** Schnelleinstellungen: the panel, its tiles and its notification entries. */
    @Test public void quickSettingsKeepToTheScale() {
        List<String> found = violations(SCALE, "layout/activity_quick_settings.xml", "layout/item_quick_tile.xml",
                "layout/item_quick_notification.xml", "drawable/quick_panel_bg.xml", "drawable/quick_tile_bg.xml",
                "drawable/quick_notification_bg.xml", "drawable/pill_text_dim.xml");
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    /** The pop-up menus, the side panel, the module card prompt and its buttons. */
    @Test public void popupsAndDialogsKeepToTheScale() {
        List<String> found = violations(SCALE, "layout/dialog_card_prompt.xml", "layout/popup_card_menu.xml",
                "layout/popup_cards.xml", "layout/popup_inputs.xml", "layout/popup_notifications.xml",
                "layout/item_popup.xml", "layout/item_input.xml",
                "layout/item_notification.xml", "layout/item_card_row.xml", "drawable/popup_panel.xml",
                "drawable/popup_item_bg.xml", "drawable/input_row_bg.xml", "drawable/side_panel.xml",
                "drawable/pill_bg.xml", "drawable/pill_text_dim.xml");
        found.addAll(SCALE.violations(new File(RES, "values/styles.xml"), "TopButton"));
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    /** A text size or colour written as a number in Java: the panels built in code take theirs from the scale. */
    private static final java.util.regex.Pattern LITERAL_TEXT = java.util.regex.Pattern.compile(
            "setTextSize\\((TypedValue\\.COMPLEX_UNIT_SP,\\s*)?\\d|setTextColor\\((0x|Color\\.)"
                    + "|\\btext\\([^;]*,\\s*\\d+,|new int\\[\\]\\s*\\{\\s*0x");

    /** The side panel, the App library dialog, the Last apps strip and the settings' section labels, built in code. */
    @Test public void panelsBuiltInCodeTakeTextFromTheScale() throws java.io.IOException {
        List<String> found = new ArrayList<>();
        for (String name : new String[] {"SidePanel", "AppLibraryDialog", "LastAppsActivity", "SettingsActivity",
                "QuickSettingsActivity", "ClockDream"}) {
            File file = new File("src/main/java/com/mhc_works/tvhome/" + name + ".java");
            List<String> lines = java.nio.file.Files.readAllLines(file.toPath());
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (LITERAL_TEXT.matcher(line).find()) found.add(name + ".java:" + (i + 1) + ": " + line.trim());
            }
        }
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    private static String source(String path) throws java.io.IOException {
        return new String(java.nio.file.Files.readAllBytes(new File(path).toPath()),
                java.nio.charset.StandardCharsets.UTF_8);
    }

    /** The panels built in code set a text size through TextScale, the one place that reads a scale step. */
    @Test public void panelsSetTextSizesThroughOneHelper() throws java.io.IOException {
        List<String> found = new ArrayList<>();
        for (String name : new String[] {"SidePanel", "AppLibraryDialog", "LastAppsActivity", "SettingsActivity"}) {
            if (source("src/main/java/com/mhc_works/tvhome/" + name + ".java").contains("COMPLEX_UNIT_PX")) {
                found.add(name);
            }
        }
        assertTrue(String.join("\n", found), found.isEmpty());
        assertTrue(source("src/main/java/com/mhc_works/tvhome/TextScale.java").contains("COMPLEX_UNIT_PX"));
    }

    /** The focus ring's white is one named colour, in the drawn ring and in the high-contrast one. */
    @Test public void theFocusRingHasOneNamedColour() throws java.io.IOException {
        assertTrue(source("src/main/res/drawable/card_focus.xml").contains("@color/focus_ring"));
        String a11y = source("src/main/java/com/mhc_works/tvhome/A11y.java");
        assertTrue(a11y.contains("R.color.focus_ring"));
        assertTrue(!a11y.contains("0xFFFFFFFF"));
    }

    /** The cards are flat: a surface is one colour, not a gradient. */
    @Test public void cardSurfacesAreFlat() throws java.io.IOException {
        for (String path : new String[] {"drawable/tile_bg.xml", "drawable/tv_card_bg.xml"}) {
            assertTrue(path, !source("src/main/res/" + path).contains("<gradient"));
        }
    }

    /** In dimens.xml every comment sits right above the values it describes. */
    @Test public void everyDimensCommentHasItsValues() throws java.io.IOException {
        String xml = source("src/main/res/values/dimens.xml");
        java.util.regex.Matcher next = java.util.regex.Pattern.compile("-->\\s*<(\\S+)").matcher(xml);
        while (next.find()) assertTrue(xml.substring(0, next.end()), next.group(1).startsWith("dimen"));
    }

    /** The attribute {@code name} of the element with {@code id} in a layout, as written. */
    private static String attribute(String xml, String id, String name) {
        int at = xml.indexOf("android:id=\"@+id/" + id + "\"");
        int start = xml.lastIndexOf('<', at), end = xml.indexOf('>', at);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("android:" + name + "=\"(\\d+)(dp|sp)\"")
                .matcher(xml.substring(start, end));
        assertTrue(id + " " + name, m.find());
        return m.group(1);
    }

    /**
     * The app tile's icon, centred in the 72dp tile and lifted by its bottom margin (a FrameLayout shifts a centred
     * child by the whole margin), keeps space_s above it and clears the label's line above its bottom padding.
     */
    @Test public void theAppTileIconStaysInsideTheTileAboveTheLabel() throws java.io.IOException {
        String xml = source("src/main/res/layout/item_app.xml");
        int tile = Integer.parseInt(attribute(xml, "card", "layout_height"));
        int icon = Integer.parseInt(attribute(xml, "icon", "layout_height"));
        int lift = Integer.parseInt(attribute(xml, "icon", "layout_marginBottom"));
        int labelPad = Integer.parseInt(attribute(xml, "label", "paddingBottom"));
        int top = (tile - icon) / 2 - lift;
        assertTrue("icon top " + top + "dp", top >= 8);
        // The label's 14sp line is about 20dp tall with its font padding.
        assertTrue("icon bottom " + (top + icon) + "dp", top + icon <= tile - labelPad - 20);
    }

    /** textAllCaps="true" on a view, or <item name="android:textAllCaps">true in a style. */
    private static final java.util.regex.Pattern ALL_CAPS = java.util.regex.Pattern.compile("textAllCaps(=\"|\">)true");

    /** Labels are sentence case: no layout or style sets textAllCaps, and no code calls setAllCaps(true). */
    @Test public void noTextIsSetInCapitals() throws java.io.IOException {
        List<String> found = new ArrayList<>();
        File[] folders = RES.listFiles((dir, name) -> name.startsWith("layout") || name.startsWith("values"));
        for (File folder : folders) {
            for (File file : folder.listFiles((dir, name) -> name.endsWith(".xml"))) {
                if (ALL_CAPS.matcher(source(file.getPath())).find()) found.add(file.getPath());
            }
        }
        File[] java = new File("src/main/java/com/mhc_works/tvhome").listFiles((dir, name) -> name.endsWith(".java"));
        for (File file : java) {
            if (source(file.getPath()).contains("setAllCaps(true)")) found.add(file.getPath());
        }
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    /** The clock screensaver. */
    @Test public void clockDreamKeepsToTheScale() {
        List<String> found = violations(SCALE, "layout/dream_clock.xml");
        assertTrue(String.join("\n", found), found.isEmpty());
    }
}
