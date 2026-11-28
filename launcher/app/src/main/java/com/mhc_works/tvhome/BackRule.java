package com.mhc_works.tvhome;

/** What Back does on the home screen: jump to the Reihenanfang, return to Home, or nothing. */
final class BackRule {
    static final int ROW_START = 0, HOME = 1, NOTHING = 2;

    private BackRule() { }

    /** The first card of the grid line {@code position} sits in; a strip is one line ({@code columns} 1 or less). */
    static int rowStart(int position, int columns) {
        return columns <= 1 ? 0 : position - position % columns;
    }

    static int decide(boolean onHome, boolean inHeader, boolean atRowStart) {
        if (!inHeader && !atRowStart) return ROW_START;
        return onHome ? NOTHING : HOME;
    }
}
