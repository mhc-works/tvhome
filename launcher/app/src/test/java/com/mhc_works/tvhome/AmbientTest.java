package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * Raumlicht: behind the Apps and TV tabs the focused tile's own colours light the room, fading into a dark neutral
 * page. The light comes only from the content; the scrim over it is one neutral, so the chrome adds no hue.
 */
public class AmbientTest {
    private static final File RES = new File("src/main/res");

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(RES, path).toPath()), StandardCharsets.UTF_8);
    }

    private static int colour(String name) throws Exception {
        Matcher m = Pattern.compile("<color name=\"" + name + "\">#([0-9A-Fa-f]{8})</color>")
                .matcher(read("values/colors.xml"));
        assertTrue(name + " is defined", m.find());
        return (int) Long.parseLong(m.group(1), 16);
    }

    private static List<Integer> scrimColours() throws Exception {
        String xml = read("drawable/ambient_scrim.xml");
        List<Integer> out = new ArrayList<>();
        for (String attr : new String[] {"startColor", "centerColor", "endColor"}) {
            Matcher m = Pattern.compile("android:" + attr + "=\"@color/(\\w+)\"").matcher(xml);
            assertTrue("scrim has " + attr, m.find());
            out.add(colour(m.group(1)));
        }
        return out;
    }

    @Test public void theScrimIsTheDarkPageAtRisingStrength() throws Exception {
        int page = colour("ambient_page");
        assertEquals("the page is opaque", 0xFF, page >>> 24);
        int last = -1;
        for (int c : scrimColours()) {
            assertEquals("one neutral: the scrim never adds a hue", page & 0xFFFFFF, c & 0xFFFFFF);
            assertTrue("the light fades out towards the far corner", (c >>> 24) > last);
            last = c >>> 24;
        }
        assertEquals("the far corner is the page itself", 0xFF, last);
    }

    @Test public void theNearCornerLetsTheLightThroughButNeverAll() throws Exception {
        int start = scrimColours().get(0) >>> 24;
        assertTrue("some light shows", start < 0xC0);
        assertTrue("a white tile does not wash out the header", start >= 0x40);
    }

    @Test public void thePageIsDark() throws Exception {
        int page = colour("ambient_page");
        int max = Math.max((page >> 16) & 0xFF, Math.max((page >> 8) & 0xFF, page & 0xFF));
        assertTrue(max <= 0x18);
    }

    /** A white or grey tile (Netflix, YouTube) would light the room grey; only colour lights it fully. */
    @Test public void colourfulLightIsFullAndGreyLightIsDimmed() {
        assertEquals(1f, AmbientPick.strength(0xFF0F5F6F), 0.001f);   // Disney+ teal
        assertEquals(1f, AmbientPick.strength(0xFFE8501A), 0.001f);   // arte orange
        assertEquals("white gives a hint of light", AmbientPick.MIN_STRENGTH, AmbientPick.strength(0xFFF0EEEE), 0.001f);
        assertTrue("Netflix, white with red letters, stays dim", AmbientPick.strength(0xFFFDCCCE) <= 0.45f);
        assertTrue("a little colour lights more than none",
                AmbientPick.strength(0xFFC08080) > AmbientPick.strength(0xFFC0C0C0));
        assertEquals("black has no colour", AmbientPick.MIN_STRENGTH, AmbientPick.strength(0xFF000000), 0.001f);
    }

    /** A white tile with a red word in the middle is mostly white: the average counts every pixel. */
    @Test public void theAverageCountsEveryPixel() {
        int[] px = new int[48 * 27];
        java.util.Arrays.fill(px, 0xFFF4F4F4);
        for (int i = 600; i < 700; i++) px[i] = 0xFFE50914;
        int avg = AmbientPick.average(px);
        assertTrue("mostly white", ((avg >> 8) & 0xFF) > 0xD0);
        assertTrue("so the light stays dim", AmbientPick.strength(avg) <= 0.45f);
    }
}
