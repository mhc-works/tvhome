package com.mhc_works.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.List;

/**
 * The Schnelleinstellungen: a rounded dark side panel on the right, opened by the gear on Home and by the
 * remote's Settings button (HomeKeyService), over Home or whatever app is playing. Translucent and in a task of
 * its own, so what is behind keeps running and Back returns to it, focus on the gear again. The tiles come
 * from the pure Schnelleinstellungen model; this class renders them and opens their targets.
 */
public final class QuickSettingsActivity extends Activity {
    private static final int COLUMNS = 2;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_quick_settings);
        findViewById(R.id.scrim).setOnClickListener(v -> finish());

        Date now = new Date();
        ((TextView) findViewById(R.id.time)).setText(DateFormat.getTimeFormat(this).format(now));
        ((TextView) findViewById(R.id.date)).setText(DateUtils.formatDateTime(this, now.getTime(),
                DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_ALL));

        Schnelleinstellungen.Panel panel = Schnelleinstellungen.build(
                new Schnelleinstellungen.State(googleHomeLaunch() != null, vpnConnected(),
                        Config.load(this).get(ConfigKeys.VPN_APP)));

        View gear = findViewById(R.id.all_settings);
        gear.setOnClickListener(v -> open(panel.allSettings));
        // The account picker of the TV's settings (Google accounts), as the stock panel has it.
        findViewById(R.id.account).setOnClickListener(
                v -> open(Schnelleinstellungen.Target.page("android.settings.SYNC_SETTINGS")));

        LinearLayout tiles = findViewById(R.id.tiles);
        LayoutInflater inflater = getLayoutInflater();
        float d = getResources().getDisplayMetrics().density;
        LinearLayout line = null;
        for (int i = 0; i < panel.tiles.size(); i++) {
            if (i % COLUMNS == 0) {
                line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.topMargin = Math.round(10 * d);
                tiles.addView(line, lp);
            }
            tile(inflater, line, panel.tiles.get(i), i % COLUMNS > 0, d);
        }
        // An odd last tile leaves its half empty, so the tiles above keep their width.
        if (panel.tiles.size() % COLUMNS != 0 && line != null) {
            View spacer = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
            lp.setMarginStart(Math.round(10 * d));
            line.addView(spacer, lp);
        }
        if (panel.vpnEntry != null) {
            LinearLayout slot = findViewById(R.id.vpn_slot);
            View entry = inflater.inflate(R.layout.item_quick_notification, slot, false);
            bind(entry, panel.vpnEntry);
            ((TextView) entry.findViewById(R.id.hint)).setText(R.string.quick_vpn_hint);
            slot.addView(entry);
        }
        SidePanel.slideIn(findViewById(R.id.panel), false);
        gear.requestFocus();
    }

    private View tile(LayoutInflater inflater, LinearLayout line, Schnelleinstellungen.Tile tile, boolean gap, float d) {
        View view = inflater.inflate(R.layout.item_quick_tile, line, false);
        if (gap) ((LinearLayout.LayoutParams) view.getLayoutParams()).setMarginStart(Math.round(10 * d));
        bind(view, tile);
        line.addView(view);
        return view;
    }

    private void bind(View view, Schnelleinstellungen.Tile tile) {
        ((ImageView) view.findViewById(R.id.icon)).setImageResource(icon(tile.id));
        ((TextView) view.findViewById(R.id.title)).setText(title(tile.id));
        view.setOnClickListener(v -> open(tile.target));
    }

    private static int icon(Schnelleinstellungen.Id id) {
        switch (id) {
            case SOURCES: return R.drawable.ic_input;
            case WIFI: return R.drawable.ic_wifi;
            case PICTURE: return R.drawable.ic_picture;
            case SOUND: return R.drawable.ic_sound;
            case GOOGLE_HOME: return R.drawable.ic_google_home;
            case SLEEP_TIMER: return R.drawable.ic_timer;
            case ACCESSIBILITY: return R.drawable.ic_accessibility;
            case VPN: return R.drawable.ic_vpn_key;
            default: return R.drawable.ic_home_settings;
        }
    }

    private static int title(Schnelleinstellungen.Id id) {
        switch (id) {
            case SOURCES: return R.string.quick_sources;
            case WIFI: return R.string.wifi;
            case PICTURE: return R.string.quick_picture;
            case SOUND: return R.string.quick_sound;
            case GOOGLE_HOME: return R.string.quick_google_home;
            case SLEEP_TIMER: return R.string.quick_sleep_timer;
            case ACCESSIBILITY: return R.string.quick_accessibility;
            case VPN: return R.string.quick_vpn;
            default: return R.string.launcher_settings;
        }
    }

    private void open(Schnelleinstellungen.Target target) {
        // Every way to the accessibility page goes through the consent; Back on it leaves the panel open.
        if (target.kind == Schnelleinstellungen.Target.Kind.KEY_CONSENT
                && firstResolvable(target.actions.subList(0, 1)) != null) {
            KeyConsent.open(this, this::start, false);
            return;
        }
        start(intentFor(target));
    }

    private void start(Intent intent) {
        try {
            if (intent == null) throw new ActivityNotFoundException();
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    private Intent intentFor(Schnelleinstellungen.Target target) {
        switch (target.kind) {
            case LAUNCHER_SETTINGS:
                // Through Home, so it rebuilds with the new choices when Launcher settings closes.
                return new Intent(this, MainActivity.class).setAction(MainActivity.ACTION_LAUNCHER_SETTINGS);
            case APP:
                Intent app = AppEntries.launch(getPackageManager(), target.pkg);
                // Not installed: the app's own fallback pages, if it has any.
                return app != null ? app : firstResolvable(target.actions);
            case SOURCES:
                Intent system = firstResolvable(target.actions);
                // No source picker of its own: Home's Inputs menu.
                return system != null && !isUs(system) ? system
                        : new Intent(this, MainActivity.class).setAction(MainActivity.ACTION_VIEW_INPUTS);
            default:
                return firstResolvable(target.actions);
        }
    }

    private boolean isUs(Intent intent) {
        ResolveInfo info = getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        return info != null && getPackageName().equals(info.activityInfo.packageName);
    }

    /** The first action some real activity answers; Fire OS' CTS stub and Android TV's framework stub open nothing. */
    private Intent firstResolvable(List<String> actions) {
        PackageManager pm = getPackageManager();
        for (String action : actions) {
            Intent intent = new Intent(action);
            ResolveInfo info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (info == null) continue;
            if (SystemSettings.isStub(info)) continue;
            return intent;
        }
        return null;
    }

    private Intent googleHomeLaunch() {
        return getPackageManager().getLaunchIntentForPackage(Schnelleinstellungen.GOOGLE_HOME_PACKAGE);
    }

    private boolean vpnConnected() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        try {
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (SecurityException e) {
            // No network state access: no entry.
        }
        return false;
    }

    /** Settings pressed again while the panel is up. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        finish();
    }

    /** Anything else taking the screen (Home, an app, a screensaver) closes the panel. */
    @Override
    protected void onPause() {
        super.onPause();
        finish();
        overridePendingTransition(0, 0);
    }
}
