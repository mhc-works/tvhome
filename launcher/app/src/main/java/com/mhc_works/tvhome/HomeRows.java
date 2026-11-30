package com.mhc_works.tvhome;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * The data rows on Home. The Reihenfolge (GLOSSARY.md) is the full order of all rows, top to bottom; which rows are
 * switched off is kept apart from it, so a row switched off keeps its place.
 */
final class HomeRows {
    static final String CONTINUE_WATCHING = "continue_watching";
    /** The Merkliste (GLOSSARY.md). */
    static final String WATCHLIST = "watchlist";
    static final String RECENT_APPS = "recent_apps";
    static final String RECOMMENDATIONS = "recommendations";
    static final String RECENT_TV = "recent_tv";
    /** The fixed base order: where a row sits when nothing else says. */
    static final List<String> ALL = Collections.unmodifiableList(
            Arrays.asList(CONTINUE_WATCHING, RECENT_APPS, RECOMMENDATIONS, WATCHLIST, RECENT_TV));

    /** User settings keys: the full order and the rows switched off; the old key listed the rows that are on. */
    static final String ORDER_KEY = ConfigKeys.HOME_ORDER.name;
    static final String OFF_KEY = ConfigKeys.HOME_ROWS_OFF.name;
    static final String LEGACY_KEY = ConfigKeys.HOME_ROWS.name;

    private HomeRows() { }

    /** The Home strip a row is: one of the MainActivity ROW_ constants. */
    static int slot(String id) {
        switch (id) {
            case CONTINUE_WATCHING: return MainActivity.ROW_WATCHING;
            case RECENT_APPS: return MainActivity.ROW_RECENT;
            case RECOMMENDATIONS: return MainActivity.ROW_RECOMMENDED;
            case WATCHLIST: return MainActivity.ROW_WATCHLIST;
            case RECENT_TV: return MainActivity.ROW_TV;
            default: throw new IllegalArgumentException("Not a Home row: " + id);
        }
    }

    /** The string resource naming a row. */
    static int nameRes(String id) {
        switch (id) {
            case CONTINUE_WATCHING: return R.string.row_watching;
            case RECENT_APPS: return R.string.row_recent;
            case RECOMMENDATIONS: return R.string.row_recommended;
            case WATCHLIST: return R.string.row_watchlist;
            case RECENT_TV: return R.string.row_tv;
            default: throw new IllegalArgumentException("Not a Home row: " + id);
        }
    }

    /** The order of all rows plus the rows switched off; never changed, every change returns a new one. */
    static final class State {
        private final List<String> order;
        private final List<String> off;

        private State(List<String> order, List<String> off) {
            this.order = Collections.unmodifiableList(order);
            this.off = Collections.unmodifiableList(off);
        }

        /** All rows top to bottom, shown or not. */
        List<String> order() {
            return order;
        }

        /** The rows switched off, in order. */
        List<String> off() {
            List<String> out = new ArrayList<>();
            for (String id : order) if (off.contains(id)) out.add(id);
            return out;
        }

        boolean isShown(String id) {
            return order.contains(id) && !off.contains(id);
        }

        /** Switches a row on or off; it keeps its place. */
        State toggle(String id, boolean shown) {
            if (!order.contains(id) || shown == isShown(id)) return this;
            List<String> next = new ArrayList<>(off);
            if (shown) next.remove(id);
            else next.add(id);
            return new State(new ArrayList<>(order), next);
        }

        State moveUp(String id) {
            return move(id, -1);
        }

        State moveDown(String id) {
            return move(id, 1);
        }

        private State move(String id, int by) {
            int at = order.indexOf(id);
            int to = at + by;
            if (at < 0 || to < 0 || to >= order.size()) return this;
            List<String> next = new ArrayList<>(order);
            Collections.swap(next, at, to);
            return new State(next, new ArrayList<>(off));
        }

        /** Takes the order of {@code defaults}; what is switched off in this state stays. */
        State resetOrder(State defaults) {
            return new State(defaults.order(), new ArrayList<>(off));
        }
    }

    /** Default from config.xml or theme: listed rows are on in that order, others off at their base place. */
    static State defaults(Collection<String> configured) {
        List<String> listed = known(configured);
        List<String> off = new ArrayList<>(ALL);
        off.removeAll(listed);
        return new State(complete(listed, ALL), off);
    }

    /**
     * What Home uses: the TV's own choice over the defaults. A null part was never chosen and follows the defaults.
     * {@code legacyShown} is the old {@code home_rows} choice (the rows that are on); it counts only where no new
     * choice has been saved.
     */
    static State resolve(State defaults, Collection<String> order, Collection<String> off,
                         Collection<String> legacyShown) {
        List<String> resolvedOrder = order == null ? defaults.order() : complete(order, defaults.order());
        List<String> resolvedOff;
        if (off != null) {
            resolvedOff = known(off);
        } else if (legacyShown != null && order == null) {
            resolvedOff = new ArrayList<>(ALL);
            resolvedOff.removeAll(known(legacyShown));
        } else {
            resolvedOff = defaults.off();
        }
        return new State(resolvedOrder, resolvedOff);
    }

    /** The state on this TV: {@code defaults} with the choice saved in {@code userConfig} (may be null) on top. */
    static State fromUser(State defaults, JSONObject userConfig) {
        return resolve(defaults, ids(userConfig, ORDER_KEY), ids(userConfig, OFF_KEY), ids(userConfig, LEGACY_KEY));
    }

    /** Saves the choice in the new format and drops the old key. */
    static boolean save(Context ctx, State state) {
        return UserSettings.edit(ctx, root -> {
            JSONObject config = root.getJSONObject(UserSettings.CONFIG);
            config.remove(LEGACY_KEY);
            UserSettings.put(config, ConfigKeys.HOME_ORDER, state.order());
            UserSettings.put(config, ConfigKeys.HOME_ROWS_OFF, state.off());
        });
    }

    private static List<String> ids(JSONObject config, String key) {
        JSONArray a = config == null ? null : config.optJSONArray(key);
        if (a == null) return null;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) if (a.opt(i) instanceof String) out.add((String) a.opt(i));
        return out;
    }

    /** Known ids only, each once, in the given order. */
    private static List<String> known(Collection<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ids) if (ALL.contains(id) && !out.contains(id)) out.add(id);
        return out;
    }

    /** {@code ids} sanitized, each missing row put right after the row that precedes it in {@code reference}. */
    private static List<String> complete(Collection<String> ids, List<String> reference) {
        List<String> out = known(ids);
        List<String> ref = new ArrayList<>(reference);
        for (String id : ALL) if (!ref.contains(id)) ref.add(id);
        for (int i = 0; i < ref.size(); i++) {
            String id = ref.get(i);
            if (out.contains(id)) continue;
            int at = 0;
            for (int j = i - 1; j >= 0; j--) {
                int p = out.indexOf(ref.get(j));
                if (p >= 0) {
                    at = p + 1;
                    break;
                }
            }
            out.add(at, id);
        }
        return out;
    }
}
