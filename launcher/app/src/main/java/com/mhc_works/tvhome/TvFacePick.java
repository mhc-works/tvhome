package com.mhc_works.tvhome;

/** What the top of a TV card shows. */
final class TvFacePick {
    private TvFacePick() { }

    /** A station: its logo when one is on disk, else its number; with neither, its icon. */
    static TvCards.Face of(boolean logoOnDisk, boolean hasNumber) {
        if (logoOnDisk) return TvCards.Face.LOGO;
        return hasNumber ? TvCards.Face.NUMBER : TvCards.Face.ICON;
    }
}
