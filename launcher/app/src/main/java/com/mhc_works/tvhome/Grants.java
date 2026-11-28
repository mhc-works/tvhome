package com.mhc_works.tvhome;

import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;

import com.mhc_works.tvhome.Zugriffshinweis.Access;

import java.util.EnumSet;
import java.util.Set;

/**
 * Reads whether the Home choice, usage access, the watch listener, the key services, the channel list and the banner
 * consent are given, and names the TV's Settings screens. The Permissions page and the start check on Home
 * ({@link Zugriffshinweis}) both read them here.
 */
final class Grants {
    static final String ACCESSIBILITY = "enabled_accessibility_services";
    static final String LISTENERS = "enabled_notification_listeners";

    private Grants() { }

    static Intent usageIntent() {
        return new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
    }

    static Intent listenerIntent() {
        return new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
    }

    static Intent accessibilityIntent() {
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }

    static Intent homeIntent() {
        return new Intent(Settings.ACTION_HOME_SETTINGS);
    }

    /** The accesses this TV has given the launcher now. */
    static Set<Access> granted(Context app) {
        Set<Access> out = EnumSet.noneOf(Access.class);
        if (homeChosen(app)) out.add(Access.HOME_CHOICE);
        if (keysGranted(app)) out.add(Access.KEY_SERVICES);
        if (listenerGranted(app)) out.add(Access.NOTIFICATIONS);
        if (usageGranted(app)) out.add(Access.USAGE);
        if (!WatchNext.missingPermission(app)) out.add(Access.CHANNELS);
        if (KeyConsent.agreedBanner(app)) out.add(Access.BANNER);
        return out;
    }

    /** The accesses this TV has a settings page for; the channel list is asked in a dialog and needs none. */
    static Set<Access> pages(Context app) {
        Set<Access> out = EnumSet.noneOf(Access.class);
        if (resolves(app, homeIntent())) out.add(Access.HOME_CHOICE);
        if (resolves(app, accessibilityIntent())) out.add(Access.KEY_SERVICES);
        if (resolves(app, listenerIntent())) out.add(Access.NOTIFICATIONS);
        if (resolves(app, usageIntent())) out.add(Access.USAGE);
        return out;
    }

    /** The settings page for an access; null for the channel list, which has a dialog instead, and for the key
     *  services, whose page only {@link KeyConsent} opens. */
    static Intent page(Access access) {
        switch (access) {
            case HOME_CHOICE: return homeIntent();
            case NOTIFICATIONS: return listenerIntent();
            case USAGE: return usageIntent();
            default: return null;
        }
    }

    /** Whether the Home key's default activity is this launcher's. */
    static boolean homeChosen(Context app) {
        ResolveInfo home = app.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return home != null && home.activityInfo != null && app.getPackageName().equals(home.activityInfo.packageName);
    }

    /** Both key services are on, as the remote's buttons need them. */
    static boolean keysGranted(Context app) {
        return serviceEnabled(app, InputKeyService.class) && serviceEnabled(app, HomeKeyService.class);
    }

    /** True when a real activity answers: a TV's placeholder (SystemSettings.isStub) only shows "no app for this". */
    static boolean resolves(Context ctx, Intent intent) {
        ResolveInfo answer = ctx.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        return answer != null && !SystemSettings.isStub(answer);
    }

    @SuppressWarnings("deprecation")
    static boolean usageGranted(Context app) {
        AppOpsManager ops = (AppOpsManager) app.getSystemService(Context.APP_OPS_SERVICE);
        int uid = Process.myUid();
        int mode = Build.VERSION.SDK_INT >= 29
                ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, app.getPackageName())
                : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, app.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    static boolean listenerGranted(Context app) {
        return listenerEnabled(Settings.Secure.getString(app.getContentResolver(), LISTENERS),
                listenerComponent(app));
    }

    static boolean serviceEnabled(Context app, Class<?> service) {
        return componentListed(Settings.Secure.getString(app.getContentResolver(), ACCESSIBILITY),
                app.getPackageName(), service.getName());
    }

    private static String listenerComponent(Context app) {
        return new ComponentName(app, WatchListener.class).flattenToString();
    }

    /** Whether the colon separated enabled_notification_listeners value lists this component. */
    static boolean listenerEnabled(String setting, String component) {
        if (setting == null) return false;
        for (String entry : setting.split(":")) {
            if (entry.equals(component)) return true;
        }
        return false;
    }

    /** Like {@link #listenerEnabled}, also accepting the short "pkg/.Class" form adb users type. */
    static boolean componentListed(String setting, String pkg, String cls) {
        if (setting == null) return false;
        String shortName = cls.startsWith(pkg + ".") ? "." + cls.substring(pkg.length() + 1) : null;
        for (String entry : setting.split(":")) {
            if (entry.equals(pkg + "/" + cls) || (shortName != null && entry.equals(pkg + "/" + shortName))) {
                return true;
            }
        }
        return false;
    }
}
