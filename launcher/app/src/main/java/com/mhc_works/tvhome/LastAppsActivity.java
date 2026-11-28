package com.mhc_works.tvhome;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Last apps: a row of cards at the bottom, the app in front first, over whatever is on screen; OK switches to the
 * card's app. Translucent and in a task of its own like the quick settings, so Back returns to what is behind.
 */
public final class LastAppsActivity extends Activity {
    static final String EXTRA_APPS = "apps";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String[] apps = getIntent().getStringArrayExtra(EXTRA_APPS);
        if (apps == null || apps.length == 0) {
            finish();
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setOnClickListener(v -> finish());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Math.round(32 * d), Math.round(24 * d), Math.round(32 * d), Math.round(24 * d));
        PackageManager pm = getPackageManager();
        View first = null;
        for (String pkg : apps) {
            View card = card(pm, pkg, d);
            if (first == null) first = card;
            row.addView(card);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setBackgroundResource(R.drawable.quick_panel_bg);
        scroll.addView(row);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.setMargins(Math.round(16 * d), 0, Math.round(16 * d), Math.round(16 * d));
        scrim.addView(scroll, lp);
        setContentView(scrim);
        first.requestFocus();
    }

    private View card(PackageManager pm, String pkg, float d) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackgroundResource(R.drawable.quick_tile_bg);
        card.setFocusable(true);
        card.setClickable(true);
        int pad = Math.round(12 * d);
        card.setPadding(pad, pad, pad, pad);

        ImageView image = new ImageView(this);
        Drawable banner = null;
        try {
            banner = pm.getApplicationBanner(pkg);
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        boolean wide = banner != null;
        image.setImageDrawable(wide ? banner : appIcon(pm, pkg));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(image, new LinearLayout.LayoutParams(Math.round((wide ? 160 : 72) * d), Math.round(90 * d)));

        TextView name = new TextView(this);
        name.setText(label(pm, pkg));
        // As pill_text: dark on the focused card, white otherwise.
        name.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{getColor(R.color.text_on_focus), getColor(R.color.text_primary)}));
        TextScale.size(name, R.dimen.text_size_body);
        name.setSingleLine(true);
        name.setGravity(Gravity.CENTER);
        name.setDuplicateParentStateEnabled(true);
        card.addView(name, new LinearLayout.LayoutParams(Math.round(160 * d), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(getResources().getDimensionPixelSize(R.dimen.space_s));
        card.setLayoutParams(lp);
        card.setOnClickListener(v -> {
            LastAppsAction.switchTo(this, pkg);
            finish();
        });
        return card;
    }

    private static Drawable appIcon(PackageManager pm, String pkg) {
        try {
            return pm.getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private static CharSequence label(PackageManager pm, String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    /** Anything else taking the screen (Home, an app, a screensaver) closes the panel. */
    @Override
    protected void onPause() {
        super.onPause();
        finish();
        overridePendingTransition(0, 0);
    }
}
