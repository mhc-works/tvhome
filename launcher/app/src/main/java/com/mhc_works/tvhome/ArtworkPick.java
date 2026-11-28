package com.mhc_works.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Pure choices for {@link Artwork}: name normalising and picking from the TVmaze JSON. */
final class ArtworkPick {
    private ArtworkPick() {}

    /** Lower case, trademark signs dropped, every other run of punctuation or spaces one space. */
    static String normalise(String name) {
        if (name == null) return "";
        StringBuilder out = new StringBuilder();
        boolean gap = false;
        for (char c : name.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c == '™' || c == '®' || c == '©') continue;
            if (Character.isLetterOrDigit(c)) {
                if (gap && out.length() > 0) out.append(' ');
                out.append(c);
                gap = false;
            } else {
                gap = true;
            }
        }
        return out.toString();
    }

    /** Narrower than this a backdrop is not worth showing (the hero stretches online pictures up to 1.5 times at 1080p). */
    static final int MIN_BACKDROP_WIDTH = 1280;

    /** Apps whose artwork has labels baked in ("NEUE SERIE", "NEUER FILM", "TOP 10") that land behind the header. */
    private static final Set<String> LABELLED_ART = Collections.singleton("com.amazon.amazonvideo.livingroom");

    static boolean labelledArt(String pkg) {
        return pkg != null && LABELLED_ART.contains(pkg);
    }

    /**
     * Whether the hero looks a title up online: when the app's picture is too small for the screen, or when it fills
     * it but carries baked-in labels. A clean full-screen picture asks nobody, so other apps make no extra requests.
     */
    static boolean looksUpOnline(boolean fillsScreen, boolean labelled, boolean hasTitle) {
        return hasTitle && (!fillsScreen || labelled);
    }

    /**
     * Whether TVmaze is asked for a show. Not for labelled art when TMDB has a key: TVmaze's backdrops often carry
     * the title lettering, and the TMDB lookup prefers a picture without text.
     */
    static boolean asksTvmaze(boolean tvmaze, boolean labelled, boolean hasTmdbKey) {
        return tvmaze && !(labelled && hasTmdbKey);
    }

    /**
     * Whether looking a show or film up asks anybody: TVmaze when it may be asked, TMDB when the theme has a key.
     * When it asks nobody the lookup makes no request and leaves nothing in the index, so a TV without a key
     * behaves for a recommended film as it did before TMDB.
     */
    static boolean asksAnyone(boolean tvmaze, boolean hasTmdbKey) {
        return tvmaze || hasTmdbKey;
    }

    /** The index key of a show or film lookup: one entry per title, kind and year, and per set of sources asked. */
    static String showKey(String title, int kind, int year, boolean tvmaze, boolean hasTmdbKey) {
        return "show:" + normalise(title) + '|' + kind + '|' + year + (tvmaze ? "|tvmaze" : "") + (hasTmdbKey ? "|tmdb" : "");
    }

    /**
     * Whether a TVmaze picture of this width ends the lookup. One too small for the hero only stands in when TMDB
     * has nothing better, so with a key TMDB is asked first.
     */
    static boolean tvmazeSuffices(int width, boolean hasTmdbKey) {
        return width >= MIN_BACKDROP_WIDTH || !hasTmdbKey;
    }

    /** A picture's address and width in pixels. */
    static final class Pick {
        final String url;
        final int width;

        Pick(String url, int width) {
            this.url = url;
            this.width = width;
        }
    }

    /** A TMDB search result: {@code type} is "tv" or "movie", {@code backdrop} a path such as "/abc.jpg". */
    static final class TmdbMatch {
        final String type, id, backdrop;

        TmdbMatch(String type, String id, String backdrop) {
            this.type = type;
            this.id = id;
            this.backdrop = backdrop;
        }
    }

    /**
     * The widest landscape "background" in a TVmaze /shows/ID/images array, else the widest landscape "banner";
     * null when there is none. Portrait posters never qualify.
     */
    static Pick backdropPick(String imagesJson) {
        try {
            JSONArray images = new JSONArray(imagesJson);
            Pick background = widest(images, "background");
            return background != null ? background : widest(images, "banner");
        } catch (Exception e) {
            return null;
        }
    }

    private static Pick widest(JSONArray images, String type) {
        Pick best = null;
        long bestArea = 0;
        for (int i = 0; i < images.length(); i++) {
            JSONObject image = images.optJSONObject(i);
            if (image == null || !type.equals(image.optString("type"))) continue;
            JSONObject resolutions = image.optJSONObject("resolutions");
            JSONObject original = resolutions == null ? null : resolutions.optJSONObject("original");
            if (original == null) continue;
            int w = original.optInt("width", 0);
            int h = original.optInt("height", 0);
            String url = original.optString("url", "");
            if (w <= 0 || h <= 0 || w < h || url.isEmpty()) continue;
            long area = (long) w * h;
            if (area > bestArea) {
                bestArea = area;
                best = new Pick(url, w);
            }
        }
        return best;
    }

    private static final Pattern EPISODE_PREFIX = Pattern.compile("^(?:Folge|Episode|Staffel|Teil)\\s*\\d+\\s*[|:\\-\u2013]\\s*", Pattern.CASE_INSENSITIVE);
    private static final Pattern EPISODE_SUFFIX = Pattern.compile("\\s*(?:\\(\\s*S\\d+\\s*[/ ]?\\s*E\\d+\\s*\\)|\\bS\\d+\\s*E\\d+\\b|\\((?:19|20)\\d\\d\\)|\u2026|\\.\\.\\.)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final String[] SEPARATORS = {" - ", " \u2013 ", " \u2014 ", " \u00B7 ", " | ", ": "};
    private static final int MIN_TITLE = 4, MIN_PART = 6;

    /**
     * What to search for, best first: the title as given, then without a leading "Folge 1 |", a trailing
     * "(S01/E01)", "S1E1", "(2024)" or ellipsis, and with a title an app wrote twice ("X - X") once, then the
     * part before and the part after the first " - ", " \u2013 ", " \u00B7 ", " | " or ": " of that. A part under
     * {@value #MIN_PART} letters is left out: "Natur" alone finds the wrong show.
     */
    static List<String> titleVariants(String title) {
        List<String> out = new ArrayList<>();
        if (title == null || normalise(title).isEmpty()) return out;
        String given = title.trim();
        out.add(given);
        String cleaned = given;
        for (boolean changed = true; changed; ) {
            String next = EPISODE_SUFFIX.matcher(EPISODE_PREFIX.matcher(cleaned).replaceFirst("")).replaceFirst("").trim();
            String once = writtenTwice(next);
            if (once != null) next = once;
            changed = !next.equals(cleaned) && !next.isEmpty();
            if (changed) cleaned = next;
        }
        addVariant(out, cleaned, MIN_TITLE);
        String[] parts = splitAtFirstSeparator(cleaned);
        if (parts != null) {
            addVariant(out, parts[0], MIN_PART);
            addVariant(out, parts[1], MIN_PART);
        }
        return out;
    }

    /** "X - X" (any separator, X as written the first time), or null when the text is not one thing written twice. */
    private static String writtenTwice(String text) {
        for (String separator : SEPARATORS) {
            for (int i = text.indexOf(separator); i > 0; i = text.indexOf(separator, i + 1)) {
                String head = text.substring(0, i), tail = text.substring(i + separator.length());
                if (normalise(head).equals(normalise(tail))) return head.trim();
            }
        }
        return null;
    }

    /** The text before and after the first separator, or null when there is none. */
    private static String[] splitAtFirstSeparator(String text) {
        int at = -1, width = 0;
        for (String separator : SEPARATORS) {
            int i = text.indexOf(separator);
            if (i > 0 && (at < 0 || i < at)) {
                at = i;
                width = separator.length();
            }
        }
        return at < 0 ? null : new String[] {text.substring(0, at), text.substring(at + width)};
    }

    private static void addVariant(List<String> out, String candidate, int minLetters) {
        String c = candidate.trim();
        if (normalise(c).length() < minLetters) return;
        for (String have : out) if (normalise(have).equals(normalise(c))) return;
        out.add(c);
    }

    /** True when a TVmaze show's name is the wanted title, case and punctuation aside. */
    static boolean showNamed(String showJson, String wanted) {
        try {
            return normalise(new JSONObject(showJson).optString("name")).equals(normalise(wanted));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * The first TMDB search/multi result that has a backdrop and is called wanted (in the language asked for, case
     * and punctuation aside), as a {@link TmdbMatch}; null when none is. A near name
     * is no match, nor is the original name: an older show can share it with the one wanted. A result of the kind
     * asked for wins over one of the other kind, because apps often call an episode a film. A film also has to be
     * from year (when both are known) give or take one; for a series the year says little, so it is not asked.
     * kind is Recommendations.FILM, SERIES or UNKNOWN.
     */
    static TmdbMatch tmdbMatch(String searchJson, String wanted, int kind, int year) {
        String want = normalise(wanted);
        if (want.isEmpty()) return null;
        try {
            JSONArray results = new JSONObject(searchJson).optJSONArray("results");
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; results != null && i < results.length(); i++) {
                    JSONObject r = results.optJSONObject(i);
                    if (r == null) continue;
                    String type = r.optString("media_type", "");
                    boolean movie = "movie".equals(type);
                    if (!movie && !"tv".equals(type)) continue;
                    if (pass == 0 && (kind == Recommendations.FILM && !movie || kind == Recommendations.SERIES && movie)) continue;
                    String path = r.optString("backdrop_path", "");
                    long id = r.optLong("id", 0);
                    if (!path.startsWith("/") || id <= 0) continue;
                    if (!want.equals(normalise(r.optString(movie ? "title" : "name")))) continue;
                    String date = r.optString(movie ? "release_date" : "first_air_date", "");
                    if (movie && year > 0 && date.length() >= 4 && Character.isDigit(date.charAt(0))
                            && Math.abs(Integer.parseInt(date.substring(0, 4)) - year) > 1) continue;
                    return new TmdbMatch(type, String.valueOf(id), path);
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    /**
     * The widest landscape backdrop path in a TMDB /images response, else null. One without text (no language)
     * wins over a wider one with the title printed on it: the hero prints its own.
     */
    static String widestTmdbBackdrop(String imagesJson) {
        try {
            JSONArray backdrops = new JSONObject(imagesJson).optJSONArray("backdrops");
            String best = null;
            boolean bestPlain = false;
            int bestWidth = 0;
            for (int i = 0; backdrops != null && i < backdrops.length(); i++) {
                JSONObject b = backdrops.optJSONObject(i);
                if (b == null) continue;
                String path = b.optString("file_path", "");
                int w = b.optInt("width", 0), h = b.optInt("height", 0);
                if (!path.startsWith("/") || w <= 0 || h <= 0 || w < h) continue;
                boolean plain = b.isNull("iso_639_1") || b.optString("iso_639_1", "").isEmpty();
                if (best == null || plain && !bestPlain || plain == bestPlain && w > bestWidth) {
                    best = path;
                    bestPlain = plain;
                    bestWidth = w;
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }
}
