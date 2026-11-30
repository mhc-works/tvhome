package com.mhc_works.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * The hero on Home: the focused card's title, app and badge over a full-screen backdrop, composed off the main thread
 * (Backdrop) and crossfaded in. A show without a large picture looks one up online (Artwork).
 */
final class Hero {
    /** Fast scrolling does not restart the backdrop on every card it passes. */
    private static final long DELAY_MS = 120;
    private static final long CROSSFADE_MS = 350;
    /** The backdrop dims while a strip below the first is focused. */
    private static final float DIM = 0.3f;
    /** Keeps the header readable over a bright picture. */
    private static final int HEADER_SCRIM_DP = 180;

    /** What the hero shows for one card. */
    static final class Item {
        final String key;
        final String title;
        final String subtitle;
        final String appName;
        final Drawable badge;
        /** The best picture: artwork; null when there is none. */
        final String art;
        /** The app's banner or icon (a private copy): its colours tint the backdrop when there is no large picture. */
        final Drawable fallback;
        /** A show's or film's name to look up online when art is not a large landscape picture; null for none. */
        String showTitle;
        /** TVmaze may be asked for showTitle: it knows series only, so a recommended film is left to TMDB. */
        boolean tvmaze;
        /** The title to find Bewertungen for, its kind (Recommendations.FILM, SERIES or UNKNOWN) and year (0: unknown). */
        String scoreTitle;
        int scoreKind, scoreYear;
        /** The app's artwork has baked-in labels (ArtworkPick.labelledArt): a clean online picture replaces it. */
        boolean labelledArt;
        /** Already decoded (Now playing's cover); takes the place of art. */
        Bitmap picture;

        Item(String key, String title, String subtitle, String appName, Drawable badge, String art, Drawable fallback) {
            this.key = key;
            this.title = title;
            this.subtitle = subtitle;
            this.appName = appName;
            this.badge = badge;
            this.art = art;
            this.fallback = fallback;
        }
    }

    private final View root;
    private final ImageCache images;
    private final boolean animations, reducedMotion;
    private final float density;
    private final Runnable shown;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** The Home's page colour (the bottom of the shown backdrop), black until the first one. */
    private int page = 0xFF000000;
    /** Whether the Apps or TV tab is in front: the root then shows Raumlicht's dark page (Ambient, ambient_page). */
    private boolean onTab;
    private ValueAnimator pageFade;
    /** Online lookups wait on the network; their own thread keeps them from holding up anything else. */
    private final ExecutorService lookups = Executors.newSingleThreadExecutor();
    private final View backdrop, text;
    private ImageView front, back;
    private final TextView title, subtitle, app, scores;
    /** Bewertungen are on (an OMDb key and the switch); until known, and without them, their line takes no room. */
    private volatile boolean scoresOn;
    /** Lines already looked up this session, "" for none: focusing a title again asks nobody. */
    private final Map<String, String> scoreLines = new ConcurrentHashMap<>();
    private final ImageView badge;
    private Item pending;
    /** The item on screen now. */
    private Item current;
    /** Read on the lookup thread. */
    private volatile String shownKey;
    /** The hero text fades out while a strip below the first is focused. */
    private boolean visible = true;
    /** The last composed backdrops, a screen each: the current one, its neighbours and the one before. */
    private final LruCache<String, Bitmap> backdrops = new LruCache<>(4);
    /** Items whose backdrop is a full-screen picture already, so no online lookup is needed. */
    private final Set<String> fullBleed = ConcurrentHashMap.newKeySet();
    /**
     * Two backdrops kept outside the LRU, so coming back to Home does not decode them again: the home card's (the
     * first the hero shows) and the one shown last. Dropped with the rest on trim.
     */
    private String homeKey, lastKey;
    private Bitmap homeBitmap, lastBitmap;
    private final Runnable update = this::showPending;

    /** {@code shown} runs after each new item is on screen. */
    Hero(Activity activity, View root, ImageCache images, Config cfg, Runnable shown) {
        this.root = root;
        this.images = images;
        this.animations = cfg.get(ConfigKeys.ANIMATIONS);
        this.reducedMotion = cfg.get(ConfigKeys.REDUCED_MOTION);
        this.shown = shown;
        density = activity.getResources().getDisplayMetrics().density;
        backdrop = activity.findViewById(R.id.backdrop);
        front = activity.findViewById(R.id.backdropA);
        back = activity.findViewById(R.id.backdropB);
        // Dimming fades each picture rather than the frame through an offscreen layer.
        backdrop.forceHasOverlappingRendering(false);
        text = activity.findViewById(R.id.hero);
        title = activity.findViewById(R.id.heroTitle);
        subtitle = activity.findViewById(R.id.heroSubtitle);
        app = activity.findViewById(R.id.heroApp);
        badge = activity.findViewById(R.id.heroBadge);
        scores = activity.findViewById(R.id.heroScores);
        text.setAlpha(0f);
        Context ctx = activity.getApplicationContext();
        onLookupThread(() -> {
            boolean on = Scores.enabled(ctx);
            handler.post(() -> {
                scoresOn = on;
                if (!on) return;
                if (scores.getVisibility() == View.GONE) scores.setVisibility(View.INVISIBLE);
                if (current != null) showScores(current);
            });
        });
    }

    void schedule(Item h) {
        handler.removeCallbacks(update);
        if (h == null || h.key.equals(shownKey)) {
            pending = null;
            return;
        }
        pending = h;
        handler.postDelayed(update, DELAY_MS);
    }

    /** Composes a backdrop ahead, so moving along a strip crossfades without waiting. */
    void prefetch(Item h) {
        compose(h, null);
    }

    /** Fades the hero text, and {@code with}, in or out. */
    void setVisible(boolean show, View... with) {
        if (show == visible) return;
        visible = show;
        for (View v : with) fadeTo(v, show ? 1f : 0f);
        fadeTo(text, show ? 1f : 0f);
    }

    private void fadeTo(View v, float to) {
        v.animate().cancel();
        if (animations) v.animate().alpha(to).setDuration(CROSSFADE_MS).start();
        else v.setAlpha(to);
    }

    /** The strips below the first see the picture dimmed. */
    void dim(boolean dim) {
        fade(dim ? DIM : 1f);
    }

    /** The other tabs show Raumlicht (Ambient) over its dark page instead of the picture. */
    void fade(float to) {
        boolean tab = to == 0f;
        if (tab != onTab) {
            onTab = tab;
            showPage();
        }
        if (backdrop.getAlpha() == to) return;
        if (animations) backdrop.animate().alpha(to).setDuration(CROSSFADE_MS).start();
        else backdrop.setAlpha(to);
    }

    /** The decoded pictures come back from the disk cache on demand. */
    void trim() {
        backdrops.evictAll();
        fullBleed.clear();
        // The keys go too: a cacheComposed() already posted must not put a bitmap back after the trim.
        homeKey = lastKey = null;
        homeBitmap = lastBitmap = null;
    }

    /** The card Home opens on: its backdrop is kept ready, whatever else the cache drops. */
    void pinHome(String key) {
        if (key.equals(homeKey)) return;
        homeKey = key;
        homeBitmap = backdrops.get(key);
    }

    /** The composed backdrop for {@code key} from the cache or a kept slot, or null. Main thread. */
    private Bitmap cachedBackdrop(String key) {
        Bitmap b = backdrops.get(key);
        if (b != null) return b;
        if (key.equals(homeKey) && homeBitmap != null) return homeBitmap;
        return key.equals(lastKey) ? lastBitmap : null;
    }

    private void cacheComposed(String key, Bitmap b) {
        backdrops.put(key, b);
        handler.post(() -> {
            if (key.equals(homeKey)) homeBitmap = b;
        });
    }

    void pause() {
        handler.removeCallbacks(update);
    }

    /** Stops the lookups and drops every hero job still waiting on the main thread; Home builds a new hero. */
    void close() {
        lookups.shutdownNow();
        handler.removeCallbacksAndMessages(null);
    }

    /** Runs {@code work} on the lookup thread, or drops it once {@link #close} stopped that thread. */
    private void onLookupThread(Runnable work) {
        try {
            lookups.execute(work);
        } catch (RejectedExecutionException closed) {
            // close() stopped the pool; a late submit from a queued post or the image thread is dropped.
        }
    }

    private void showPending() {
        if (pending == null) return;
        show(pending);
        shown.run();
    }

    private void show(Item h) {
        pending = null;
        current = h;
        shownKey = h.key;
        title.setText(h.title);
        subtitle.setText(h.subtitle);
        subtitle.setVisibility(h.subtitle != null ? View.VISIBLE : View.INVISIBLE);
        app.setText(h.appName);
        app.setVisibility(h.appName != null ? View.VISIBLE : View.INVISIBLE);
        badge.setImageDrawable(h.badge);
        badge.setVisibility(h.badge != null ? View.VISIBLE : View.INVISIBLE);
        showScores(h);
        float to = visible ? 1f : 0f;
        if (animations && visible) {
            text.setAlpha(0f);
            text.setTranslationY(6 * density);
            text.animate().alpha(to).translationY(0f).setDuration(reducedMotion ? 120 : 220).start();
        } else {
            text.animate().cancel();
            text.setAlpha(to);
        }
        // The previous backdrop stays until the new one is composed, then dissolves into it.
        compose(h, bitmap -> showComposed(h, bitmap));
    }

    /** Crossfades to {@code bitmap} if {@code h} is still the card in the hero, and keeps it as the last one shown. */
    private void showComposed(Item h, Bitmap bitmap) {
        if (!h.key.equals(shownKey)) return;
        lastKey = h.key;
        lastBitmap = bitmap;
        crossfade(bitmap);
    }

    /** The line from this session's answers at once; otherwise looked up on the lookup thread, once per title. */
    private void showScores(Item h) {
        if (!scoresOn) return;
        String key = h.scoreTitle == null ? null : Scores.cacheKey(h.scoreTitle, h.scoreKind, h.scoreYear);
        String known = key == null ? "" : scoreLines.get(key);
        setScores(known);
        if (known != null) return;
        Context ctx = root.getContext().getApplicationContext();
        onLookupThread(() -> {
            if (!h.key.equals(shownKey)) return;
            String line = Scores.lookUp(ctx, h.scoreTitle, h.scoreKind, h.scoreYear);
            scoreLines.put(key, line == null ? "" : line);
            handler.post(() -> {
                if (h.key.equals(shownKey)) setScores(line);
            });
        });
    }

    private void setScores(String line) {
        boolean has = line != null && !line.isEmpty();
        scores.setText(has ? line : null);
        scores.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
    }

    private int headerScrim() {
        return Math.round(HEADER_SCRIM_DP * density);
    }

    /** Composes the backdrop on the image thread (or takes it from the cache) and hands it over on the main thread. */
    private void compose(Item h, Consumer<Bitmap> done) {
        int w = root.getWidth() > 0 ? root.getWidth() : root.getResources().getDisplayMetrics().widthPixels;
        int ht = root.getHeight() > 0 ? root.getHeight() : root.getResources().getDisplayMetrics().heightPixels;
        Bitmap cached = cachedBackdrop(h.key);
        if (cached != null) {
            if (done != null) {
                done.accept(cached);
                if (!fullBleed.contains(h.key)) lookUp(h, w, ht);
            }
            return;
        }
        images.run(() -> {
            if (backdrops.get(h.key) == null) {
                Bitmap picture = h.picture != null ? h.picture : h.art != null ? images.decodeLarge(h.art, w) : null;
                try {
                    cacheComposed(h.key, Backdrop.compose(picture, h.fallback, h.title, w, ht, headerScrim()));
                } catch (RuntimeException | OutOfMemoryError e) {
                    return;
                }
                boolean fills = picture != null && Backdrop.fillsScreen(picture, w, ht);
                if (!ArtworkPick.looksUpOnline(fills, h.labelledArt, h.showTitle != null)) {
                    if (fills) fullBleed.add(h.key);
                } else {
                    // An online picture shown before was evicted with its backdrop; this one asks for it again.
                    fullBleed.remove(h.key);
                    if (done != null) lookUp(h, w, ht);
                }
            }
            Bitmap ready = backdrops.get(h.key);
            if (done != null && ready != null) handler.post(() -> done.accept(ready));
        });
    }

    /**
     * A show without a large landscape picture: asks TVmaze or TMDB (Artwork, cached on disk) on its own
     * thread, so the cards keep loading, and crossfades to it while the hero still shows that card.
     */
    private void lookUp(Item h, int w, int ht) {
        if (h.showTitle == null) return;
        Context ctx = root.getContext().getApplicationContext();
        onLookupThread(() -> {
            // Fast scrolling queues many cards; only the one still in the hero is worth a request.
            if (!h.key.equals(shownKey)) return;
            File file = Artwork.backdropForShow(ctx, h.showTitle, h.scoreKind, h.scoreYear, h.tvmaze,
                    h.labelledArt);
            if (file == null) return;
            images.run(() -> {
                Bitmap picture = images.decodeLarge(file.getPath(), w);
                if (picture == null || !Backdrop.fillsScreen(picture, w, ht, Backdrop.ONLINE_UPSCALE)) return;
                Bitmap composed;
                try {
                    composed = Backdrop.compose(picture, h.fallback, h.title, w, ht, headerScrim(),
                            Backdrop.ONLINE_UPSCALE);
                } catch (RuntimeException | OutOfMemoryError e) {
                    return;
                }
                cacheComposed(h.key, composed);
                fullBleed.add(h.key);
                handler.post(() -> showComposed(h, composed));
            });
        });
    }

    /** The root's colour: the Home's page, or Raumlicht's dark page; a tab switch blends between them. */
    private void showPage() {
        int to = onTab ? root.getContext().getColor(R.color.ambient_page) : page;
        if (pageFade != null) pageFade.cancel();
        Drawable bg = root.getBackground();
        int from = bg instanceof ColorDrawable
                ? ((ColorDrawable) bg).getColor() : to;
        if (!animations || from == to) {
            root.setBackgroundColor(to);
            return;
        }
        pageFade = ValueAnimator.ofArgb(from, to).setDuration(CROSSFADE_MS);
        pageFade.addUpdateListener(a -> root.setBackgroundColor((int) a.getAnimatedValue()));
        pageFade.start();
    }

    /** Dissolves the old backdrop into the new one; the page colour under it follows. */
    private void crossfade(Bitmap composed) {
        ImageView incoming = back, outgoing = front;
        if (outgoing.getTag() == composed) return;
        front = incoming;
        back = outgoing;
        incoming.animate().cancel();
        outgoing.animate().cancel();
        incoming.setImageBitmap(composed);
        incoming.setTag(composed);
        page = composed.getPixel(composed.getWidth() / 2, composed.getHeight() - 1);
        showPage();
        if (animations) {
            incoming.setAlpha(0f);
            incoming.animate().alpha(1f).setDuration(CROSSFADE_MS).start();
            outgoing.animate().alpha(0f).setDuration(CROSSFADE_MS).withEndAction(() -> {
                if (back == outgoing) {
                    outgoing.setImageDrawable(null);
                    outgoing.setTag(null);
                }
            }).start();
        } else {
            incoming.setAlpha(1f);
            outgoing.setAlpha(0f);
        }
    }
}
