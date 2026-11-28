package com.mhc_works.tvhome;

import android.content.Context;

import org.json.JSONObject;

/** The OMDb and TMDB keys: one entered in the app (never exported) wins over the theme's; see ADR 0001. */
final class InternetKeys {
    static final String OMDB = "omdb_api_key", TMDB = "tmdb_api_key";
    private static final int SHOWN = 4;

    private InternetKeys() {}

    /** The key to use: the one entered in the app, else the theme's; null when neither is set. */
    static String choose(String fromApp, String fromTheme) {
        String app = clean(fromApp);
        return app != null ? app : clean(fromTheme);
    }

    /** A source is asked only when its switch is on and, if it needs a key, one is set. */
    static boolean asks(boolean switchOn, boolean needsKey, String key) {
        return switchOn && (!needsKey || key != null);
    }

    /** The key for a row: only its last four characters, the rest dots; a key of four or fewer is all dots. */
    static String mask(String key) {
        if (key == null) return "";
        int n = key.length();
        String tail = n > SHOWN ? key.substring(n - SHOWN) : "";
        return "••••" + tail;
    }

    /** The key under {@code name} for this TV. Blocking. */
    static String get(Context ctx, String name) {
        return choose(read(UserSettings.config(ctx), name), read(Config.theme(ctx), name));
    }

    /** Deletes the key under {@code name} wherever it is kept, the app's settings and the theme file; nothing is marked. Blocking. */
    static boolean remove(Context ctx, String name) {
        return UserSettings.remove(ctx, name) & Config.removeThemeKey(ctx, name);
    }

    private static String read(JSONObject o, String name) {
        return o == null ? null : o.optString(name, "");
    }

    private static String clean(String key) {
        if (key == null) return null;
        String k = key.trim();
        return k.isEmpty() ? null : k;
    }
}
