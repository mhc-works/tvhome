package com.mhc_works.tvhome;

/** Physical left/right boundaries for a grid whose first column is at the left. */
final class GridNavigation {
    private GridNavigation() { }

    static boolean atHorizontalEdge(int position, int count, int columns, boolean left) {
        if (left) return position % columns == 0;
        return position % columns == columns - 1 || position == count - 1;
    }
}
