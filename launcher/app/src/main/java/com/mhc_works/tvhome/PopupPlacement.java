package com.mhc_works.tvhome;

/** Where the long-press pop-up goes relative to its card. */
final class PopupPlacement {
    private PopupPlacement() { }

    /** True when the pop-up goes below the card; false for above, when only that side has room. */
    static boolean below(int anchorTop, int anchorBottom, int popupHeight, int screenHeight, int gap) {
        if (anchorBottom + gap + popupHeight <= screenHeight) return true;
        return anchorTop - gap - popupHeight < 0;
    }

    /** Left edge for a pop-up of this width, kept inside the screen. */
    static int clampX(int x, int width, int screenWidth) {
        return Math.max(0, Math.min(x, screenWidth - width));
    }
}
