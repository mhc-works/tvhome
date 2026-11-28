package com.mhc_works.tvhome;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;

/**
 * Raumlicht: under the Apps and TV tabs the focused tile's own colours light the room, as the hero's picture does on
 * the Home. The tile is reduced with HeroArt (48×27 pixels, about 5 KB), stretched over the screen by an ImageView and
 * darkened towards the far corner by a neutral scrim (ambient_scrim.xml). Two layers crossfade; nothing is drawn per
 * frame, and with animations off the light changes at once. Main thread only.
 */
final class Ambient {
    /** Waits for the focus to settle, so scrolling across a row does not repaint the room for every tile. */
    private static final long DELAY_MS = 120;
    private static final long CROSSFADE_MS = 350;
    private final View layer;
    private ImageView shown, hidden;
    private final boolean animations;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> lights = new LruCache<>(32);
    private String shownKey;
    private Runnable pending;

    Ambient(View layer, ImageView first, ImageView second, boolean animations) {
        this.layer = layer;
        this.shown = first;
        this.hidden = second;
        this.animations = animations;
    }

    /** The Apps or TV tab came to the front (true) or went (false). */
    void setOn(boolean on) {
        float to = on ? 1f : 0f;
        layer.animate().cancel();
        if (animations) layer.animate().alpha(to).setDuration(CROSSFADE_MS).start();
        else layer.setAlpha(to);
    }

    /** A tile took focus; art is its banner, icon or Senderlogo, or null for no light (the room stays dark). */
    void show(String key, Drawable art) {
        if (pending != null) handler.removeCallbacks(pending);
        pending = () -> {
            pending = null;
            if (key.equals(shownKey)) return;
            shownKey = key;
            Bitmap light = art == null ? null : lights.get(key);
            if (art != null && light == null) {
                light = HeroArt.from(art);
                if (light != null) lights.put(key, light);
            }
            crossfade(light);
        };
        handler.postDelayed(pending, animations ? DELAY_MS : 0);
    }

    private void crossfade(Bitmap light) {
        ImageView incoming = hidden, outgoing = shown;
        shown = incoming;
        hidden = outgoing;
        incoming.animate().cancel();
        outgoing.animate().cancel();
        incoming.setImageBitmap(light);
        float to = light == null ? 0f : AmbientPick.strength(average(light));
        if (animations) {
            incoming.setAlpha(0f);
            incoming.animate().alpha(to).setDuration(CROSSFADE_MS).start();
            outgoing.animate().alpha(0f).setDuration(CROSSFADE_MS).start();
        } else {
            incoming.setAlpha(to);
            outgoing.setAlpha(0f);
        }
    }

    private static int average(Bitmap light) {
        int[] px = new int[light.getWidth() * light.getHeight()];
        light.getPixels(px, 0, light.getWidth(), 0, 0, light.getWidth(), light.getHeight());
        return AmbientPick.average(px);
    }

    void close() {
        if (pending != null) handler.removeCallbacks(pending);
        lights.evictAll();
    }
}
