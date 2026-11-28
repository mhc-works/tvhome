package com.mhc_works.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure choices for a station's Senderlogo (see GLOSSARY.md): which file names of the tv-logo/tv-logos German folder
 * to try for a station name. Lifetimes live in {@link ArtworkIndex}. No request is made here; {@link Artwork} asks.
 */
final class SenderLogo {
    static final String BASE = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/germany/";
    /** Cache key prefix; its digit is the matching version, raised when the name rules change so old misses lapse. */
    static final String KEY_PREFIX = "logo2:";
    static final long HIT_TTL_MS = 90L * 24 * 60 * 60 * 1000;

    private static final Set<String> QUALITY = new HashSet<>(Arrays.asList("hd", "uhd", "fhd", "4k", "sd"));
    /** Variants the source keeps next to the main logo; never picked. */
    private static final Set<String> VARIANTS = new HashSet<>(Arrays.asList("alt", "hz"));
    /** Trailing words that add nothing to a station's name ("NDR FS"); like regions, they are tried without. */
    private static final Set<String> GENERIC =
            new HashSet<>(Arrays.asList("fernsehen", "fs", "nds", "hh", "ni", "sh", "mv"));
    /** Trailing words that make a station regional ("WDR Köln"); the station's own logo is the fallback. */
    private static final Set<String> REGIONS = new HashSet<>(Arrays.asList(
            "koln", "munster", "bonn", "essen", "dortmund", "dusseldorf", "bielefeld", "aachen", "siegen", "wuppertal",
            "duisburg", "hamburg", "berlin", "brandenburg", "bremen", "bayern", "hessen", "sachsen", "thuringen",
            "niedersachsen", "nord", "sud", "ost", "west", "mitte", "munchen", "stuttgart", "mainz", "leipzig",
            "dresden", "saarland", "franken", "baden"));
    /**
     * Names whose file stem differs from the name. Key: the cleaned name in lower case with no spaces or dashes
     * ("zdfneo"); value: the file stem in the source ("zdf-neo"). Grows only on observed misses; these were read off
     * the source's folder listing, not yet sampled against the TV's channel list.
     */
    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        ALIASES.put("ard", "das-erste");
        ALIASES.put("zdfneo", "zdf-neo");
        ALIASES.put("hse24", "hse");
        ALIASES.put("zdfinfo", "zdf-info");
        ALIASES.put("qvc2", "qvc");
        ALIASES.put("euronews", "euronews-deutsch");
        ALIASES.put("deluxemusiktv", "deluxe-music");
        ALIASES.put("prosieben", "pro-sieben");
        ALIASES.put("prosiebenmaxx", "pro-sieben-maxx");
        ALIASES.put("prosiebenfun", "pro-sieben-fun");
    }

    private SenderLogo() {}

    /** File stems to try in order (the full name first, then the station without its region); empty: nothing to ask. */
    static List<String> candidates(String name) {
        List<String> out = new ArrayList<>();
        if (name == null) return out;
        String s = fold(name.toLowerCase(Locale.ROOT)).replaceAll("\\([^)]*\\)\\s*$", " ");
        List<String> words = new ArrayList<>();
        for (String w : s.split("[^a-z0-9+]+")) if (!w.isEmpty()) words.add(w);
        // "RTL+" is a station of its own; any other trailing plus is a quality mark.
        if (words.size() == 1 && words.get(0).equals("rtl+")) words.set(0, "rtl-plus");
        // Quality marks go wherever they sit ("WDR HD Köln HD"); a trailing "+" is one only when not "RTL+".
        List<String> kept = new ArrayList<>();
        for (String w : words) {
            String bare = w.endsWith("+") ? w.substring(0, w.length() - 1) : w;
            if (!bare.isEmpty() && !QUALITY.contains(bare)) kept.add(bare.equals(w) ? w : bare);
        }
        words = kept;
        if (words.isEmpty() || VARIANTS.contains(words.get(words.size() - 1))) return out;
        add(out, words);
        // Then without trailing region or generic words, one at a time: "NDR FS HH" gives "NDR FS", then "NDR".
        for (int last = words.size() - 1; last > 0; last--) {
            String w = words.get(last);
            if (!REGIONS.contains(w) && !GENERIC.contains(w)) break;
            add(out, words.subList(0, last));
        }
        return out;
    }

    private static void add(List<String> out, List<String> words) {
        String joined = String.join("-", words);
        String alias = ALIASES.get(joined.replace("-", ""));
        String stem = alias != null ? alias : joined;
        if (!out.contains(stem)) out.add(stem);
    }

    private static String fold(String s) {
        return s.replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss");
    }

    static String url(String stem) {
        return BASE + stem + "-de.png";
    }
}
