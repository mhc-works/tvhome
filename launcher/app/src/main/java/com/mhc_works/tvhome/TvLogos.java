package com.mhc_works.tvhome;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * Which Senderlogo file a station tile shows. A tile only ever reads what is already cached
 * ({@link Artwork#cachedLogoForStation}, off the main thread); the one request goes out when the station's tile is
 * focused ({@link #focus}), and the tiles are told when its logo arrives. Main thread only, except the work it posts.
 */
final class TvLogos {
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Cache reads, quick; apart from the requests so a slow one never holds the other tiles' logos back. */
    private final ExecutorService reads = Executors.newSingleThreadExecutor();
    /** The focus requests, which can wait for the network. */
    private final ExecutorService requests = Executors.newSingleThreadExecutor();
    /** Station name to cached logo path; "" once looked up without a hit. */
    private final Map<String, String> paths = new HashMap<>();
    private final Set<String> looking = new HashSet<>(), fetching = new HashSet<>();
    private final Consumer<String> changed;
    private final boolean on;

    TvLogos(Context ctx, Config cfg, Consumer<String> changed) {
        this.app = ctx.getApplicationContext();
        this.changed = changed;
        this.on = cfg.get(ConfigKeys.SENDERLOGO);
    }

    /** The cached logo's path, or null (also while the cache is being read: the tiles are told if it has one). */
    String pathFor(String station) {
        if (!on) return null;
        String path = paths.get(station);
        if (path != null) return path.isEmpty() ? null : path;
        if (looking.add(station)) {
            run(reads, () -> {
                File file = Artwork.cachedLogoForStation(app, station);
                main.post(() -> {
                    looking.remove(station);
                    if (file != null) found(station, file);
                    else paths.put(station, "");
                });
            });
        }
        return null;
    }

    /** The station's tile took focus: fetch its logo unless it is on hand. Never called for anything else. */
    void focus(String station) {
        if (!on || !paths.getOrDefault(station, "").isEmpty() || !fetching.add(station)) return;
        run(requests, () -> {
            File file = Artwork.logoForStation(app, station);
            main.post(() -> {
                fetching.remove(station);
                if (file != null) found(station, file);
            });
        });
    }

    void close() {
        reads.shutdownNow();
        requests.shutdownNow();
    }

    /** A bind or focus that arrives after close() is dropped. */
    private static void run(ExecutorService pool, Runnable work) {
        try {
            pool.execute(work);
        } catch (RejectedExecutionException closed) {
            // the activity is gone
        }
    }

    private void found(String station, File file) {
        paths.put(station, file.getPath());
        changed.accept(station);
    }
}
