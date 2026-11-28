package com.mhc_works.tvhome;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The Google TV look for menus. A full-height panel along the right edge with a title on top and
 * tall rows, in place of the glass dropdown hanging under a header pill. Shared by Home's popups and the remote's
 * quick settings (QuickSettingsActivity).
 */
final class SidePanel {
    static final int WIDTH_DP = 380;
    private static final int ROW_HEIGHT_DP = 56;

    private SidePanel() { }

    /** Turns a popup_inputs-style panel (a LinearLayout holding @id/rows) into a side panel with this title. */
    static void style(LinearLayout panel, CharSequence title) {
        Context ctx = panel.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        panel.setBackgroundResource(R.drawable.side_panel);
        panel.setElevation(0f);
        panel.setPadding((int) (20 * d), (int) (48 * d), (int) (20 * d), (int) (24 * d));
        if (title != null) {
            TextView heading = new TextView(ctx);
            heading.setText(title);
            heading.setTextColor(ctx.getColor(R.color.text_primary));
            TextScale.size(heading, R.dimen.text_size_headline);
            heading.setTypeface(android.graphics.Typeface.create(ctx.getString(R.string.font_medium),
                    android.graphics.Typeface.NORMAL));
            heading.setPadding((int) (12 * d), 0, 0, (int) (24 * d));
            panel.addView(heading, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        View rows = panel.findViewById(R.id.rows);
        if (rows instanceof LinearLayout) styleRows((LinearLayout) rows, d);
    }

    /** Taller rows with larger text and icons, as Google TV's settings lists. Rows without @id/title are left alone. */
    static void styleRows(LinearLayout rows, float d) {
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            TextView title = row.findViewById(R.id.title);
            if (title == null) continue;
            ViewGroup.LayoutParams lp = row.getLayoutParams();
            if (lp != null) {
                lp.height = (int) (ROW_HEIGHT_DP * d);
                row.setLayoutParams(lp);
            }
            row.setPadding((int) (16 * d), 0, (int) (16 * d), 0);
            TextScale.size(title, R.dimen.text_size_title);
            ImageView icon = row.findViewById(R.id.icon);
            if (icon != null) {
                ViewGroup.LayoutParams ip = icon.getLayoutParams();
                ip.width = ip.height = (int) (24 * d);
                icon.setLayoutParams(ip);
            }
            TextView status = row.findViewById(R.id.status);
            if (status != null) TextScale.size(status, R.dimen.text_size_caption);
        }
    }

    /** Slides the panel in from the right edge. */
    static void slideIn(View panel, boolean reducedMotion) {
        float d = panel.getResources().getDisplayMetrics().density;
        panel.setAlpha(0f);
        panel.setTranslationX(48 * d);
        panel.animate().alpha(1f).translationX(0f).setDuration(reducedMotion ? Motion.REDUCED_MS : 240)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
    }

    static int gravity() {
        return Gravity.TOP | Gravity.END;
    }
}
