package com.mhc_works.tvhome;

/** What a key does on the Reihenfolge page (GLOSSARY.md): OK picks a row up, arrows move it, OK or Back lets go. */
final class HomeOrderPick {
    enum Key { OK, UP, DOWN, BACK }

    /** The order after the key, the row still picked up (null if none), if the key is used up, if to save. */
    static final class Result {
        final HomeRows.State state;
        final String picked;
        final boolean handled;
        final boolean save;

        private Result(HomeRows.State state, String picked, boolean handled, boolean save) {
            this.state = state;
            this.picked = picked;
            this.handled = handled;
            this.save = save;
        }
    }

    private HomeOrderPick() { }

    /** {@code picked} is the row held now (null for none); {@code focused} the row under the focus. */
    static Result press(HomeRows.State state, String picked, Key key, String focused) {
        if (picked == null) {
            if (key == Key.OK && focused != null) return new Result(state, focused, true, false);
            return new Result(state, null, false, false);
        }
        switch (key) {
            case UP: return new Result(state.moveUp(picked), picked, true, false);
            case DOWN: return new Result(state.moveDown(picked), picked, true, false);
            default: return new Result(state, null, true, true);
        }
    }
}
