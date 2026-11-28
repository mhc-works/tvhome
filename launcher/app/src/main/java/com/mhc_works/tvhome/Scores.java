package com.mhc_works.tvhome;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Bewertungen for the hero: one line such as "IMDb 7.7 · RT 83 % · MC 67", looked up on OMDb with the viewer's own
 * key (the theme's {@code omdb_api_key}) and shown only when the title is matched without doubt. Each title is asked
 * for once; the answer, a miss included, is kept in filesDir. No key, or the {@code ratings} switch off, means no
 * request. The key is never logged or shown.
 */
final class Scores {
    static final String KEY = InternetKeys.OMDB, SWITCH = "ratings";
    private static final String TAG = "TvHome.Scores";
    private static final String OMDB = "https://www.omdbapi.com/?apikey=";
    private static final String CACHE_NAME = "scores.json";
    private static final int MAX_JSON_BYTES = 256 * 1024;
    /** Scores move slowly; a title not found may be added to OMDb later. */
    static final long HIT_MS = 30L * Usage.DAY_MS, MISS_MS = 7L * Usage.DAY_MS;
    static final int MAX_ENTRIES = 1000;
    private static final Object LOCK = new Object();

    private Scores() { }

    /**
     * The line for {@code title} from OMDb's answer, or null: OMDb's title must equal it (case and spacing aside),
     * and its kind and year must match when they are known ({@link Recommendations#FILM} or SERIES, 0 for no year).
     * Only sources with a value appear.
     */
    static String line(String title, int kind, int year, String omdb) {
        if (title == null || omdb == null) return null;
        JSONObject o;
        try {
            o = new JSONObject(omdb);
        } catch (JSONException e) {
            return null;
        }
        if (!"True".equalsIgnoreCase(o.optString("Response"))) return null;
        if (!norm(title).equals(norm(o.optString("Title"))) || norm(title).isEmpty()) return null;
        String type = o.optString("Type");
        int theirs = "movie".equals(type) ? Recommendations.FILM : "series".equals(type) ? Recommendations.SERIES
                : Recommendations.UNKNOWN;
        if (theirs == Recommendations.UNKNOWN || (kind != Recommendations.UNKNOWN && kind != theirs)) return null;
        if (year > 0 && !yearMatches(year, o.optString("Year"), theirs)) return null;
        List<String> parts = new ArrayList<>();
        String imdb = value(o.optString("imdbRating"));
        if (imdb != null && imdb.matches("\\d+(\\.\\d+)?")) parts.add("IMDb " + imdb);
        String rt = null, mc = value(o.optString("Metascore"));
        JSONArray ratings = o.optJSONArray("Ratings");
        for (int i = 0; ratings != null && i < ratings.length(); i++) {
            JSONObject r = ratings.optJSONObject(i);
            if (r == null) continue;
            String v = value(r.optString("Value"));
            if (v == null) continue;
            if ("Rotten Tomatoes".equals(r.optString("Source")) && v.matches("\\d+%")) rt = v.substring(0, v.length() - 1);
            if (mc == null && "Metacritic".equals(r.optString("Source")) && v.matches("\\d+/100")) {
                mc = v.substring(0, v.indexOf('/'));
            }
        }
        if (rt != null) parts.add("RT " + rt + " %");
        if (mc != null && mc.matches("\\d+")) parts.add("MC " + mc);
        return parts.isEmpty() ? null : String.join(" \u00B7 ", parts);
    }

    /** A film's year exactly; a series' year within its run ("2019–2023", "2019–" still running). */
    private static boolean yearMatches(int year, String omdbYear, int kind) {
        String[] span = omdbYear.trim().split("[\u2013\u2014-]", -1);
        try {
            int start = Integer.parseInt(span[0].trim());
            if (kind == Recommendations.FILM || span.length == 1) return year == start;
            String end = span[1].trim();
            return year >= start && (end.isEmpty() || year <= Integer.parseInt(end));
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String value(String s) {
        if (s == null) return null;
        String v = s.trim();
        return v.isEmpty() || "N/A".equalsIgnoreCase(v) ? null : v;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** The viewer's key, from the app or else the theme, or null. Blocking. */
    static String apiKey(Context ctx) {
        return InternetKeys.get(ctx, KEY);
    }

    /** A key is set, the switch is on (unless turned off on the TV or by the theme) and the viewer agreed. Blocking. */
    static boolean enabled(Context ctx) {
        return InternetKeys.asks(OnlineConsent.maySend(ctx, switchOn(ctx)), true, apiKey(ctx));
    }

    /** The Bewertungen switch alone (on unless turned off on the TV or by the theme). Blocking. */
    static boolean switchOn(Context ctx) {
        JSONObject merged = Config.overlay(Config.theme(ctx), UserSettings.config(ctx));
        return merged == null || merged.optBoolean(SWITCH, true);
    }

    /** The cache key: one entry per title, kind and year asked for. */
    static String cacheKey(String title, int kind, int year) {
        return norm(title) + "\n" + kind + "\n" + year;
    }

    /** The cached line: "" for a known miss, null when not cached (or stale). */
    static String cached(JSONObject cache, String key, long now) {
        JSONObject e = cache.optJSONObject(key);
        if (e == null) return null;
        String line = e.optString("line", "");
        long age = now - e.optLong("at", 0);
        return age >= 0 && age < (line.isEmpty() ? MISS_MS : HIT_MS) ? line : null;
    }

    /** Adds one answer and drops the oldest entries past {@link #MAX_ENTRIES}. */
    static void remember(JSONObject cache, String key, String line, long now) throws JSONException {
        cache.put(key, new JSONObject().put("line", line == null ? "" : line).put("at", now));
        while (cache.length() > MAX_ENTRIES) {
            String oldest = null;
            long at = Long.MAX_VALUE;
            for (Iterator<String> it = cache.keys(); it.hasNext(); ) {
                String k = it.next();
                long t = cache.optJSONObject(k) == null ? 0 : cache.optJSONObject(k).optLong("at", 0);
                if (t < at) {
                    at = t;
                    oldest = k;
                }
            }
            cache.remove(oldest);
        }
    }

    /**
     * The line for a title, from the cache or one OMDb request; null for none, without a request when the feature
     * is off. A failed request (offline) is not remembered. Blocking: call off the main thread.
     */
    static String lookUp(Context ctx, String title, int kind, int year) {
        if (title == null || norm(title).isEmpty() || !enabled(ctx)) return null;
        String apiKey = apiKey(ctx);
        File file = new File(ctx.getFilesDir(), CACHE_NAME);
        String key = cacheKey(title, kind, year);
        synchronized (LOCK) {
            JSONObject cache = readCache(file);
            long now = System.currentTimeMillis();
            String hit = cached(cache, key, now);
            if (hit != null) return hit.isEmpty() ? null : hit;
            String answer;
            try {
                answer = request(apiKey, title, kind, year);
            } catch (IOException | RuntimeException e) {
                // No exception text: it can hold the request URL, and with it the key.
                Log.i(TAG, "lookup failed");
                return null;
            }
            Log.i(TAG, "looked up one title");
            String line = line(title, kind, year, answer);
            try {
                remember(cache, key, line, now);
                StoredText.write(file, cache.toString());
            } catch (IOException | JSONException e) {
                Log.w(TAG, "could not keep the answer");
            }
            return line;
        }
    }

    private static String request(String apiKey, String title, int kind, int year) throws IOException {
        StringBuilder url = new StringBuilder(OMDB).append(URLEncoder.encode(apiKey, "UTF-8"))
                .append("&t=").append(URLEncoder.encode(title.trim(), "UTF-8"));
        if (kind == Recommendations.FILM) url.append("&type=movie");
        if (kind == Recommendations.SERIES) url.append("&type=series");
        if (kind == Recommendations.FILM && year > 0) url.append("&y=").append(year);
        HttpURLConnection c = (HttpURLConnection) new URL(url.toString()).openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout(5000);
        c.setReadTimeout(10000);
        try {
            int code = c.getResponseCode();
            // 401 is a bad key, answered once and remembered as a miss like any other "no".
            if (code != 200 && code != 401) throw new IOException("HTTP " + code);
            return new String(StoredText.readAll(code == 200 ? c.getInputStream() : c.getErrorStream(),
                    MAX_JSON_BYTES), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private static JSONObject readCache(File file) {
        try {
            String text = StoredText.read(file, MAX_JSON_BYTES * 4);
            return text == null ? new JSONObject() : new JSONObject(text);
        } catch (IOException | JSONException e) {
            return new JSONObject();
        }
    }
}
