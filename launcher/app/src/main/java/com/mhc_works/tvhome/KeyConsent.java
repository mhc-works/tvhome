package com.mhc_works.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.function.Consumer;

/**
 * The consent before the key services: the one way from the launcher to the TV's accessibility page. It names what
 * the services read (the remote's presses, and the Live TV banner when the device profile turns that on, ADR 0006)
 * and opens the page only after "Agree". "Decline" ends the start check's hint for the key services until they are
 * on (as "Nicht mehr fragen" does); a press on the Permissions row or the Quick settings tile is the viewer asking
 * again and shows the consent. From the start check's banner hint, where the reading service is on already and only
 * the banner question is open, "Agree" only stores the answer; every other way opens the page after "Agree".
 * Google Play asks this of an app that is not an accessibility tool (ADR 0008).
 */
final class KeyConsent {
    /**
     * What the viewer agreed to, kept with the start check's state, which no profile, theme or backup writes: key
     * presses, and the banner too. {@link InputKeyService} listens for the banner's answer.
     */
    private static final String AGREED_KEYS = "consent_keys";
    static final String AGREED_BANNER = "consent_banner";

    private KeyConsent() { }

    /** Whether the consent comes before the page: never agreed, or agreed before the profile read the banner. */
    static boolean needed(boolean agreedKeys, boolean agreedBanner, boolean bannerRead) {
        return !agreedKeys || (bannerRead && !agreedBanner);
    }

    /** Whether the key service reads the Live TV banner: the profile asks for it and the viewer agreed to it. */
    static boolean mayReadBanner(boolean profileReads, boolean agreedBanner) {
        return profileReads && agreedBanner;
    }

    /** The viewer agreed to a consent that named the banner. */
    static boolean agreedBanner(Context ctx) {
        return ctx.getSharedPreferences(MainActivity.STATE_NAME, Context.MODE_PRIVATE)
                .getBoolean(AGREED_BANNER, false);
    }

    /** Whether a consent from this hint only stores the answer: the banner's, whose reading service is on already. */
    static boolean answerOnly(Zugriffshinweis.Access from) {
        return from == Zugriffshinweis.Access.BANNER;
    }

    /**
     * Opens the accessibility page through {@code open}, after the consent when {@link #needed} says so.
     *
     * @param answerOnly store the answer and open nothing ({@link #answerOnly})
     */
    static void open(Activity activity, Consumer<Intent> open, boolean answerOnly) {
        Config cfg = Config.load(activity);
        boolean banner =
                LiveTvBanner.ids(cfg.get(ConfigKeys.LIVE_TV_BANNER), cfg.get(ConfigKeys.LIVE_TV_PACKAGE)) != null;
        SharedPreferences state = activity.getSharedPreferences(MainActivity.STATE_NAME, Activity.MODE_PRIVATE);
        if (!needed(state.getBoolean(AGREED_KEYS, false), agreedBanner(activity), banner)) {
            if (!answerOnly) open.accept(Grants.accessibilityIntent());
            return;
        }
        String text = activity.getString(R.string.key_consent_keys);
        if (banner) text += "\n\n" + activity.getString(R.string.key_consent_banner);
        text += "\n\n" + activity.getString(answerOnly ? R.string.key_consent_end_on : R.string.key_consent_end);
        // Back or a press beside the dialog is neither: no page opens and nothing is remembered.
        ask(activity, answerOnly ? R.string.settings_key_service : R.string.key_consent_title, text, () -> {
            state.edit().putBoolean(AGREED_KEYS, true).putBoolean(AGREED_BANNER, banner).apply();
            if (!answerOnly) open.accept(Grants.accessibilityIntent());
        }, () -> {
            MainActivity.dismissHint(activity, Zugriffshinweis.Access.KEY_SERVICES);
            if (banner) MainActivity.dismissHint(activity, Zugriffshinweis.Access.BANNER);
        });
    }

    /** The consent's shape, shared with {@link OnlineConsent}: the text, then Agree (focused first) and Decline. */
    static AlertDialog ask(Activity activity, int title, String text, Runnable agree, Runnable decline) {
        AlertDialog shown = new AlertDialog.Builder(activity, R.style.SettingsDialog)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton(R.string.key_consent_agree, (d, w) -> agree.run())
                .setNegativeButton(R.string.key_consent_decline, (d, w) -> decline.run())
                .show();
        shown.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
        return shown;
    }
}
