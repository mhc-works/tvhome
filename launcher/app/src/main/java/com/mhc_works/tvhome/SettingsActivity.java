package com.mhc_works.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The launcher's own Settings pages, one per section (Home screen, Apps, TV, remote buttons, appearance,
 * permissions, backup and reset). Every choice goes to {@link UserSettings}; the result is RESULT_OK once anything changed, so Home
 * rebuilds. Steps inside a page (capture a button, pick an app) are screens on a back stack: Back goes up one.
 */
public final class SettingsActivity extends Activity {
    static final String EXTRA_PAGE = "page";
    /** The activity-alias the key services name as their settings activity (AndroidManifest.xml, activity-alias
     *  .RemoteButtonsSettings); it opens Remote buttons. */
    static final String REMOTE_ALIAS = ".RemoteButtonsSettings";
    /** The list of pages, with a preview of the focused one; what Launcher settings opens on. */
    static final String HUB = "hub";
    static final String REMOTE = "remote", HOME = "home", APPS = "apps", TV = "tv",
            APPEARANCE = "appearance", PERMISSIONS = "permissions", BACKUP = "backup";
    /** Section ids and titles, in the order Launcher settings lists them: the Home's own order first. */
    static final String[] PAGES = {HOME, APPS, TV, REMOTE, APPEARANCE, PERMISSIONS, BACKUP};
    static final int[] PAGE_TITLES = {R.string.settings_home, R.string.settings_apps, R.string.settings_tv,
            R.string.settings_remote, R.string.settings_appearance,
            R.string.settings_advanced, R.string.settings_backup_reset};

    private static final int[] PAGE_ICONS = {R.drawable.ic_home_settings, R.drawable.ic_apps, R.drawable.ic_livetv,
            R.drawable.ic_bluetooth, R.drawable.ic_picture, R.drawable.ic_lock,
            R.drawable.ic_settings};
    /** The row under the pages that opens the system's home picker. */
    static final int HOME_PICKER = R.string.home_settings;

    private static final int[] COLUMNS = {4, 5, 6, 7};
    /** Continue watching age limits in days; 0 is no limit. */
    private static final int[] WATCH_AGES = {7, 14, 30, 60, 90, 0};
    private static final int[] WATCH_AGE_NAMES = {R.string.settings_age_week, R.string.settings_age_2_weeks,
            R.string.settings_age_month, R.string.settings_age_2_months, R.string.settings_age_3_months,
            R.string.settings_age_none};
    private static final String CHECK = "✓";
    private static final int PERMISSION_REQUEST = 7;
    private static final int EXPORT_REQUEST = 8, IMPORT_REQUEST = 9;

    private TextView title, hint;
    private LinearLayout rows;
    private View hubPane, pageContent, rightPanel;
    private LinearLayout hubRows;
    /** Which way the next render moves: 1 into a page, -1 back out, 0 not at all. Drives the slide. */
    private int direction;
    /** A page is being drawn into the hub's preview: it is not interactive and starts nothing. */
    private boolean previewing;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Deque<Runnable> stack = new ArrayDeque<>();
    /** The focused row of each page on {@link #stack}, so Back lands on the row that opened the page above it. */
    private final Deque<Integer> focusStack = new ArrayDeque<>();
    /** Row to focus on the next render, set by Back; -1 for none. */
    private int restoreFocus = -1;
    private Runnable screen;
    private Runnable rendered;
    /** Runtime permissions already asked for on this page: their next press opens the app's page in Settings. */
    private final Set<String> tried = new HashSet<>();

    private final Runnable hub = this::hubPage;
    private final Runnable remote = this::remotePage;
    private final Runnable home = this::homePage;
    private final Runnable order = this::orderPage;
    private final Runnable appearance = this::appearancePage;
    private final Runnable apps = this::appsPage;
    private final Runnable tv = this::tvPage;
    private final Runnable permissions = this::permissionsPage;
    private final Runnable backup = this::backupPage;
    private final Runnable watchApps = () -> appChoicesPage(AppChoices.Row.WATCH);
    private final Runnable recommendedApps = () -> appChoicesPage(AppChoices.Row.RECOMMENDED);
    /** The Apps feeding each row, read off the main thread when its page opens; null until then. */
    private final Map<AppChoices.Row, List<String>> feeding = new java.util.EnumMap<>(AppChoices.Row.class);
    private final KeyCapture.Listener captured = (code, scan) -> handler.post(() -> replace(() -> {
        int button = KeyMappings.captured(code, scan, mappings());
        mappingPage(KeyMappings.canonical(button, settingsForms(Config.load(this))));
    }));


    static Intent intent(Context ctx, String page) {
        return new Intent(ctx, SettingsActivity.class).putExtra(EXTRA_PAGE, page);
    }

    /** Opens Launcher settings through Home, so Home rebuilds with the new choices when they close. */
    public static void open(Context ctx) {
        ctx.startActivity(new Intent(ctx, MainActivity.class).setAction(MainActivity.ACTION_LAUNCHER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_settings_page);
        title = findViewById(R.id.pageTitle);
        hint = findViewById(R.id.pageHint);
        rows = findViewById(R.id.pageRows);
        hubPane = findViewById(R.id.hubPane);
        pageContent = findViewById(R.id.pageContent);
        rightPanel = findViewById(R.id.rightPanel);
        hubRows = findViewById(R.id.hubRows);
        // The key services' "Settings" entry in the TV's accessibility page (the alias RemoteButtonsSettings).
        boolean fromService = getIntent().getComponent() != null
                && REMOTE_ALIAS.equals(getIntent().getComponent().getShortClassName());
        screen = fromService ? remote : page(getIntent().getStringExtra(EXTRA_PAGE));
    }

    private Runnable page(String id) {
        if (REMOTE.equals(id)) return remote;
        if (HOME.equals(id)) return home;
        if (APPEARANCE.equals(id)) return appearance;
        if (APPS.equals(id)) return apps;
        if (TV.equals(id)) return tv;
        if (PERMISSIONS.equals(id)) return permissions;
        if (BACKUP.equals(id)) return backup;
        return hub;
    }

    /** Also on return from the TV's Settings, so permission states are current. */
    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        KeyCapture.stop(captured);
    }

    @Override
    protected void onStop() {
        super.onStop();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (KeyCapture.offer(event)) return true;
        if (screen == order && pickedRow != null && orderKey(event)) return true;
        // Right opens the focused category, Left goes back from a page: as in the TV's own Einstellungen.
        int key = event.getKeyCode();
        boolean into = key == KeyEvent.KEYCODE_DPAD_RIGHT && screen == hub && getCurrentFocus() != null
                && getCurrentFocus().getParent() == hubRows;
        boolean out = key == KeyEvent.KEYCODE_DPAD_LEFT && screen != hub && !stack.isEmpty();
        if (into || out) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (into) getCurrentFocus().performClick();
                else onBackPressed();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (stack.isEmpty()) {
            super.onBackPressed();
            return;
        }
        screen = stack.pop();
        restoreFocus = focusStack.isEmpty() ? -1 : focusStack.pop();
        direction = -1;
        render();
    }

    private LinearLayout list() {
        return screen == hub ? hubRows : rows;
    }

    private int focusedRow() {
        View f = getCurrentFocus();
        LinearLayout list = list();
        for (int i = 0; f != null && i < list.getChildCount(); i++) if (list.getChildAt(i) == f) return i;
        return -1;
    }

    private void go(Runnable next) {
        stack.push(screen);
        focusStack.push(focusedRow());
        screen = next;
        direction = 1;
        render();
    }

    private void replace(Runnable next) {
        screen = next;
        render();
    }

    /** Back to a page further down the stack, or to it alone when it is not there. */
    private void backTo(Runnable target) {
        while (!stack.isEmpty() && screen != target) {
            screen = stack.pop();
            restoreFocus = focusStack.isEmpty() ? -1 : focusStack.pop();
        }
        screen = target;
        direction = -1;
        render();
    }

    /** Measured off the TV's own Einstellungen, which run at the system animator scale (0.6 on the TA5): content closes 99.5% of its way in 400 ms there, so 670 ms at scale 1. */
    private static final int MOVE_MS = 670, HUB_MS = 85, HUB_DELAY_MS = 110;
    /** The TV's slow-down: each frame closes about a fifth of the distance left, so the tail is long (e^-5.3 at the end). */
    private final android.view.animation.Interpolator settle =
            x -> (float) ((1 - Math.exp(-5.3 * x)) / (1 - Math.exp(-5.3)));
    /** The preview is the page moved this far right (128 dp to 632 dp, docs/settings-layout-spec.md) at 60% opacity. */
    private static final int PREVIEW_SHIFT_DP = 504;
    private static final float PREVIEW_ALPHA = 0.6f;
    private static final float HUB_ANCHOR_DP = 301f;
    private static final long HUB_SCROLL_MS = 250;

    private final List<android.animation.Animator> running = new ArrayList<>();

    private void anim(View v, android.util.Property<View, Float> property, float to, long delay, long duration,
            android.view.animation.Interpolator curve, Runnable end) {
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(v, property, to);
        a.setStartDelay(delay);
        a.setDuration(duration);
        if (curve != null) a.setInterpolator(curve);
        if (end != null) a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                end.run();
            }
        });
        running.add(a);
        a.start();
    }

    private void stopAnimations() {
        for (android.animation.Animator a : new ArrayList<>(running)) a.cancel();
        running.clear();
    }

    /** The page column as a page (in place, full strength) or as the hub's preview (moved right, dimmed, inert). */
    private void pose(boolean preview) {
        pageContent.setTranslationX(preview ? dp(PREVIEW_SHIFT_DP) : 0f);
        pageContent.setAlpha(preview ? PREVIEW_ALPHA : 1f);
        rightPanel.setBackgroundColor(getColor(preview ? R.color.settings_panel_hub : R.color.settings_panel_page));
    }

    /**
     * Like the TV's Einstellungen. Opening a page: the column moves from the preview's place to the page's, and the
     * list steps 32 dp left and is gone in 50 ms. Back: the reverse, and the list returns after a beat. The column is
     * the same views throughout, so no text changes size or wrapping on the way. Page to page only slides.
     */
    private void transition(boolean toHub, boolean hubWas) {
        int way = direction;
        direction = 0;
        stopAnimations();
        hubPane.setAlpha(1f);
        hubPane.setTranslationX(0f);
        hubPane.setVisibility(toHub ? View.VISIBLE : View.GONE);
        boolean animate = way != 0 && Config.load(this).get(ConfigKeys.ANIMATIONS);
        if (!animate || (toHub && hubWas)) {
            pose(toHub);
            return;
        }
        float step = dp(32);
        if (toHub) {
            pose(false);
            hubPane.setAlpha(0f);
            hubPane.setTranslationX(-step);
            anim(hubPane, View.ALPHA, 1f, HUB_DELAY_MS, HUB_MS, null, null);
            anim(hubPane, View.TRANSLATION_X, 0f, HUB_DELAY_MS, MOVE_MS, settle, null);
            anim(pageContent, View.TRANSLATION_X, dp(PREVIEW_SHIFT_DP), 0, MOVE_MS, settle, null);
            anim(pageContent, View.ALPHA, PREVIEW_ALPHA, 0, MOVE_MS / 3, null, null);
        } else if (hubWas) {
            pose(true);
            rightPanel.setBackgroundColor(getColor(R.color.settings_panel_page));
            hubPane.setVisibility(View.VISIBLE);
            anim(pageContent, View.TRANSLATION_X, 0f, 0, MOVE_MS, settle, null);
            anim(pageContent, View.ALPHA, 1f, 0, MOVE_MS / 3, null, null);
            anim(hubPane, View.TRANSLATION_X, -step, 0, HUB_MS, null, null);
            anim(hubPane, View.ALPHA, 0f, 0, HUB_MS, null, () -> {
                if (screen != hub) hubPane.setVisibility(View.GONE);
                hubPane.setAlpha(1f);
                hubPane.setTranslationX(0f);
            });
        } else {
            pose(false);
            pageContent.setTranslationX(way * dp(40));
            pageContent.setAlpha(0f);
            anim(pageContent, View.TRANSLATION_X, 0f, 0, MOVE_MS, settle, null);
            anim(pageContent, View.ALPHA, 1f, 0, MOVE_MS / 2, null, null);
        }
    }

    private void clearPage() {
        rows.removeAllViews();
        hint.setVisibility(View.GONE);
        title.setText("");
    }

    private void render() {
        if (screen == null || rows == null) return;
        int focus = restoreFocus;
        restoreFocus = -1;
        if (focus < 0 && screen == rendered) focus = focusedRow();
        rendered = screen;
        KeyCapture.stop(captured);
        boolean isHub = screen == hub;
        boolean hubWas = hubPane.getVisibility() == View.VISIBLE;
        // The hub's preview is inert; a page takes the focus.
        ((ViewGroup) pageContent).setDescendantFocusability(
                isHub ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS);
        // A page on its own keeps the hub out of focus's reach: removing the focused row would otherwise land on a
        // hub category, whose preview draws its entries into the page.
        if (isHub) hubPane.setVisibility(View.VISIBLE);
        if (isHub) hubPage();
        else {
            clearPage();
            screen.run();
            rows.setVisibility(rows.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        }
        // Same screen again: keep focus on the same place, or the nearest row after it.
        View target = null;
        LinearLayout list = list();
        for (int i = 0; i < list.getChildCount(); i++) {
            View v = list.getChildAt(i);
            if (!v.isFocusable()) continue;
            target = v;
            if (i >= focus) break;
        }
        if (target != null) target.requestFocus();
        transition(isHub, hubWas);
    }

    /** Home rebuilds on resume when Launcher settings' change count moved, however these pages were left. */
    private void markChanged() {
        setResult(RESULT_OK);
        SharedPreferences choices = choices();
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    private void changed(boolean saved) {
        if (saved) markChanged();
        else Toast.makeText(this, R.string.settings_not_saved, Toast.LENGTH_LONG).show();
        render();
    }

    // ---- hub -----------------------------------------------------------------------------------------------

    /** The pages as categories with an icon, and the home picker; the focused one previews its entries on the right. */
    private void hubPage() {
        if (hubRows.getChildCount() > 0) return;
        for (int i = 0; i < PAGES.length; i++) {
            String id = PAGES[i];
            category(PAGE_ICONS[i], PAGE_TITLES[i], () -> go(page(id)), () -> preview(page(id)));
        }
        category(R.drawable.ic_google_home, HOME_PICKER, () -> {
            Toast.makeText(this, R.string.home_settings_help, Toast.LENGTH_LONG).show();
            open(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS));
        }, () -> preview(() -> header(getString(HOME_PICKER), getString(R.string.home_settings_help))));
    }

    private void category(int icon, int titleRes, Runnable click, Runnable onFocus) {
        View v = getLayoutInflater().inflate(R.layout.item_category, hubRows, false);
        View iconView = v.findViewById(R.id.icon), text = v.findViewById(R.id.title);
        ((ImageView) iconView).setImageResource(icon);
        ((TextView) text).setText(titleRes);
        v.setOnClickListener(x -> click.run());
        v.setOnFocusChangeListener((x, has) -> {
            // Focused, the circle grows from 40 to 42 dp and the content steps left, as on the TV.
            iconView.setScaleX(has ? 1.05f : 1f);
            iconView.setScaleY(has ? 1.05f : 1f);
            iconView.setTranslationX(has ? -dp(6.5f) : 0f);
            text.setTranslationX(has ? -dp(5.5f) : 0f);
            if (has && screen == hub) {
                scrollHub(x);
                onFocus.run();
            }
        });
        hubRows.addView(v);
        // A FrameLayout would cut a wrap_content column at its own height, so the column is sized here: rows of 64 dp.
        hubRows.getLayoutParams().height = hubRows.getChildCount() * dp(64) + hubRows.getPaddingBottom();
    }

    /**
     * The focused category stays at the TV's anchor (top edge 301 dp) and the list scrolls beneath it, until the list's
     * ends stop it: the first rows keep their place, and so do the last, whose bottom edge rests at 505 dp.
     */
    private void scrollHub(View focused) {
        View box = findViewById(R.id.hubScroll);
        hubRows.post(() -> {
            int[] at = new int[2];
            box.getLocationInWindow(at);
            float max = Math.max(0f, hubRows.getHeight() - box.getHeight());
            float to = Math.min(max, Math.max(0f, focused.getTop() - (dp(HUB_ANCHOR_DP) - at[1])));
            hubRows.animate().cancel();
            if (hubRows.getHeight() == 0 || !focused.isShown()) hubRows.setTranslationY(-to);
            else hubRows.animate().translationY(-to).setDuration(HUB_SCROLL_MS).setInterpolator(settle).start();
        });
    }

    /** Draws a page into the page column, which the hub shows moved right and dimmed: only to look at. */
    private void preview(Runnable build) {
        previewing = true;
        try {
            clearPage();
            build.run();
        } finally {
            previewing = false;
        }
        for (int i = 0; i < rows.getChildCount(); i++) {
            View v = rows.getChildAt(i);
            v.setFocusable(false);
            v.setClickable(false);
        }
        stopAnimations();
        pose(true);
        if (!Config.load(this).get(ConfigKeys.ANIMATIONS)) return;
        pageContent.setAlpha(0f);
        anim(pageContent, View.ALPHA, PREVIEW_ALPHA, 0, HUB_MS * 2, null, null);
    }

    // ---- building blocks -----------------------------------------------------------------------------------

    /** A long compound title may wrap after its hyphen instead of in the middle of a word. */
    private static String breakable(String text) {
        return text.replace("-", "-\u200B");
    }

    private void header(int titleRes, int hintRes) {
        header(getString(titleRes), hintRes == 0 ? null : getString(hintRes));
    }

    private void header(String titleText, String hintText) {
        title.setText(breakable(titleText));
        if (hintText != null) {
            hint.setText(hintText);
            hint.setVisibility(View.VISIBLE);
        }
    }

    /** A row; with no click it is information only and is skipped by the D-pad. */
    private View row(CharSequence titleText, CharSequence summary, CharSequence value, Runnable click) {
        View v = getLayoutInflater().inflate(R.layout.item_setting, rows, false);
        ((TextView) v.findViewById(R.id.title)).setText(titleText);
        TextView s = v.findViewById(R.id.summary);
        if (summary != null && summary.length() > 0) {
            s.setText(summary);
            s.setVisibility(View.VISIBLE);
        }
        TextView val = v.findViewById(R.id.value);
        if (value != null && value.length() > 0) {
            val.setText(value);
            val.setVisibility(View.VISIBLE);
        }
        if (click == null) {
            v.setFocusable(false);
            v.setClickable(false);
        } else {
            v.setOnClickListener(x -> click.run());
            // Focused, the text steps 7.5 dp left (128 dp to 120.5 dp), as on the TV.
            View inner = v.findViewById(R.id.inner);
            v.setOnFocusChangeListener((x, has) -> inner.setTranslationX(has ? -dp(7.5f) : 0f));
        }
        rows.addView(v);
        return v;
    }

    /** Dialogs of these pages share one look. */
    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, R.style.SettingsDialog);
    }

    /** An on/off row: a switch at the end shows the state, the row toggles it. */
    private View switchRow(CharSequence titleText, CharSequence summary, boolean on, Runnable click) {
        View v = row(titleText, summary, (CharSequence) null, click);
        Switch toggle = v.findViewById(R.id.toggle);
        toggle.setChecked(on);
        toggle.setVisibility(View.VISIBLE);
        // A page is rebuilt on every change: the switches stand where they belong at once, with no slide or fade.
        toggle.jumpDrawablesToCurrentState();
        toggle.post(toggle::jumpDrawablesToCurrentState);
        return v;
    }

    /** A section label: sentence case in the body font, quiet beside the rows; body size, as 12sp read faint at 3 m. */
    private void label(int text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(UiFont.get(this, R.string.font_body));
        TextScale.size(t, R.dimen.text_size_body);
        t.setTextColor(getColor(R.color.settings_hub_label));
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        int pad = dp(28);
        int below = getResources().getDimensionPixelSize(R.dimen.space_s);
        int above = rows.getChildCount() == 0 ? below : getResources().getDimensionPixelSize(R.dimen.space_m);
        t.setPadding(pad, above, pad, below);
        rows.addView(t);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    /** Installed apps, A to Z; TV apps only when tvOnly, else also the phone apps the library lists. */
    private List<String> apps(boolean tvOnly) {
        PackageManager pm = getPackageManager();
        Set<String> pkgs = new LinkedHashSet<>();
        List<String> categories = new ArrayList<>();
        categories.add(Intent.CATEGORY_LEANBACK_LAUNCHER);
        if (!tvOnly) categories.add(Intent.CATEGORY_LAUNCHER);
        for (String category : categories) {
            for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                if (!ri.activityInfo.packageName.equals(getPackageName())) pkgs.add(ri.activityInfo.packageName);
            }
        }
        List<String> sorted = new ArrayList<>(pkgs);
        Map<String, String> labels = new LinkedHashMap<>();
        for (String pkg : sorted) labels.put(pkg, appLabel(pkg));
        Collator collator = Collator.getInstance();
        sorted.sort((a, b) -> collator.compare(labels.get(a), labels.get(b)));
        return sorted;
    }

    // ---- remote buttons ------------------------------------------------------------------------------------

    private List<KeyMappings.Mapping> mappings() {
        Config cfg = Config.load(this);
        return KeyMappings.withShipped(KeyMappings.from(cfg.get(ConfigKeys.APP_KEYS),
                cfg.get(ConfigKeys.INPUT_KEY_KEYCODES), settingsForms(cfg), cfg.get(ConfigKeys.SETTINGS_KEY_PANEL),
                KeyEvent::keyCodeFromString), shippedMappings());
    }

    private List<KeyMappings.Mapping> holds() {
        Config cfg = Config.load(this);
        return KeyMappings.holds(cfg.get(ConfigKeys.APP_KEYS), settingsForms(cfg), KeyEvent::keyCodeFromString);
    }

    /** The double press of the App button; the other buttons have none. */
    private List<KeyMappings.Mapping> doubles() {
        return KeyMappings.doubles(Config.load(this).get(ConfigKeys.APP_KEYS));
    }

    private List<KeyMappings.Mapping> shippedHolds() {
        return KeyMappings.holds(shippedEntries(), settingsForms(Config.load(this)), KeyEvent::keyCodeFromString);
    }

    private List<KeyMappings.Mapping> shippedDoubles() {
        return KeyMappings.doubles(shippedEntries());
    }

    private List<String> shippedEntries() {
        return Config.shipped(this, ConfigKeys.APP_KEYS);
    }

    /** Which press of a button an action page edits. */
    private enum Press { TAP, HOLD, DOUBLE }

    /** The buttons config.xml and the device profile ship, before the viewer chose any; with the Settings button. */
    private List<KeyMappings.Mapping> shippedMappings() {
        Config cfg = Config.load(this);
        return KeyMappings.from(shippedEntries(),
                Config.shipped(this, ConfigKeys.INPUT_KEY_KEYCODES), settingsForms(cfg),
                cfg.get(ConfigKeys.SETTINGS_KEY_PANEL),
                KeyEvent::keyCodeFromString);
    }

    private int[] settingsForms(Config cfg) {
        return KeyMappings.settingsForms(cfg.get(ConfigKeys.SETTINGS_KEY_SCANCODES),
                cfg.get(ConfigKeys.SETTINGS_KEY_KEYCODES));
    }

    private String keyLabel(int code) {
        if (code == KeyMappings.SETTINGS_BUTTON) return getString(R.string.settings_key_settings_button);
        if (KeyMappings.isAppButton(shippedMappings(), code)) return getString(R.string.settings_key_app_button);
        if (code == KeyMappings.NETFLIX_BUTTON) return getString(R.string.settings_key_netflix);
        if (code == KeyMappings.YOUTUBE_BUTTON) return getString(R.string.settings_key_youtube);
        if (code == KeyMappings.PRIME_BUTTON) return getString(R.string.settings_key_prime);
        return KeyMappings.label(KeyEvent.keyCodeToString(code), code);
    }

    private int actionLabel(KeyMappings.Action action) {
        switch (action) {
            case APP: return R.string.settings_action_app;
            case INPUTS: return R.string.settings_action_inputs;
            case INPUT: return R.string.settings_action_input;
            case QUICKSETTINGS: return R.string.settings_action_quick;
            case SETTINGS: return R.string.settings_action_tvsettings;
            case WIFI: return R.string.settings_action_wifi;
            case LAUNCHER: return R.string.launcher_settings;
            case BACK: return R.string.settings_action_back;
            case HOME: return R.string.settings_action_home;
            case RECENTS: return R.string.settings_action_recents;
            case LASTAPPS: return R.string.settings_action_lastapps;
            case PREVAPP: return R.string.settings_action_prevapp;
            case MUTE: return R.string.settings_action_mute;
            case SLEEP: return R.string.settings_action_standby;
            default: return R.string.settings_action_screensaver;
        }
    }

    private String describe(KeyMappings.Mapping m) {
        if (m == null) return getString(R.string.settings_key_not_set);
        switch (m.action) {
            case APP:
                if (RemoteKeys.APPS.equals(m.target)) return getString(R.string.settings_action_apps_tab);
                return getString(R.string.settings_action_app_named, appLabel(m.target));
            case INPUT: return getString(R.string.settings_action_input) + ": " + inputLabel(m.target);
            default: return getString(actionLabel(m.action));
        }
    }

    /** An input's name as the Inputs menu shows it; the raw id when the TV no longer has it. */
    private String inputLabel(String id) {
        for (TvInputs.Input input : TvInputs.list(this)) if (input.id.equals(id)) return shown(input);
        return id;
    }

    private static String shown(TvInputs.Input input) {
        String tidy = InputNames.tidy(input.label);
        return tidy == null ? input.label : tidy;
    }

    private boolean keyServiceOn() {
        return Grants.serviceEnabled(this, InputKeyService.class) || Grants.serviceEnabled(this, HomeKeyService.class);
    }

    private void remotePage() {
        header(R.string.settings_remote, R.string.settings_remote_hint);
        row(getString(R.string.settings_add_button), null, null, () -> go(this::capturePage));
        if (!keyServiceOn()) {
            row(getString(R.string.settings_key_service), getString(R.string.settings_key_service_off),
                    getString(R.string.off), () -> go(permissions));
        }
        List<KeyMappings.Mapping> shipped = shippedMappings();
        List<KeyMappings.Mapping> all = mappings();
        List<KeyMappings.Mapping> holds = holds();
        List<KeyMappings.Mapping> doubles = doubles();
        for (KeyMappings.Mapping m : KeyMappings.learned(all, shipped)) mappingRow(m, m.keyCode, holds, doubles);
        for (KeyMappings.Mapping m : KeyMappings.holdOnly(all, holds)) mappingRow(null, m.keyCode, holds, doubles);
        label(R.string.settings_shipped_buttons);
        for (KeyMappings.Mapping m : KeyMappings.shippedButtons(all, shipped)) mappingRow(m, m.keyCode, holds, doubles);
    }

    private void mappingRow(KeyMappings.Mapping m, int code, List<KeyMappings.Mapping> holds,
                            List<KeyMappings.Mapping> doubles) {
        KeyMappings.Mapping hold = KeyMappings.find(holds, code);
        KeyMappings.Mapping twice = KeyMappings.find(doubles, code);
        String text = describe(m);
        if (hold != null) text += " · " + getString(R.string.settings_hold_short, describe(hold));
        if (twice != null) text += " · " + getString(R.string.settings_double_short, describe(twice));
        row(keyLabel(code), text, null, () -> go(() -> mappingPage(code)));
    }

    private void capturePage() {
        header(R.string.settings_capture, R.string.settings_capture_hint);
        if (!keyServiceOn()) row(getString(R.string.settings_capture_no_service), null, null, null);
        KeyCapture.start(captured);
    }

    /** One page for every button: its action, and Reset. A button not set yet is saved when an action is chosen. */
    private void mappingPage(int code) {
        KeyMappings.Mapping m = KeyMappings.find(mappings(), code);
        header(keyLabel(code), null);
        row(getString(R.string.settings_action), null, describe(m), () -> go(() -> actionPage(code, Press.TAP)));
        KeyMappings.Mapping hold = KeyMappings.find(holds(), code);
        row(getString(R.string.settings_hold), getString(R.string.settings_hold_hint),
                hold == null ? getString(R.string.settings_key_free) : describe(hold),
                () -> go(() -> actionPage(code, Press.HOLD)));
        List<KeyMappings.Mapping> shipped = shippedMappings();
        boolean appButton = KeyMappings.isAppButton(shipped, code);
        if (appButton) {
            KeyMappings.Mapping twice = KeyMappings.find(doubles(), code);
            row(getString(R.string.settings_double), getString(R.string.settings_double_hint),
                    twice == null ? getString(R.string.settings_double_none) : describe(twice),
                    () -> go(() -> actionPage(code, Press.DOUBLE)));
        }
        KeyMappings.Reset reset = m == null ? KeyMappings.Reset.NONE : KeyMappings.reset(shipped, m, shippedHolds(),
                holds(), shippedDoubles(), doubles());
        switch (reset) {
            case REMOVE:
                row(getString(R.string.settings_key_reset), null, null,
                        () -> saveMappings(KeyMappings.remove(mappings(), code),
                                KeyMappings.remove(holds(), code), doubles()));
                break;
            case RESTORE:
                // The App button's long and double press go back to what config.xml ships with its tap.
                row(getString(R.string.settings_key_reset), null, null,
                        () -> saveMappings(KeyMappings.put(mappings(), KeyMappings.find(shipped, code)),
                                appButton ? KeyMappings.restored(holds(), shippedHolds(), code) : holds(),
                                appButton ? KeyMappings.restored(doubles(), shippedDoubles(), code) : doubles()));
                break;
            default:
                row(getString(R.string.settings_key_reset), null, null, null).setAlpha(0.4f);
                break;
        }
    }

    private void actionPage(int code, Press press) {
        header(keyLabel(code), getString(R.string.settings_action_hint));
        KeyMappings.Mapping current = current(code, press);
        KeyMappings.Action now = current == null ? null : current.action;
        boolean tabNow = current != null && now == KeyMappings.Action.APP && RemoteKeys.APPS.equals(current.target);
        if (press == Press.HOLD) {
            row(getString(R.string.settings_key_free), null, current == null ? CHECK : null,
                    () -> saveMappings(mappings(), KeyMappings.remove(holds(), code), doubles()));
        }
        if (press == Press.DOUBLE) {
            row(getString(R.string.settings_double_none), null, current == null ? CHECK : null,
                    () -> saveMappings(mappings(), holds(), KeyMappings.remove(doubles(), code)));
        }
        row(getString(R.string.settings_action_app) + " →",
                now == KeyMappings.Action.APP && !tabNow ? appLabel(current.target) : null,
                now == KeyMappings.Action.APP && !tabNow ? CHECK : null, () -> go(() -> appPickerPage(code, press)));
        row(getString(R.string.settings_action_input) + " →",
                now == KeyMappings.Action.INPUT ? inputLabel(current.target) : null,
                now == KeyMappings.Action.INPUT ? CHECK : null, () -> go(() -> inputPickerPage(code, press)));
        row(getString(R.string.settings_action_apps_tab), null, tabNow ? CHECK : null,
                () -> put(new KeyMappings.Mapping(code, KeyMappings.Action.APP, RemoteKeys.APPS), press));
        for (KeyMappings.Action a : new KeyMappings.Action[]{KeyMappings.Action.INPUTS,
                KeyMappings.Action.QUICKSETTINGS, KeyMappings.Action.SETTINGS, KeyMappings.Action.WIFI,
                KeyMappings.Action.LAUNCHER, KeyMappings.Action.BACK, KeyMappings.Action.HOME,
                KeyMappings.Action.RECENTS, KeyMappings.Action.LASTAPPS, KeyMappings.Action.PREVAPP,
                KeyMappings.Action.MUTE, KeyMappings.Action.SLEEP,
                KeyMappings.Action.SCREENSAVER}) {
            boolean missingHelper = a.needsHelper() && !keyServiceOn();
            row(getString(actionLabel(a)), missingHelper ? getString(R.string.settings_needs_helper) : null,
                    now == a ? CHECK : null, () -> put(new KeyMappings.Mapping(code, a, null), press));
        }
    }

    private void appPickerPage(int code, Press press) {
        header(keyLabel(code), getString(R.string.settings_pick_app));
        KeyMappings.Mapping current = current(code, press);
        for (String pkg : apps(false)) {
            boolean chosen = current != null && current.action == KeyMappings.Action.APP && pkg.equals(current.target);
            row(appLabel(pkg), null, chosen ? CHECK : null,
                    () -> put(new KeyMappings.Mapping(code, KeyMappings.Action.APP, pkg), press));
        }
    }

    private void inputPickerPage(int code, Press press) {
        header(keyLabel(code), getString(R.string.settings_pick_input));
        KeyMappings.Mapping current = current(code, press);
        List<TvInputs.Input> inputs = TvInputs.list(this);
        if (inputs.isEmpty()) row(getString(R.string.no_inputs), null, null, null);
        for (TvInputs.Input input : inputs) {
            boolean chosen = current != null && current.action == KeyMappings.Action.INPUT
                    && input.id.equals(current.target);
            row(shown(input), null, chosen ? CHECK : null,
                    () -> put(new KeyMappings.Mapping(code, KeyMappings.Action.INPUT, input.id), press));
        }
    }

    /** The tap, hold or double action of a button; null for none. */
    private KeyMappings.Mapping current(int code, Press press) {
        return KeyMappings.find(press == Press.HOLD ? holds() : press == Press.DOUBLE ? doubles() : mappings(), code);
    }

    private void put(KeyMappings.Mapping mapping, Press press) {
        switch (press) {
            case HOLD: saveMappings(mappings(), KeyMappings.put(holds(), mapping), doubles()); break;
            case DOUBLE: saveMappings(mappings(), holds(), KeyMappings.put(doubles(), mapping)); break;
            default: saveMappings(KeyMappings.put(mappings(), mapping), holds(), doubles());
        }
    }

    private void saveMappings(List<KeyMappings.Mapping> next, List<KeyMappings.Mapping> nextHolds,
                              List<KeyMappings.Mapping> nextDoubles) {
        Config cfg = Config.load(this);
        List<String> appKeys = KeyMappings.appKeys(next, nextHolds, settingsForms(cfg),
                cfg.get(ConfigKeys.SETTINGS_KEY_PANEL));
        appKeys.addAll(KeyMappings.holdKeys(nextHolds, settingsForms(cfg)));
        appKeys.addAll(KeyMappings.doubleKeys(nextDoubles));
        appKeys.addAll(KeyMappings.unlisted(cfg.get(ConfigKeys.APP_KEYS), KeyEvent::keyCodeFromString));
        int[] inputKeycodes = KeyMappings.keptInputKeycodes(cfg.get(ConfigKeys.INPUT_KEY_KEYCODES), next);
        boolean saved = UserSettings.edit(this, root -> {
            JSONObject c = root.getJSONObject(UserSettings.CONFIG);
            UserSettings.put(c, ConfigKeys.APP_KEYS, appKeys);
            UserSettings.put(c, ConfigKeys.INPUT_KEY_KEYCODES, inputKeycodes);
        });
        if (saved) markChanged();
        else Toast.makeText(this, R.string.settings_not_saved, Toast.LENGTH_LONG).show();
        backTo(remote);
    }

    // ---- home ----------------------------------------------------------------------------------------------

    private void homePage() {
        header(R.string.settings_home, R.string.settings_home_hint);
        HomeRows.State rowState = Config.load(this).homeRows;
        row(getString(R.string.settings_row_order), getString(R.string.settings_row_order_hint),
                null, () -> go(order));
        for (String id : rowState.order()) {
            rowSwitch(id, HomeRows.nameRes(id));
            if (HomeRows.CONTINUE_WATCHING.equals(id)) {
                row(getString(R.string.settings_watch_apps), getString(R.string.settings_row_apps_hint), null, () -> {
                    feeding.remove(AppChoices.Row.WATCH);
                    go(watchApps);
                });
                row(getString(R.string.settings_watch_max_age), getString(R.string.settings_watch_max_age_hint),
                        watchAgeLabel(WatchHistory.maxAgeDays(this)), () -> go(this::watchAgePage));
                row(getString(R.string.settings_watch_count), getString(R.string.settings_watch_count_hint),
                        String.valueOf(WatchHistory.count(this)), () -> go(this::watchCountPage));
            } else if (HomeRows.RECOMMENDATIONS.equals(id)) {
                row(getString(R.string.settings_recommended_apps), getString(R.string.settings_row_apps_hint), null,
                        () -> {
                            feeding.remove(AppChoices.Row.RECOMMENDED);
                            go(recommendedApps);
                        });
            } else if (HomeRows.RECENT_TV.equals(id)) {
                row(getString(R.string.settings_hidden_tv), null, String.valueOf(hiddenTv().size()),
                        () -> go(this::hiddenTvPage));
            }
        }
    }

    // ---- row order -----------------------------------------------------------------------------------------

    /** The order while a row is picked up: kept here until it is put down, then saved. Null otherwise. */
    private HomeRows.State ordering;
    /** The row picked up on the Reihenfolge page; null when none. */
    private String pickedRow;

    /** All rows in their order, the switched-off ones dimmed in their place; OK picks one up (HomeOrderPick). */
    private void orderPage() {
        header(R.string.settings_row_order, R.string.settings_row_order_hint);
        HomeRows.State state = currentOrder();
        for (String id : state.order()) {
            boolean held = id.equals(pickedRow);
            View v = row(getString(HomeRows.nameRes(id)), null,
                    held ? getString(R.string.settings_row_order_held) : null,
                    () -> orderPress(HomeOrderPick.Key.OK, id));
            v.setTag(id);
            v.setActivated(held);
            if (!state.isShown(id)) v.setAlpha(0.4f);
        }
        row(getString(R.string.settings_row_order_default), null, null, () -> {
            Config cfg = Config.load(this);
            changed(HomeRows.save(this, cfg.homeRows.resetOrder(cfg.homeRowsDefault)));
        });
    }

    /** The order on the Reihenfolge page: the one being edited, else the saved one. */
    private HomeRows.State currentOrder() {
        return ordering != null ? ordering : Config.load(this).homeRows;
    }

    /** Applies a key to the Reihenfolge page; false when the page leaves it to the list. */
    private boolean orderPress(HomeOrderPick.Key key, String focused) {
        HomeRows.State state = currentOrder();
        HomeOrderPick.Result r = HomeOrderPick.press(state, pickedRow, key, focused);
        if (!r.handled) return false;
        pickedRow = r.picked;
        ordering = r.picked == null ? null : r.state;
        if (r.save) {
            changed(HomeRows.save(this, r.state));
        } else {
            if (r.picked != null) restoreFocus = r.state.order().indexOf(r.picked);
            render();
        }
        return true;
    }

    private String focusedRowId() {
        View f = getCurrentFocus();
        return f == null || !(f.getTag() instanceof String) ? null : (String) f.getTag();
    }

    /** A row picked up takes Up, Down and Back; Left and Right do nothing until it is put down. */
    private boolean orderKey(KeyEvent event) {
        HomeOrderPick.Key key;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: key = HomeOrderPick.Key.UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: key = HomeOrderPick.Key.DOWN; break;
            case KeyEvent.KEYCODE_BACK: key = HomeOrderPick.Key.BACK; break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: return true;
            default: return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) orderPress(key, focusedRowId());
        return true;
    }

    /** A Home row on or off. */
    private void rowSwitch(String id, int name) {
        boolean shown = Config.load(this).rowShown(id);
        switchRow(getString(name), null, shown,
                () -> changed(HomeRows.save(this, Config.load(this).homeRows.toggle(id, !shown))));
    }

    private List<HiddenItems.Item> hiddenTv() {
        List<HiddenItems.Item> out = new ArrayList<>();
        // Hidden inputs saved before Home dropped input cards stay in the settings, without effect, and are not listed.
        String channelPrefix = RecentTv.key(RecentTv.CHANNEL, "");
        for (HiddenItems.Item item : HiddenItems.list(this)) if (item.key.startsWith(channelPrefix)) out.add(item);
        return out;
    }

    /** The channels Ausgeblendet in Zuletzt gesehen; OK brings one back. */
    private void hiddenTvPage() {
        header(R.string.settings_hidden_tv, 0);
        List<HiddenItems.Item> tv = hiddenTv();
        if (tv.isEmpty()) row(getString(R.string.settings_hidden_none), null, null, null);
        for (HiddenItems.Item item : tv) {
            row(item.label, getString(R.string.settings_unhide), null, () -> changed(HiddenItems.unhide(this, item.key)));
        }
    }

    private void appsPage() {
        header(R.string.settings_apps, 0);
        row(getString(R.string.columns_label), null, String.valueOf(Config.load(this).get(ConfigKeys.COLUMNS)),
                () -> go(this::columnsPage));
        label(R.string.settings_hidden_apps);
        boolean any = false;
        for (HiddenItems.Item item : HiddenItems.list(this)) {
            if (!item.key.startsWith(HiddenItems.APP)) continue;
            any = true;
            row(appLabel(item.key.substring(HiddenItems.APP.length())), getString(R.string.settings_unhide), null,
                    () -> changed(HiddenItems.unhide(this, item.key)));
        }
        if (!any) row(getString(R.string.settings_hidden_none), null, null, null);
    }

    private void columnsPage() {
        header(R.string.columns_label, 0);
        int current = Config.load(this).get(ConfigKeys.COLUMNS);
        for (int columns : COLUMNS) {
            row(String.valueOf(columns), null, columns == current ? CHECK : null, () -> {
                UserSettings.put(this, ConfigKeys.COLUMNS, columns);
                changed(true);
            });
        }
    }

    private void tvPage() {
        header(R.string.settings_tv, 0);
        Config cfg = Config.load(this);
        // Station logos come from raw.githubusercontent.com; the hint names the host (ADR 0002).
        boolean logos = OnlineConsent.maySend(this, cfg.get(ConfigKeys.SENDERLOGO));
        switchRow(getString(R.string.settings_senderlogo), getString(R.string.settings_senderlogo_hint),
                logos, () -> onlineChanged(UserSettings.put(this, ConfigKeys.SENDERLOGO, !logos), !logos));
        if (cfg.get(ConfigKeys.OPEN_ON_START_CHOICE)) {
            row(getString(R.string.open_on_start_label), null, openOnStartLabel(), () -> go(this::openOnStartPage));
        }
    }

    /** Off, then every app with a TV entry point by name. Saved at once; it is read on the next boot. */
    private void openOnStartPage() {
        header(R.string.open_on_start_label, 0);
        String current = Config.read(this, ConfigKeys.OPEN_ON_START);
        row(getString(R.string.off), null, current.isEmpty() ? CHECK : null, () -> {
            UserSettings.put(this, ConfigKeys.OPEN_ON_START, null);
            changed(true);
        });
        PackageManager pm = getPackageManager();
        Set<String> seen = new HashSet<>();
        List<String[]> found = new ArrayList<>();
        Intent leanback = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(leanback, 0)) {
            String pkg = r.activityInfo.packageName;
            if (!pkg.equals(getPackageName()) && seen.add(pkg)) found.add(new String[]{r.loadLabel(pm).toString(), pkg});
        }
        found.sort((x, y) -> x[0].compareToIgnoreCase(y[0]));
        for (String[] app : found) {
            row(app[0], null, app[1].equals(current) ? CHECK : null, () -> {
                OpenOnStart.skipThisBoot(this);
                UserSettings.put(this, ConfigKeys.OPEN_ON_START, app[1]);
                changed(true);
            });
        }
    }

    /** The picked app's name, its package when it is gone. */
    private String openOnStartLabel() {
        String pkg = Config.read(this, ConfigKeys.OPEN_ON_START);
        if (pkg.isEmpty()) return getString(R.string.off);
        return appLabel(pkg);
    }

    /**
     * A row's Apps with a checkmark each, A to Z: unchecking hides all of that App's titles in the row, as holding OK
     * does. Below, the titles hidden one by one in the row come back together.
     */
    private void appChoicesPage(AppChoices.Row row) {
        boolean watch = row == AppChoices.Row.WATCH;
        header(watch ? R.string.settings_watch_apps : R.string.settings_recommended_apps, R.string.settings_row_apps_hint);
        List<String> pkgs = feeding.get(row);
        if (pkgs == null) {
            row("\u2026", null, null, null);
            Context app = getApplicationContext();
            Runnable page = screen;
            new Thread(() -> {
                List<String> found = watch ? WatchHistory.feedingApps(app) : Recommendations.feedingApps(app);
                handler.post(() -> {
                    feeding.put(row, found);
                    if (screen == page) render();
                });
            }, "row-apps").start();
            return;
        }
        AppChoices.applyPresets(this);
        List<HiddenItems.Item> items = HiddenItems.list(this);
        List<AppChoices.Choice> choices = new ArrayList<>(
                AppChoices.choices(row, pkgs, HiddenItems.keys(items)));
        Map<String, String> labels = new LinkedHashMap<>();
        for (AppChoices.Choice c : choices) labels.put(c.pkg, appLabel(c.pkg));
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.SECONDARY);
        choices.sort((a, b) -> collator.compare(labels.get(a.pkg), labels.get(b.pkg)));
        if (choices.isEmpty()) row(getString(R.string.settings_row_apps_none), null, null, null);
        for (AppChoices.Choice c : choices) {
            String label = labels.get(c.pkg);
            row(label, null, c.checked ? CHECK : null,
                    () -> changed(AppChoices.check(this, row, c.pkg, label, !c.checked)));
        }
        int titles = AppChoices.hiddenTitles(items, row).size();
        row(getString(R.string.settings_hidden_titles), null, String.valueOf(titles),
                () -> go(() -> hiddenTitlesPage(row)));
    }

    /** The titles Ausgeblendet one by one in a row; OK brings one back. */
    private void hiddenTitlesPage(AppChoices.Row row) {
        header(R.string.settings_hidden_titles, 0);
        List<HiddenItems.Item> titles = AppChoices.hiddenTitles(HiddenItems.list(this), row);
        if (titles.isEmpty()) row(getString(R.string.settings_hidden_none), null, null, null);
        for (HiddenItems.Item item : titles) {
            row(item.label, getString(R.string.settings_unhide), null, () -> changed(HiddenItems.unhide(this, item.key)));
        }
    }

    private void watchCountPage() {
        header(R.string.settings_watch_count, R.string.settings_watch_count_hint);
        int current = WatchHistory.count(this);
        for (int count : WatchHistory.counts()) {
            row(String.valueOf(count), null, count == current ? CHECK : null,
                    () -> changed(UserSettings.put(this, ConfigKeys.WATCH_COUNT, count)));
        }
    }

    private void watchAgePage() {
        header(R.string.settings_watch_max_age, R.string.settings_watch_max_age_hint);
        int current = WatchHistory.maxAgeDays(this);
        for (int i = 0; i < WATCH_AGES.length; i++) {
            int days = WATCH_AGES[i];
            row(getString(WATCH_AGE_NAMES[i]), null, days == current ? CHECK : null,
                    () -> changed(UserSettings.put(this, ConfigKeys.WATCH_MAX_AGE_DAYS, days)));
        }
    }

    private String watchAgeLabel(int days) {
        for (int i = 0; i < WATCH_AGES.length; i++) if (WATCH_AGES[i] == days) return getString(WATCH_AGE_NAMES[i]);
        return days <= 0 ? getString(R.string.settings_age_none) : String.valueOf(days);
    }

    // ---- appearance ----------------------------------------------------------------------------------------

    private void appearancePage() {
        header(R.string.settings_appearance, 0);
        Config cfg = Config.load(this);
        switchRow(getString(R.string.settings_animations), null, cfg.get(ConfigKeys.ANIMATIONS), () -> {
            UserSettings.put(this, ConfigKeys.ANIMATIONS, !cfg.get(ConfigKeys.ANIMATIONS));
            UserSettings.put(this, ConfigKeys.ADVANCED_EFFECTS, false);
            changed(true);
        });
        boolean advancedOn = cfg.get(ConfigKeys.ANIMATIONS) && cfg.get(ConfigKeys.ADVANCED_EFFECTS);
        View effects = switchRow(getString(R.string.advanced_effects), getString(R.string.advanced_effects_warning),
                advancedOn, !cfg.get(ConfigKeys.ANIMATIONS) ? null : () -> {
                    if (advancedOn) {
                        UserSettings.put(this, ConfigKeys.ADVANCED_EFFECTS, false);
                        changed(true);
                    } else {
                        dialog()
                                .setTitle(R.string.advanced_effects)
                                .setMessage(R.string.advanced_effects_warning)
                                .setPositiveButton(R.string.enable, (d, w) -> {
                                    UserSettings.put(this, ConfigKeys.ADVANCED_EFFECTS, true);
                                    changed(true);
                                })
                                .setNegativeButton(android.R.string.cancel, null)
                                .show();
                    }
                });
        if (!cfg.get(ConfigKeys.ANIMATIONS)) effects.setAlpha(0.5f);
        // Backdrops: TVmaze (TMDB with a key); the credit TVmaze's licence asks for sits on the switch.
        // A switch shows what is sent: on only once the viewer agreed (OnlineConsent).
        boolean artwork = OnlineConsent.maySend(this, cfg.get(ConfigKeys.ONLINE_ARTWORK));
        switchRow(getString(R.string.settings_online_artwork), getString(R.string.settings_online_artwork_hint),
                artwork, () -> onlineChanged(UserSettings.put(this, ConfigKeys.ONLINE_ARTWORK, !artwork), !artwork));
        keyRow(R.string.settings_tmdb_key, InternetKeys.TMDB);
        boolean ratings = OnlineConsent.maySend(this, Scores.switchOn(this));
        switchRow(getString(R.string.settings_ratings), getString(R.string.settings_ratings_hint), ratings,
                () -> onlineChanged(UserSettings.put(this, ConfigKeys.RATINGS, !ratings), !ratings));
        keyRow(R.string.settings_omdb_key, InternetKeys.OMDB);
    }

    /** A switch that sends, or a key, was saved: turned on before the viewer agreed, the consent comes first. */
    private void onlineChanged(boolean saved, boolean on) {
        if (!on || OnlineConsent.agreed(this)) {
            changed(saved);
            return;
        }
        OnlineConsent.ask(this, () -> { }).setOnDismissListener(d -> changed(saved));
    }

    /** Shows whether a key is set (its last four characters only) and opens the entry. */
    private void keyRow(int label, String name) {
        String key = InternetKeys.get(this, name);
        String value = key == null ? getString(R.string.settings_key_not_set) : InternetKeys.mask(key);
        row(getString(label), null, value, () -> askKey(label, name));
    }

    /** The TV's on-screen keyboard or a paste from the Android TV remote app lands in this field. */
    private void askKey(int label, String name) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        AlertDialog.Builder dialog = dialog()
                .setTitle(label)
                .setMessage(R.string.settings_key_paste)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String entered = input.getText().toString().trim();
                    if (!entered.isEmpty()) onlineChanged(UserSettings.put(this, name, entered), true);
                })
                .setNegativeButton(android.R.string.cancel, null);
        if (InternetKeys.get(this, name) != null) {
            dialog.setNeutralButton(R.string.settings_key_remove, (d, w) -> changed(InternetKeys.remove(this, name)));
        }
        AlertDialog shown = dialog.create();
        // The keyboard's check key saves, as OK does; without this it closes nothing.
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            shown.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        shown.show();
    }

    // ---- permissions ---------------------------------------------------------------------------------------

    private void permissionsPage() {
        header(R.string.settings_advanced, R.string.settings_advanced_hint);
        boolean usage = Grants.usageGranted(this), listener = Grants.listenerGranted(this);
        boolean usageScreen = Grants.resolves(this, Grants.usageIntent());
        boolean listenerScreen = Grants.resolves(this, Grants.listenerIntent());
        access(R.string.settings_usage_access, R.string.settings_usage_access_hint, usage,
                usageScreen ? () -> open(Grants.usageIntent()) : null);
        access(R.string.settings_listener_access, R.string.settings_listener_access_hint, listener,
                listenerScreen ? () -> open(Grants.listenerIntent()) : null);
        boolean keysScreen = Grants.resolves(this, Grants.accessibilityIntent());
        // The accessibility page only through the consent (KeyConsent), as from every other way.
        access(R.string.settings_key_service, R.string.settings_key_service_hint, Grants.keysGranted(this),
                keysScreen ? () -> KeyConsent.open(this, this::open, false) : null);
        for (String permission : runtimePermissions()) {
            if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) continue;
            row(permissionLabel(permission), null, getString(R.string.settings_not_granted), () -> {
                // Once asked, Android may show no dialog again: the app's own page in the TV's Settings is left.
                Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null));
                if (!tried.add(permission) && Grants.resolves(this, details)) open(details);
                else requestPermissions(new String[]{permission}, PERMISSION_REQUEST);
            });
        }
    }

    /** One permission: its state, and the way to the TV's own screen for it when there is one; else information
     *  only. */
    private void access(int titleRes, int hintRes, boolean granted, Runnable toScreen) {
        if (granted && toScreen == null) return;   // nothing to change and no page to open
        int state = granted ? R.string.settings_granted : R.string.settings_not_granted;
        row(getString(titleRes), getString(hintRes), getString(state), toScreen);
    }

    /** Dangerous permissions the manifest asks for, which Android grants at runtime. */
    @SuppressWarnings("deprecation")
    private List<String> runtimePermissions() {
        List<String> out = new ArrayList<>();
        try {
            PackageManager pm = getPackageManager();
            PackageInfo info = pm.getPackageInfo(getPackageName(), PackageManager.GET_PERMISSIONS);
            if (info.requestedPermissions == null) return out;
            for (String p : info.requestedPermissions) {
                try {
                    PermissionInfo pi = pm.getPermissionInfo(p, 0);
                    if ((pi.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE) == PermissionInfo.PROTECTION_DANGEROUS) {
                        out.add(p);
                    }
                } catch (PackageManager.NameNotFoundException ignored) {
                }
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return out;
    }

    private String permissionLabel(String permission) {
        try {
            PackageManager pm = getPackageManager();
            CharSequence label = pm.getPermissionInfo(permission, 0).loadLabel(pm);
            String text = label.toString();
            return text.isEmpty() ? permission : Character.toUpperCase(text.charAt(0)) + text.substring(1);
        } catch (PackageManager.NameNotFoundException e) {
            return permission;
        }
    }

    private void backupPage() {
        header(R.string.settings_backup_reset, 0);
        backupRows();
        label(R.string.settings_reset);
        row(getString(R.string.settings_reset), getString(R.string.settings_reset_hint), null, () ->
                dialog()
                        .setTitle(R.string.settings_reset)
                        .setMessage(R.string.settings_reset_hint)
                        .setPositiveButton(R.string.settings_reset_confirm, (d, w) -> changed(UserSettings.clear(this)))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show());
        // The author attribution and origin that NOTICE (AGPL section 7(b)) asks to keep.
        label(R.string.about_name);
        // Attribution is shown whole: a row's summary is cut after two lines elsewhere.
        uncut(row(getString(R.string.about_licence), getString(R.string.about_author), null, null));
        uncut(row(getString(R.string.about_origin), getString(R.string.about_origin_note), null, null));
        uncut(row(getString(R.string.about_privacy), getString(R.string.about_privacy_note), null, null));
        // TMDB asks for its logo next to the sentence that says the app is not endorsed or certified by it.
        View tmdb = uncut(row("TMDB", getString(R.string.about_tmdb), null, null));
        View mark = tmdb.findViewById(R.id.swatch);
        mark.getLayoutParams().width = dp(96);
        mark.setBackgroundResource(R.drawable.ic_tmdb);
        mark.setVisibility(View.VISIBLE);
    }

    /** Lifts the two-line limit of a row's summary, for text that must be read whole. */
    private static View uncut(View row) {
        ((TextView) row.findViewById(R.id.summary)).setMaxLines(Integer.MAX_VALUE);
        return row;
    }

    // ---- backup --------------------------------------------------------------------------------------------

    private Intent exportIntent() {
        return new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, SettingsBackup.FILE_NAME);
    }

    private Intent importIntent() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
    }

    /** The file used where the TV has no document picker: the app's folder in Android/data, reachable over USB or adb. */
    private File backupFile() {
        File dir = getExternalFilesDir(null);
        return dir == null ? null : new File(dir, SettingsBackup.FILE_NAME);
    }

    private void backupRows() {
        label(R.string.settings_backup);
        row(getString(R.string.settings_export), getString(R.string.settings_export_hint), null, () -> {
            if (Grants.resolves(this, exportIntent())) pick(exportIntent(), EXPORT_REQUEST);
            else exportTo(null);
        });
        row(getString(R.string.settings_import), getString(R.string.settings_import_hint), null, () -> {
            if (Grants.resolves(this, importIntent())) pick(importIntent(), IMPORT_REQUEST);
            else importFrom(null);
        });
    }

    private void pick(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException | SecurityException e) {
            if (request == EXPORT_REQUEST) exportTo(null);
            else importFrom(null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == EXPORT_REQUEST) exportTo(data.getData());
        else if (requestCode == IMPORT_REQUEST) importFrom(data.getData());
    }

    /** Writes to the chosen document, or, with none, to the app's folder, and says where it went. */
    private void exportTo(Uri uri) {
        File file = uri == null ? backupFile() : null;
        try (OutputStream out = uri != null ? getContentResolver().openOutputStream(uri, "wt")
                : file == null ? null : new java.io.FileOutputStream(file)) {
            if (out == null) throw new IOException("no destination");
            String backup = SettingsBackup.export(UserSettings.read(this), choices().getAll());
            out.write(backup.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | JSONException | RuntimeException e) {
            Toast.makeText(this, R.string.settings_export_failed, Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, getString(R.string.settings_export_done,
                file != null ? file.getPath() : getString(R.string.settings_backup_chosen_file)), Toast.LENGTH_LONG).show();
    }

    private void importFrom(Uri uri) {
        File file = uri == null ? backupFile() : null;
        String text;
        try (InputStream in = uri != null ? getContentResolver().openInputStream(uri)
                : file != null && file.isFile() ? new java.io.FileInputStream(file) : null) {
            if (in == null) {
                Toast.makeText(this, getString(R.string.settings_import_missing,
                        file != null ? file.getPath() : SettingsBackup.FILE_NAME), Toast.LENGTH_LONG).show();
                return;
            }
            text = new String(StoredText.readAll(in, SettingsBackup.MAX_BYTES), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, R.string.settings_import_invalid, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            SettingsBackup.Parsed parsed = SettingsBackup.parse(text);
            SettingsBackup.Preview preview =
                    SettingsBackup.preview(UserSettings.read(this), choices().getAll(), parsed);
            confirmImport(parsed, preview);
        } catch (SettingsBackup.Invalid e) {
            Toast.makeText(this, e.newer ? R.string.settings_import_newer : R.string.settings_import_invalid,
                    Toast.LENGTH_LONG).show();
        } catch (JSONException e) {
            Toast.makeText(this, R.string.settings_import_invalid, Toast.LENGTH_LONG).show();
        }
    }

    private void confirmImport(SettingsBackup.Parsed parsed, SettingsBackup.Preview preview) {
        if (preview.isEmpty()) {
            Toast.makeText(this, R.string.settings_import_nothing, Toast.LENGTH_LONG).show();
            return;
        }
        StringBuilder message = new StringBuilder(getString(R.string.settings_import_changes, preview.changedKeys.size()));
        for (String key : preview.changedKeys) message.append("\n  ").append(key);
        message.append('\n').append(getString(R.string.settings_import_hidden, preview.newHidden));
        message.append('\n').append(getString(R.string.settings_import_watchlist, preview.newWatchlist));
        if (!parsed.skipped.isEmpty()) {
            message.append('\n').append(getString(R.string.settings_import_skipped, parsed.skipped.size()));
        }
        dialog()
                .setTitle(R.string.settings_import)
                .setMessage(message)
                .setPositiveButton(R.string.settings_import_apply, (d, w) -> changed(restore(parsed)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private boolean restore(SettingsBackup.Parsed parsed) {
        if (!UserSettings.edit(this, root -> SettingsBackup.apply(root, parsed))) return false;
        for (Map.Entry<ConfigKey<?>, Object> e : SettingsBackup.prefsValues(parsed).entrySet()) {
            putParsed(e.getKey(), e.getValue());
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private <T> void putParsed(ConfigKey<T> key, Object value) {
        UserSettings.put(this, key, (T) value);
    }

    private SharedPreferences choices() {
        return getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        render();
    }
}
