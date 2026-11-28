package com.mhc_works.tvhome;

import android.content.Context;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** The data behind the Home strips. */
final class HomeData {
    static final int ROW_LIMIT = 10;

    private HomeData() { }

    static final class Rows {
        final List<String> recent;
        final List<WatchItem> watching;
        /** Empfehlungen, already selected; empty while the row is off. */
        final List<Recommendations.Program> recommended;

        Rows(List<String> recent, List<WatchItem> watching,
             List<Recommendations.Program> recommended) {
            this.recent = recent;
            this.watching = watching;
            this.recommended = recommended;
        }
    }

    /** Blocking: usage stats, the Watch Next rows, and the preview programs. Call off the main thread. */
    static Rows load(Context ctx, Config cfg) {
        // Twice the chosen Continue watching length, so hiding a few items still leaves a full Continue watching strip.
        List<WatchItem> watching = WatchHistory.items(ctx, 2 * WatchHistory.count(ctx));
        List<Recommendations.Program> recommended = cfg.rowShown(HomeRows.RECOMMENDATIONS)
                ? Recommendations.items(ctx, watching, hiddenRecommendations(HiddenItems.keys(ctx)))
                : Collections.<Recommendations.Program>emptyList();
        return new Rows(PopularApps.recent(ctx), watching, recommended);
    }

    /** Ausgeblendet Empfehlungen and Apps, left out before the row is filled so they take no slot. */
    static Predicate<Recommendations.Program> hiddenRecommendations(Set<String> hidden) {
        return p -> HiddenItems.recommendedHidden(hidden, p.pkg, p.contentId, p.title);
    }
}
