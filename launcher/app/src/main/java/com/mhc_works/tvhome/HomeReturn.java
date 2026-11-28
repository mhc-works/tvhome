package com.mhc_works.tvhome;

/**
 * Where Home lands when it comes back to the front: the Startposition (first card of the top row that has cards) or the
 * Merkposition (the card left from), with a stand-in row and column when that card is gone.
 */
final class HomeReturn {
    /** Home was already in front, or the TV woke from standby: start over. */
    static final HomeReturn START = new HomeReturn(true, HomeNav.HEADER, 0);

    final boolean start;
    /** The row to focus, or HomeNav.HEADER when every row is empty. Unused for START. */
    final int row;
    final int column;

    private HomeReturn(boolean start, int row, int column) {
        this.start = start;
        this.row = row;
        this.column = column;
    }

    /**
     * The Home key (or a wake) reached the home screen. It starts over when it was in front, popup or other tab
     * included, and on a wake; otherwise it returns to the remembered card.
     */
    static HomeReturn decide(boolean wasInFront, boolean wake, int[] lengths, int firstRow, int rememberedRow,
                             int rememberedColumn) {
        return decide(wasInFront, wake, lengths, firstRow, rememberedRow, rememberedColumn, false);
    }

    /**
     * As above. {@code leftAtTop}: the remembered row was the top row with cards when the viewer left Home, so they
     * stay at the top: a row above it that has cards by now is where they land, on its first card.
     */
    static HomeReturn decide(boolean wasInFront, boolean wake, int[] lengths, int firstRow, int rememberedRow,
                             int rememberedColumn, boolean leftAtTop) {
        if (wasInFront || wake) return START;
        if (topMoved(leftAtTop, lengths, rememberedRow)) return new HomeReturn(false, HomeNav.firstFrom(lengths, 0), 0);
        int row = standIn(lengths, firstRow, rememberedRow);
        return new HomeReturn(false, row, row == HomeNav.HEADER ? 0 : HomeNav.column(rememberedColumn, lengths[row]));
    }

    /** A viewer at the top row with cards ({@code atTop}) finds a row above it that has cards by now. */
    static boolean topMoved(boolean atTop, int[] lengths, int rememberedRow) {
        int top = HomeNav.firstFrom(lengths, 0);
        return atTop && top != HomeNav.HEADER && top < rememberedRow;
    }

    /** The remembered row while it has cards, else the next one below, then the ones above, the top row last. */
    private static int standIn(int[] lengths, int firstRow, int remembered) {
        if (remembered >= 0 && remembered < lengths.length) {
            for (int r = remembered; r < lengths.length; r++) if (lengths[r] > 0) return r;
            for (int r = remembered - 1; r >= 0; r--) if (r != firstRow && lengths[r] > 0) return r;
        }
        return firstRow >= 0 && firstRow < lengths.length && lengths[firstRow] > 0
                ? firstRow : HomeNav.firstFrom(lengths, 0);
    }
}
