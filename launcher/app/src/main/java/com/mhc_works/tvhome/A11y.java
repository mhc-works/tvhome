package com.mhc_works.tvhome;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.provider.Settings;
import android.view.View;

/** TalkBack and high-contrast helpers shared by the cards and the header. */
final class A11y {
    private A11y() { }

    /** "title, app" for a card; the title alone when there is no app or it only repeats the title. */
    static String cardLabel(String title, String app) {
        String t = title == null ? "" : title;
        if (app == null || app.isEmpty() || app.equals(t)) return t;
        return t.isEmpty() ? app : t + ", " + app;
    }

    /** The system's high text contrast switch (Settings > Accessibility). */
    static boolean highContrast(Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), "high_text_contrast_enabled", 0) == 1;
    }

    /** Swaps a card's thin focus ring for a thick one while high text contrast is on. */
    static void strengthenFocus(View card) {
        if (!highContrast(card.getContext()) || card.getForeground() instanceof Ring) return;
        card.setForeground(new Ring(card.getResources()));
    }

    /** An 8dp ring nested in the card's corners, as card_focus.xml: the stroke is centred on its path. */
    private static final class Ring extends StateListDrawable {
        Ring(Resources res) {
            int stroke = Math.round(8 * res.getDisplayMetrics().density);
            GradientDrawable ring = new GradientDrawable();
            ring.setStroke(stroke, res.getColor(R.color.focus_ring, null));
            ring.setCornerRadius(res.getDimension(R.dimen.radius_medium) - stroke / 2f);
            addState(new int[]{android.R.attr.state_focused}, ring);
            addState(new int[0], new GradientDrawable());
        }
    }
}
