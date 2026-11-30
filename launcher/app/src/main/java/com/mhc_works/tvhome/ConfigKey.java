package com.mhc_works.tvhome;

/**
 * One Schlüssel: a setting a Schicht (config.xml, Geräteprofil, theme, viewer) can set, with its name, its config.xml
 * resource, its JSON shape and parser, its bounds and its flags. The entries live in {@link ConfigKeys}; read one with
 * {@code cfg.get(ConfigKeys.SOME_KEY)}.
 */
final class ConfigKey<T> {
    /** The Schichten, lowest first. */
    static final int XML = 1, PROFILE = 2, THEME = 4, VIEWER = 8;
    static final int ALL = XML | PROFILE | THEME | VIEWER;
    /** Written to and restored from the settings backup. */
    static final int BACKED_UP = 16;
    /** Its feature sends something online: Decline in the Online-Zustimmung turns it off (ADR 0010). */
    static final int SENDS_ONLINE = 32;
    /** The viewer's value is kept in Config.SETTINGS_NAME's SharedPreferences, not in UserSettings' JSON. */
    static final int PREFS = 64;

    /** How the value looks in JSON (a theme, a profile, the viewer's file, a backup) and in config.xml. */
    enum Shape {
        STRING, BOOL, INT, STRINGS, INTS,
        /** A JSON object; config.xml keeps it as JSON text in a string resource. */
        OBJECT,
        /** A JSON array of objects; no config.xml resource. */
        OBJECTS
    }

    /** Turns a raw JSON value into the key's value; null when it does not fit, so a lower Schicht stands. */
    interface Parser<T> {
        T parse(Object raw);
    }

    final String name;
    final Shape shape;
    /** The config.xml resource (R.bool.x, R.array.x, ...); 0 for a key config.xml does not set. */
    final int xmlRes;
    final T fallback;
    final int min, max;
    private final int flags;
    private final Parser<T> parser;

    ConfigKey(String name, Shape shape, int xmlRes, T fallback, int min, int max, int flags, Parser<T> parser) {
        this.name = name;
        this.shape = shape;
        this.xmlRes = xmlRes;
        this.fallback = fallback;
        this.min = min;
        this.max = max;
        this.flags = xmlRes == 0 ? flags & ~XML : flags;
        this.parser = parser;
    }

    boolean allowedIn(int layer) {
        return (flags & layer) != 0;
    }

    boolean backedUp() {
        return (flags & BACKED_UP) != 0;
    }

    boolean sendsOnline() {
        return (flags & SENDS_ONLINE) != 0;
    }

    boolean inPrefs() {
        return (flags & PREFS) != 0;
    }

    /** The value, or null when {@code raw} does not fit this key. */
    T parse(Object raw) {
        return raw == null ? null : parser.parse(raw);
    }

    @Override
    public String toString() {
        return name;
    }
}
