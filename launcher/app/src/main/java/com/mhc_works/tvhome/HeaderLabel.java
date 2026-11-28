package com.mhc_works.tvhome;

/** Where the focused header icon's name sits: centred under the icon, kept inside the screen. */
final class HeaderLabel {
    private HeaderLabel() { }

    /** Left edge of a label of {@code width} centred on {@code centerX}, at least {@code margin} from either edge. */
    static int left(int centerX, int width, int screenWidth, int margin) {
        int left = centerX - width / 2;
        return Math.max(margin, Math.min(left, screenWidth - margin - width));
    }
}
