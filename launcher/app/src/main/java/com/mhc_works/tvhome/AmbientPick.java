package com.mhc_works.tvhome;

/** Decisions of the Raumlicht (Ambient): how strongly a light shows, its average colour, and the keys that name it. */
final class AmbientPick {
    /** How much of a colourless light shows: a white tile would otherwise light the room grey. */
    static final float MIN_STRENGTH = 0.2f;

    private AmbientPick() { }

    /**
     * How strongly a light shows, from its average colour: fully once it has clear colour (saturation from 0.5),
     * only MIN_STRENGTH below 0.1, for white, grey or black. Netflix (0.19 after HeroArt) shows at about 0.38.
     * Plain integer maths, so a JVM test can check it.
     */
    static float strength(int average) {
        int r = (average >> 16) & 0xFF, g = (average >> 8) & 0xFF, b = average & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float saturation = max == 0 ? 0f : (max - min) / (float) max;
        return Math.min(1f, MIN_STRENGTH + 2f * Math.max(0f, saturation - 0.1f));
    }

    /** The light's average colour over all its 48×27 pixels (a filtered 1×1 scale would read only the middle). */
    static int average(int[] px) {
        long r = 0, g = 0, b = 0;
        for (int p : px) {
            r += (p >> 16) & 0xFF;
            g += (p >> 8) & 0xFF;
            b += p & 0xFF;
        }
        int n = Math.max(1, px.length);
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /** The light of an app tile: one per package. */
    static String appKey(String pkg) {
        return "app:" + pkg;
    }

    /** The light of an input tile (always dark): one per position. */
    static String inputKey(int position) {
        return "input:" + position;
    }

    /** The light of a station tile: it differs once the Senderlogo shows, so a late logo lights the room. */
    static String stationKey(int position, boolean withLogo) {
        return "station:" + position + (withLogo ? ":logo" : "");
    }
}
