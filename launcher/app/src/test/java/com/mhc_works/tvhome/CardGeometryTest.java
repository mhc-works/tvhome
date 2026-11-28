package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shapes the design scale cannot see on its own: nested radii, the mirrored light and spacing written in Java. */
public class CardGeometryTest {
    private static final File SRC = new File("src/main");

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(SRC, path).toPath()), StandardCharsets.UTF_8);
    }

    private static float number(String xml, String pattern) throws Exception {
        Matcher m = Pattern.compile(pattern).matcher(xml);
        assertTrue(pattern + " is there", m.find());
        return Float.parseFloat(m.group(1));
    }

    /** The ring's stroke is centred on its path, so its outer edge rounds at radius + width / 2: the card's own. */
    @Test public void theFocusRingSitsOnTheCardsCorners() throws Exception {
        String ring = read("res/drawable/card_focus.xml");
        float outer = number(ring, "<corners android:radius=\"([\\d.]+)dp\"")
                + number(ring, "<stroke android:width=\"([\\d.]+)dp\"") / 2;
        float card = number(read("res/values/design_scale.xml"), "name=\"radius_medium\">([\\d.]+)dp");
        String background = read("res/drawable/tv_card_bg.xml");
        assertTrue("the card rounds at radius_medium", background.contains("@dimen/radius_medium"));
        assertEquals("the ring's outer edge lies on the card's corner", card, outer, 0.001f);
    }

    @Test public void aLateLogoFadesInBriefly() {
        assertEquals(200, TvCards.LOGO_FADE_MS);
    }

    /** Sizes and gaps set in Java sit on the 4dp grid (a 1dp hairline apart), as the layouts do. */
    @Test public void spacingWrittenInJavaSitsOnTheGrid() throws Exception {
        List<String> off = new ArrayList<>();
        for (String file : new String[] {"AppLibraryDialog", "SidePanel", "Ambient", "TvCards"}) {
            String java = read("java/com/mhc_works/tvhome/" + file + ".java");
            Matcher m = Pattern.compile("\\bdp\\((\\d+)\\)").matcher(java);
            while (m.find()) {
                int dp = Integer.parseInt(m.group(1));
                if (dp > 1 && dp % 4 != 0) off.add(file + ": dp(" + dp + ")");
            }
        }
        assertTrue(String.join("\n", off), off.isEmpty());
    }
}
