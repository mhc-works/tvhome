package com.mhc_works.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Online-Zustimmung: before anything leaves the TV, the viewer agrees to what is sent to which host. Until "Agree",
 * {@link Artwork}, {@link Scores} and {@link ImageCache} open no connection, whatever the default, a theme or a
 * profile says; card pictures already on disk may still be shown. The answer lives in Home's state
 * ({@link MainActivity#STATE_NAME}), which no profile, theme or backup writes (ADR 0010).
 */
final class OnlineConsent {
    /** Absent until answered; then true for "Agree", false for "Decline". */
    private static final String AGREED = "consent_online";
    /** The switches that send, as Launcher settings writes them in {@link UserSettings}. */
    private static final String[] SWITCHES = {"senderlogo", "online_artwork", Scores.SWITCH};

    private OnlineConsent() { }

    /** Whether a request may leave the TV: the viewer agreed and the feature's own switch is on. */
    static boolean maySend(boolean agreed, boolean switchOn) {
        return agreed && switchOn;
    }

    /** {@link #maySend} for a feature's switch, with the viewer's answer read from Home's state. Blocking. */
    static boolean maySend(Context ctx, boolean switchOn) {
        return ctx != null && maySend(agreed(ctx), switchOn);
    }

    /**
     * "Decline" stores every switch that sends as off, the viewer's own setting: Launcher settings shows them off, and
     * a later "Agree" unlocks only the switch the viewer turned on since, not a default that stayed on.
     */
    static void declined(JSONObject config) throws JSONException {
        for (String key : SWITCHES) config.put(key, false);
    }

    /** The viewer said "Agree". Blocking on the first read of Home's state. */
    static boolean agreed(Context ctx) {
        return state(ctx).getBoolean(AGREED, false);
    }

    /** The viewer answered, either way: Home's first start asks only before that. */
    static boolean answered(Context ctx) {
        return state(ctx).contains(AGREED);
    }

    /**
     * Shows the consent and keeps the answer; runs {@code agreed} after "Agree". Back answers nothing. "Decline" turns
     * every switch that sends off ({@link #declined}) and stays until the viewer turns on a switch that sends, or
     * enters a key, in Launcher settings, which asks again.
     */
    static AlertDialog ask(Activity activity, Runnable agreed) {
        SharedPreferences state = state(activity);
        return KeyConsent.ask(activity, R.string.online_consent_title, activity.getString(R.string.online_consent_text),
                () -> {
                    state.edit().putBoolean(AGREED, true).apply();
                    agreed.run();
                }, () -> {
                    state.edit().putBoolean(AGREED, false).apply();
                    UserSettings.edit(activity, root -> declined(root.getJSONObject(UserSettings.CONFIG)));
                });
    }

    private static SharedPreferences state(Context ctx) {
        return ctx.getSharedPreferences(MainActivity.STATE_NAME, Context.MODE_PRIVATE);
    }
}
