package com.mhc_works.tvhome;

import android.util.TypedValue;
import android.widget.TextView;

/** Text sizes from the design scale (values/design_scale.xml) for views built in code. */
final class TextScale {
    private TextScale() { }

    /** Sets a text size from a {@code text_size_*} step. */
    static void size(TextView view, int dimen) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, view.getResources().getDimension(dimen));
    }
}
