package com.mhc_works.tvhome;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * High-resolution hero backdrops from free sources: TVmaze for shows (CC BY-SA, tvmaze.com, no key), TMDB for shows
 * and films TVmaze does not know (only with the viewer's own key, the theme's {@code tmdb_api_key}). This
 * product uses the TMDB API but is not endorsed or certified by TMDB.
 * Every call blocks, so call it off the main thread. Images are kept as downloaded in cacheDir/artwork; a small
 * index in filesDir remembers hits for 60 days and misses for 7.
 * Returns null, without any request, when {@code online_artwork} is off or the viewer has not agreed
 * ({@link OnlineConsent}).
 */
final class Artwork {
    private static final String USER_AGENT =
            "MHC-TV-Home/1.0 (Android TV home screen; +https://github.com/mhc-works/tvhome)";
    private static final String TVMAZE = "https://api.tvmaze.com/";
    private static final String TMDB = "https://api.themoviedb.org/3/";
    private static final String TMDB_IMAGE = "https://image.tmdb.org/t/p/original";
    static final String TMDB_KEY = InternetKeys.TMDB;
    private static final String TAG = "TvHome.Artwork";
    private static final String INDEX_NAME = "artwork_index.json";
    private static final long BUDGET_BYTES = 40L * 1024 * 1024;
    private static final int MAX_IMAGE_BYTES = 12 * 1024 * 1024;
    private static final int MAX_JSON_BYTES = 1024 * 1024;
    /** TVmaze allows 20 calls per 10 s per IP; one every 600 ms stays under it. */
    private static final long TVMAZE_GAP_MS = 600;
    private static final long BACKOFF_MS = 3000;

    /**
     * Guards the index file only, never a request, so a cached logo ({@link #cachedLogoForStation}) never waits for a
     * lookup. Reads need it too: AtomicFile's read can restore the backup a write is replacing.
     */
    private static final Object LOCK = new Object();
    /** Guarded by Artwork.class: {@link #tvmaze} is synchronized. */
    private static long lastTvmazeCall;

    private Artwork() {}

    /**
     * A show's or film's backdrop. mayAskTvmaze says TVmaze may be asked (a series, or any title of Weiterschauen): its
     * search takes the title as given, then each cleaned variant that is named exactly so. Then TMDB, when the theme
     * has a key. kind and year are as Recommendations has them. Without a key and without TVmaze nothing is asked
     * and nothing is remembered. labelled: the app's own art has baked-in labels, so TMDB alone answers when it has
     * a key (ArtworkPick.asksTvmaze).
     */
    static File backdropForShow(Context ctx, String title, int kind, int year, boolean mayAskTvmaze, boolean labelled) {
        if (!enabled(ctx) || ArtworkPick.normalise(title).isEmpty()) return null;
        String tmdbKey = tmdbKey(ctx);
        boolean hasTmdbKey = tmdbKey != null;
        boolean tvmaze = ArtworkPick.asksTvmaze(mayAskTvmaze, labelled, hasTmdbKey);
        if (!ArtworkPick.asksAnyone(tvmaze, hasTmdbKey)) return null;
        String key = ArtworkPick.showKey(title, kind, year, tvmaze, hasTmdbKey);
        return fetch(ctx, key, ".jpg", () -> {
            List<String> variants = ArtworkPick.titleVariants(title);
            ArtworkPick.Pick fromTvmaze = tvmaze ? tvmazeBackdrop(variants) : null;
            if (fromTvmaze != null && ArtworkPick.tvmazeSuffices(fromTvmaze.width, hasTmdbKey)) return Lookup.of(fromTvmaze.url);
            Lookup fromTmdb = hasTmdbKey ? tmdbBackdrop(variants, kind, year, tmdbKey) : null;
            if (fromTmdb != null) return fromTmdb;
            return fromTvmaze == null ? Lookup.MISS : Lookup.of(fromTvmaze.url);
        });
    }

    /** The first wide-enough TVmaze backdrop over the variants, else the first small one, else null. */
    private static ArtworkPick.Pick tvmazeBackdrop(List<String> variants) throws IOException {
        ArtworkPick.Pick tooSmall = null;
        for (int i = 0; i < variants.size(); i++) {
            String found = tvmaze("singlesearch/shows?q=" + encode(variants.get(i)));
            if (found == null || i > 0 && !ArtworkPick.showNamed(found, variants.get(i))) continue;
            String id = idOf(found);
            String images = id == null ? null : tvmaze("shows/" + id + "/images");
            ArtworkPick.Pick pick = images == null ? null : ArtworkPick.backdropPick(images);
            if (pick == null) continue;
            if (pick.width >= ArtworkPick.MIN_BACKDROP_WIDTH) return pick;
            if (tooSmall == null) tooSmall = pick;
        }
        return tooSmall;
    }

    /** The TMDB backdrop of the first variant TMDB knows by that name, the widest one it has; null when none. */
    private static Lookup tmdbBackdrop(List<String> variants, int kind, int year, String tmdbKey) throws IOException {
        for (String variant : variants) {
            String found = tmdb("search/multi?include_adult=false&language=" + Locale.getDefault().toLanguageTag()
                    + "&query=" + encode(variant), tmdbKey);
            ArtworkPick.TmdbMatch match = found == null ? null : ArtworkPick.tmdbMatch(found, variant, kind, year);
            if (match == null) continue;
            // The search gives the main backdrop; the image list may hold a wider one.
            String widest = null;
            try {
                String images = tmdb(match.type + "/" + match.id + "/images", tmdbKey);
                widest = images == null ? null : ArtworkPick.widestTmdbBackdrop(images);
            } catch (IOException ignored) {
            }
            return widest == null || widest.equals(match.backdrop) ? Lookup.of(TMDB_IMAGE + match.backdrop)
                    : Lookup.of(TMDB_IMAGE + widest, TMDB_IMAGE + match.backdrop);
        }
        return null;
    }

    /** The viewer's TMDB key or read access token, from the app or else the theme, or null. Blocking. */
    private static String tmdbKey(Context ctx) {
        return InternetKeys.get(ctx, TMDB_KEY);
    }

    /** The file stems to try for a station's logo: empty when the switches are off or the name gives none. */
    private static List<String> logoStems(Context ctx, String name) {
        if (ctx == null || !Config.load(ctx).senderlogo) return Collections.emptyList();
        return SenderLogo.candidates(name);
    }

    /**
     * A station's Senderlogo (tv-logo/tv-logos on raw.githubusercontent.com): the first candidate file the source
     * has. A hit is kept 90 days, a miss (every candidate answered 404 or 403) 7. A failure (no network, a timeout,
     * HTTP 429 or 5xx) throws in download(), which fetch() turns into null without writing the index. Null without
     * a match or a request.
     */
    static File logoForStation(Context ctx, String name) {
        // A cached logo (cachedLogoForStation) is shown without the consent.
        if (!OnlineConsent.maySend(ctx, true)) return null;
        List<String> stems = logoStems(ctx, name);
        if (stems.isEmpty()) return null;
        return fetch(ctx, SenderLogo.KEY_PREFIX + stems.get(0), ".png", () -> {
            String[] urls = new String[stems.size()];
            for (int i = 0; i < urls.length; i++) urls[i] = SenderLogo.url(stems.get(i));
            return Lookup.of(urls);
        });
    }

    /**
     * A station's Senderlogo only when it is already on disk and fresh: never a request. Blocking disk read, so
     * off the main thread. Null without a switch, a candidate or a cached hit.
     */
    static File cachedLogoForStation(Context ctx, String name) {
        List<String> stems = logoStems(ctx, name);
        if (stems.isEmpty()) return null;
        String key = SenderLogo.KEY_PREFIX + stems.get(0);
        synchronized (LOCK) {
            try {
                ArtworkIndex index = ArtworkIndex.fromJson(read(new File(ctx.getFilesDir(), INDEX_NAME)));
                String file = ArtworkIndex.cachedFile(index.get(key), key, System.currentTimeMillis());
                File hit = file == null ? null : new File(cacheDir(ctx), file);
                return hit != null && hit.isFile() ? hit : null;
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    private static boolean enabled(Context ctx) {
        return ctx != null && OnlineConsent.maySend(ctx, Config.load(ctx).onlineArtwork);
    }

    /** Candidate image URLs in preference order, or a definite miss; null means the lookup failed and nothing is remembered. */
    private static final class Lookup {
        static final Lookup MISS = new Lookup(new String[0], null);
        final String[] urls;
        /** More candidates, asked for only when none of urls exist. */
        final Fallback fallback;

        private Lookup(String[] urls, Fallback fallback) {
            this.urls = urls;
            this.fallback = fallback;
        }

        static Lookup of(String... urls) {
            return new Lookup(urls, null);
        }

        static Lookup of(String[] urls, Fallback fallback) {
            return new Lookup(urls, fallback);
        }
    }

    private interface Fallback {
        String[] more() throws IOException;
    }

    private interface Resolver {
        Lookup resolve() throws IOException;
    }

    /** Also holds {@link ImageCache}'s downloads; both trim the folder oldest-used first to the same budget. */
    static File cacheDir(Context ctx) {
        return new File(ctx.getCacheDir(), "artwork");
    }

    private static File fetch(Context ctx, String key, String ext, Resolver resolver) {
        File dir = cacheDir(ctx);
        File indexFile = new File(ctx.getFilesDir(), INDEX_NAME);
        try {
            synchronized (LOCK) {
                if (!dir.isDirectory() && !dir.mkdirs()) return null;
                ArtworkIndex.Entry cached = lookupFresh(freshIndex(indexFile, dir), key, dir);
                if (cached != null) {
                    if (cached.miss) return null;
                    File hit = new File(dir, cached.file);
                    hit.setLastModified(System.currentTimeMillis());
                    return hit;
                }
            }

            Lookup lookup = resolver.resolve();
            if (lookup == null) return null;
            String name = sha1(key) + ext;
            File out = new File(dir, name);
            String used = null;
            String[] urls = lookup.urls;
            for (int pass = 0; pass < 2 && used == null; pass++) {
                for (String url : urls) {
                    if (download(url, out)) {
                        used = url;
                        break;
                    }
                }
                if (used != null || lookup.fallback == null || pass == 1) break;
                urls = lookup.fallback.more();
            }

            synchronized (LOCK) {
                // Read again: another lookup may have written the index meanwhile.
                ArtworkIndex index = freshIndex(indexFile, dir);
                long now = System.currentTimeMillis();
                index.put(key, used == null ? new ArtworkIndex.Entry("", null, now, true)
                        : new ArtworkIndex.Entry(used, name, now, false));
                trim(index, dir, used == null ? null : name);
                StoredText.write(indexFile, index.toJson());
            }
            return used == null ? null : out;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The index without its stale entries, whose files are deleted. Under LOCK. */
    private static ArtworkIndex freshIndex(File indexFile, File dir) {
        ArtworkIndex index = ArtworkIndex.fromJson(read(indexFile));
        for (String name : index.prune(System.currentTimeMillis())) new File(dir, name).delete();
        return index;
    }

    private static ArtworkIndex.Entry lookupFresh(ArtworkIndex index, String key, File dir) {
        ArtworkIndex.Entry e = index.get(key);
        if (e == null) return null;
        if (!e.miss && (e.file == null || !new File(dir, e.file).isFile())) return null;
        return e;
    }

    private static void trim(ArtworkIndex index, File dir, String keep) {
        trim(dir, keep);
        String[] left = dir.list();
        if (left != null) index.forgetMissing(new HashSet<>(Arrays.asList(left)));
    }

    /** Deletes the oldest-used files over the budget, never {@code keep}. */
    static void trim(File dir, String keep) {
        File[] files = dir.listFiles();
        if (files == null) return;
        List<ArtworkIndex.CacheFile> infos = new ArrayList<>();
        for (File f : files) infos.add(new ArtworkIndex.CacheFile(f.getName(), f.length(), f.lastModified()));
        for (String name : ArtworkIndex.evict(infos, BUDGET_BYTES, keep)) new File(dir, name).delete();
    }

    private static String idOf(String showJson) {
        try {
            long id = new JSONObject(showJson).optLong("id", 0);
            return id > 0 ? String.valueOf(id) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** One TVmaze GET, spaced under the rate limit; a 429 waits once and retries. A 404 gives null. */
    private static synchronized String tvmaze(String path) throws IOException {
        for (int attempt = 0; attempt < 2; attempt++) {
            long wait = lastTvmazeCall + TVMAZE_GAP_MS - System.currentTimeMillis();
            if (wait > 0) sleep(wait);
            lastTvmazeCall = System.currentTimeMillis();
            Log.i(TAG, "TVmaze request");
            HttpURLConnection c = open(TVMAZE + path);
            try {
                int code = c.getResponseCode();
                if (code == 429) {
                    sleep(BACKOFF_MS);
                    continue;
                }
                if (code == 404) return null;
                if (code != 200) throw new IOException("HTTP " + code);
                return new String(StoredText.readAll(c.getInputStream(), MAX_JSON_BYTES), StandardCharsets.UTF_8);
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("rate limited");
    }

    /**
     * One TMDB GET. A v3 key (32 hex digits) goes in the query, a v4 read access token (a long JWT) as a bearer
     * header. A 404 gives null; a 429 or anything else is a failure that is not remembered.
     */
    private static String tmdb(String path, String key) throws IOException {
        boolean token = key.length() > 40;
        HttpURLConnection c = open(TMDB + path + (token ? "" : (path.contains("?") ? "&" : "?") + "api_key=" + encode(key)));
        if (token) c.setRequestProperty("Authorization", "Bearer " + key);
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new IOException("HTTP " + code);
            return new String(StoredText.readAll(c.getInputStream(), MAX_JSON_BYTES), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private static String text(String url) throws IOException {
        HttpURLConnection c = open(url);
        try {
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new IOException("HTTP " + code);
            return new String(StoredText.readAll(c.getInputStream(), MAX_JSON_BYTES), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /** Saves an image to out through a temp file; false on 404 or anything that is not an image. */
    private static boolean download(String url, File out) throws IOException {
        if (!mayLoad(url)) return false; // a refused address is a miss, which the index remembers
        HttpURLConnection c = open(url);
        try {
            int code = c.getResponseCode();
            if (ArtworkIndex.isMiss(code)) return false;
            if (code != 200) throw new IOException("HTTP " + code);
            String type = c.getContentType();
            if (type == null || !type.startsWith("image/")) return false;
            byte[] data = StoredText.readAll(c.getInputStream(), MAX_IMAGE_BYTES);
            File tmp = new File(out.getPath() + ".tmp");
            try (FileOutputStream os = new FileOutputStream(tmp)) {
                os.write(data);
            }
            if (!tmp.renameTo(out)) {
                tmp.delete();
                throw new IOException("rename failed");
            }
            return true;
        } finally {
            c.disconnect();
        }
    }

    /** The one rule for a picture address: https only. An http:// address counts as no picture. */
    static boolean mayLoad(String url) {
        return url.regionMatches(true, 0, "https://", 0, 8);
    }

    /** An http:// or https:// address in any spelling, as opposed to a file or a content URI. */
    static boolean isWeb(String source) {
        return mayLoad(source) || source.regionMatches(true, 0, "http://", 0, 7);
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout(5000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", USER_AGENT);
        c.setRequestProperty("Accept", "*/*");
        return c;
    }

    private static String read(File f) {
        try {
            return StoredText.read(f, MAX_JSON_BYTES);
        } catch (IOException e) {
            return null;
        }
    }

    private static void sleep(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
    }

    private static String encode(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
