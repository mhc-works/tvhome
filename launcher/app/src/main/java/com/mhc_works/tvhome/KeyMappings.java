package com.mhc_works.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToIntFunction;

/**
 * The remote buttons Settings edits, as one list read from app_keys alone (plus the legacy settings_key_keycodes
 * and input_key_keycodes shipped by config.xml, which are only read). One action per button. A button that reaches
 * the TV only as a scancode (keycode 0) is kept as the negative scancode: no real keycode is below 1. The Settings
 * button arrives as scancode 141 or keycode 176 (or a config.xml keycode); it is one row, SETTINGS_BUTTON.
 */
final class KeyMappings {
    /** What a button does. The word is its app_keys target; APP and INPUT carry a package or an input id. */
    enum Action {
        APP(null), INPUTS(RemoteKeys.INPUTS), INPUT(null),
        QUICKSETTINGS("quicksettings"), SETTINGS("settings"), WIFI("wifi"), LAUNCHER("launcher"),
        BACK("back"), HOME("home"), RECENTS("recents"), LASTAPPS("lastapps"), PREVAPP("prevapp"),
        MUTE("mute"), SLEEP("sleep"), SCREENSAVER("screensaver");

        final String word;

        Action(String word) {
            this.word = word;
        }

        /** Whether this action runs through the accessibility service only. */
        boolean needsHelper() {
            return this == BACK || this == HOME || this == RECENTS || this == SLEEP;
        }
    }

    static final class Mapping {
        final int keyCode;
        final Action action;
        /** The app package (APP) or the TV input id (INPUT); null for every other action. */
        final String target;

        Mapping(int keyCode, Action action, String target) {
            this.keyCode = keyCode;
            this.action = action;
            this.target = target;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Mapping)) return false;
            Mapping m = (Mapping) o;
            return m.keyCode == keyCode && m.action == action
                    && (target == null ? m.target == null : target.equals(m.target));
        }

        @Override public int hashCode() {
            return keyCode * 31 + action.hashCode();
        }

        @Override public String toString() {
            return keyCode + ":" + action + (target == null ? "" : ":" + target);
        }
    }

    // Keys the TV needs for itself: arrows, OK, Back, Home, volume and power.
    private static final int[] RESERVED = {0, 3, 4, 19, 20, 21, 22, 23, 24, 25, 26, 66, 160, 164};

    /**
     * The App button, by the scancode the Philips TA5 sends (801, config.xml): Settings names it. A remote with
     * another code sets app_button_scancode, and the key services read that code as this one.
     */
    static final int APP_BUTTON = -801;

    /** The Philips TA5's Netflix, YouTube and Prime Video buttons (scancodes 772, 776, 774, config.xml). */
    static final int NETFLIX_BUTTON = -772, YOUTUBE_BUTTON = -776, PRIME_BUTTON = -774;

    /** The Settings button as one row, by its scancode 141 form; keycode 176 and config.xml keycodes share it. */
    static final int SETTINGS_BUTTON = -141;

    private static final int KEYCODE_SETTINGS = 176;

    private KeyMappings() { }

    /** The button id of a key event: its keycode, or the negative scancode when the keycode is unusable. */
    static int buttonOf(int keyCode, int scanCode) {
        return keyCode <= 0 && scanCode > 0 ? -scanCode : keyCode;
    }

    /** Whether a captured button may be given an action. */
    static boolean capturable(int button) {
        // A scancode button is never one of the reserved keycodes: those arrive with their own keycode.
        if (button < 0) return true;
        if (button == 0) return false;
        for (int code : RESERVED) if (code == button) return false;
        return true;
    }

    /** Every button id the Settings button reaches the TV as: scancode 141, keycode 176 and what config.xml adds. */
    static int[] settingsForms(int[] settingsScancodes, int[] settingsKeycodes) {
        List<Integer> forms = new ArrayList<>();
        forms.add(SETTINGS_BUTTON);
        forms.add(KEYCODE_SETTINGS);
        for (int scan : settingsScancodes) if (scan > 0 && !forms.contains(-scan)) forms.add(-scan);
        for (int code : settingsKeycodes) if (code > 0 && !forms.contains(code)) forms.add(code);
        int[] out = new int[forms.size()];
        for (int i = 0; i < out.length; i++) out[i] = forms.get(i);
        return out;
    }

    /**
     * The button a captured press is filed under. A press that has a keycode is filed under it, but a scancode
     * button the list already has (the TA5's App button arrives as keycode 816 on scancode 801) stays under its
     * scancode, which is the entry the key services check first.
     */
    static int captured(int button, int scanCode, List<Mapping> mappings) {
        return scanCode > 0 && find(mappings, -scanCode) != null ? -scanCode : button;
    }

    /** The row a captured button belongs to: SETTINGS_BUTTON for any form of the Settings button. */
    static int canonical(int button, int[] forms) {
        for (int form : forms) if (form == button) return SETTINGS_BUTTON;
        return button;
    }

    /**
     * Every button, the Settings button first. The Settings button is the app_keys entry for any of its forms,
     * or else the default, the quick settings panel or the TV's settings (settingsPanel). A button in more than
     * one list keeps its app_keys action; input_key_keycodes only gives the buttons without one the inputs.
     */
    static List<Mapping> from(Iterable<String> appKeys, int[] inputKeycodes, int[] forms, boolean settingsPanel,
                              ToIntFunction<String> names) {
        Map<Integer, String> keys = RemoteKeys.parseAppKeys(appKeys, names);
        Map<Integer, String> scans = RemoteKeys.parseAppScancodes(appKeys);
        List<Mapping> all = new ArrayList<>();
        Integer[] codes = keys.keySet().toArray(new Integer[0]);
        Arrays.sort(codes);
        for (int code : codes) all.add(mappingFor(code, keys.get(code)));
        Integer[] scanCodes = scans.keySet().toArray(new Integer[0]);
        Arrays.sort(scanCodes);
        for (int scan : scanCodes) all.add(mappingFor(-scan, scans.get(scan)));
        for (int code : inputKeycodes) all.add(new Mapping(code, Action.INPUTS, null));

        Mapping settings = new Mapping(SETTINGS_BUTTON, settingsPanel ? Action.QUICKSETTINGS : Action.SETTINGS, null);
        boolean found = false;
        List<Mapping> out = new ArrayList<>();
        out.add(settings);
        for (Mapping m : all) {
            if (canonical(m.keyCode, forms) == SETTINGS_BUTTON) {
                if (!found) out.set(0, new Mapping(SETTINGS_BUTTON, m.action, m.target));
                found = true;
            } else {
                add(out, m);
            }
        }
        return out;
    }

    /** The app_keys target of a button. */
    private static String targetOf(Mapping m) {
        return m.action == Action.APP ? m.target : m.action == Action.INPUT ? "input:" + m.target : m.action.word;
    }

    private static Mapping mappingFor(int button, String target) {
        String id = RemoteKeys.inputId(target);
        if (id != null) return new Mapping(button, Action.INPUT, id);
        for (Action a : Action.values()) {
            if (a.word != null && a.word.equals(target)) return new Mapping(button, a, null);
        }
        return new Mapping(button, Action.APP, target);
    }

    /**
     * The app_keys entries Settings has no row for, to write back as they are: any entry that from() or holds()
     * could not read, so a save never drops what it did not understand.
     */
    static List<String> unlisted(Iterable<String> appKeys, ToIntFunction<String> names) {
        List<String> out = new ArrayList<>();
        for (String entry : appKeys) {
            if (entry == null) continue;
            List<String> one = Arrays.asList(entry);
            String text = entry.trim();
            if (text.startsWith("hold:")) one = Arrays.asList(text.substring(5).trim());
            boolean read = !RemoteKeys.parseAppKeys(one, names).isEmpty()
                    || !RemoteKeys.parseAppScancodes(one).isEmpty();
            // A double entry is read for the App button only; any other stays as it is.
            if (text.startsWith("double:")) read = !RemoteKeys.parseDoubleAppScancodes(one).isEmpty();
            if (!read) out.add(entry);
        }
        return out;
    }

    /**
     * The long-press action of each button, from the "hold:" entries of app_keys: keycode buttons by number, then
     * scancode ones, the Settings button under SETTINGS_BUTTON whichever form it is written in. A button has no
     * hold action unless it has an entry.
     */
    static List<Mapping> holds(Iterable<String> appKeys, int[] forms, ToIntFunction<String> names) {
        Map<Integer, String> keys = RemoteKeys.parseHoldAppKeys(appKeys, names);
        Map<Integer, String> scans = RemoteKeys.parseHoldAppScancodes(appKeys);
        List<Mapping> out = new ArrayList<>();
        Integer[] codes = keys.keySet().toArray(new Integer[0]);
        Arrays.sort(codes);
        for (int code : codes) add(out, relabel(mappingFor(code, keys.get(code)), forms));
        Integer[] scanCodes = scans.keySet().toArray(new Integer[0]);
        Arrays.sort(scanCodes);
        for (int scan : scanCodes) add(out, relabel(mappingFor(-scan, scans.get(scan)), forms));
        return out;
    }

    private static Mapping relabel(Mapping m, int[] forms) {
        int button = canonical(m.keyCode, forms);
        return button == m.keyCode ? m : new Mapping(button, m.action, m.target);
    }

    /**
     * The double-press action of the App button, from the "double:scan:801:..." entry of app_keys; empty when it
     * has none. Other buttons have no double press, so an entry for one is not read (and so stays in unlisted()).
     */
    static List<Mapping> doubles(Iterable<String> appKeys) {
        List<Mapping> out = new ArrayList<>();
        String target = RemoteKeys.parseDoubleAppScancodes(appKeys).get(-APP_BUTTON);
        if (target != null) out.add(mappingFor(APP_BUTTON, target));
        return out;
    }

    /** The "double:" app_keys entries for the double actions. */
    static List<String> doubleKeys(List<Mapping> doubles) {
        List<String> out = new ArrayList<>();
        for (Mapping m : doubles) out.add("double:" + entry(m));
        return out;
    }

    /** The "hold:" app_keys entries for the hold actions; the Settings button writes one per form, as appKeys does. */
    static List<String> holdKeys(List<Mapping> holds, int[] forms) {
        List<String> out = new ArrayList<>();
        for (Mapping m : holds) {
            if (m.keyCode == SETTINGS_BUTTON) {
                for (int form : forms) out.add("hold:" + entry(new Mapping(form, m.action, m.target)));
            } else {
                out.add("hold:" + entry(m));
            }
        }
        return out;
    }

    /** The buttons with a hold action and no row in {@code all}: set only to long-press, they do nothing on a tap. */
    static List<Mapping> holdOnly(List<Mapping> all, List<Mapping> holds) {
        List<Mapping> out = new ArrayList<>();
        for (Mapping h : holds) if (find(all, h.keyCode) == null) out.add(h);
        return out;
    }

    private static void add(List<Mapping> list, Mapping m) {
        for (Mapping existing : list) if (existing.keyCode == m.keyCode) return;
        list.add(m);
    }

    /** Gives the key this action, replacing whatever it did before; a new key goes last. */
    static List<Mapping> put(List<Mapping> mappings, Mapping mapping) {
        List<Mapping> out = new ArrayList<>();
        boolean replaced = false;
        for (Mapping m : mappings) {
            if (m.keyCode != mapping.keyCode) {
                out.add(m);
            } else if (!replaced) {
                out.add(mapping);
                replaced = true;
            }
        }
        if (!replaced) out.add(mapping);
        return out;
    }

    static List<Mapping> remove(List<Mapping> mappings, int keyCode) {
        List<Mapping> out = new ArrayList<>();
        for (Mapping m : mappings) if (m.keyCode != keyCode) out.add(m);
        return out;
    }

    /** What the button's page offers besides changing the action. */
    enum Reset { NONE, REMOVE, RESTORE }

    /**
     * A button config.xml ships can be changed back, not removed: without its entry it would do nothing. Any
     * other button can be removed. The Settings button is always shipped: its default is in {@code shipped}.
     */
    static Reset reset(List<Mapping> shipped, Mapping current) {
        Mapping builtin = find(shipped, current.keyCode);
        if (builtin == null) return Reset.REMOVE;
        return builtin.equals(current) ? Reset.NONE : Reset.RESTORE;
    }

    /**
     * As reset(), but the App button also counts its long and double press: changed from what config.xml ships,
     * it can be restored too. The other buttons' long press is not part of the reset.
     */
    static Reset reset(List<Mapping> shipped, Mapping current, List<Mapping> shippedHolds, List<Mapping> holds,
                       List<Mapping> shippedDoubles, List<Mapping> doubles) {
        Reset base = reset(shipped, current);
        if (base != Reset.NONE || !isAppButton(shipped, current.keyCode)) return base;
        int code = current.keyCode;
        boolean same = Objects.equals(find(shippedHolds, code), find(holds, code))
                && Objects.equals(find(shippedDoubles, code), find(doubles, code));
        return same ? Reset.NONE : Reset.RESTORE;
    }

    /** The list with this button's entry as config.xml ships it: put back, or removed when it ships none. */
    static List<Mapping> restored(List<Mapping> list, List<Mapping> shippedList, int keyCode) {
        Mapping builtin = find(shippedList, keyCode);
        return builtin == null ? remove(list, keyCode) : put(list, builtin);
    }

    /** Whether config.xml ships this button. */
    static boolean isShipped(List<Mapping> shipped, int keyCode) {
        return find(shipped, keyCode) != null;
    }

    /** Whether this is the App button config.xml ships, the one Settings names. */
    static boolean isAppButton(List<Mapping> shipped, int keyCode) {
        return keyCode == APP_BUTTON && isShipped(shipped, keyCode);
    }

    /** The shipped buttons Settings lists apart and never drops: the Settings button and shipped scancode ones. */
    static boolean isShippedButton(List<Mapping> shipped, int keyCode) {
        return keyCode == SETTINGS_BUTTON || keyCode < 0 && isShipped(shipped, keyCode);
    }

    /** The shipped buttons: the App button, the other shipped scancode buttons, then the Settings button. */
    static List<Mapping> shippedButtons(List<Mapping> all, List<Mapping> shipped) {
        List<Mapping> out = new ArrayList<>();
        for (Mapping m : all) if (isAppButton(shipped, m.keyCode)) out.add(m);
        for (Mapping m : all) {
            if (m.keyCode < 0 && m.keyCode != SETTINGS_BUTTON && !isAppButton(shipped, m.keyCode)
                    && isShipped(shipped, m.keyCode)) out.add(m);
        }
        for (Mapping m : all) if (m.keyCode == SETTINGS_BUTTON) out.add(m);
        return out;
    }

    /**
     * The list with every shipped scancode button the saved app_keys lacks. A saved list replaces config.xml's whole
     * list, so a button added to config.xml later would never reach it; its shipped action stands until changed.
     */
    static List<Mapping> withShipped(List<Mapping> all, List<Mapping> shipped) {
        List<Mapping> out = new ArrayList<>(all);
        for (Mapping m : shipped) if (m.keyCode < 0 && m.keyCode != SETTINGS_BUTTON) add(out, m);
        return out;
    }

    /** The buttons the user added or changed: not shipped buttons, and not doing what config.xml ships for them. */
    static List<Mapping> learned(List<Mapping> all, List<Mapping> shipped) {
        List<Mapping> out = new ArrayList<>();
        for (Mapping m : all) {
            if (isShippedButton(shipped, m.keyCode)) continue;
            if (m.equals(find(shipped, m.keyCode))) continue;
            out.add(m);
        }
        return out;
    }

    static Mapping find(List<Mapping> mappings, int keyCode) {
        for (Mapping m : mappings) if (m.keyCode == keyCode) return m;
        return null;
    }

    /**
     * The app_keys entries for the list. The Settings button writes one entry per form so it answers however the
     * TV delivers it, and none while it does the default, unless it has a hold action: then it writes its tap too,
     * because a button with only a "hold:" entry would do nothing on a tap. A scancode button is "scan:<n>:<target>".
     */
    static List<String> appKeys(List<Mapping> mappings, List<Mapping> holds, int[] forms, boolean settingsPanel) {
        List<String> out = new ArrayList<>();
        Action defaultAction = settingsPanel ? Action.QUICKSETTINGS : Action.SETTINGS;
        boolean settingsHeld = find(holds, SETTINGS_BUTTON) != null;
        for (Mapping m : mappings) {
            if (m.keyCode == SETTINGS_BUTTON) {
                if (m.action == defaultAction && !settingsHeld) continue;
                for (int form : forms) out.add(entry(new Mapping(form, m.action, m.target)));
            } else {
                out.add(entry(m));
            }
        }
        return out;
    }

    /**
     * The input_key_keycodes to keep: those still doing the inputs. The list is only read, so a key that no longer
     * opens the inputs must leave it, or it would bring them back once its app_keys entry is gone.
     */
    static int[] keptInputKeycodes(int[] inputKeycodes, List<Mapping> mappings) {
        List<Integer> kept = new ArrayList<>();
        for (int code : inputKeycodes) {
            Mapping m = find(mappings, code);
            if (m != null && m.action == Action.INPUTS) kept.add(code);
        }
        int[] out = new int[kept.size()];
        for (int i = 0; i < out.length; i++) out[i] = kept.get(i);
        return out;
    }

    private static String entry(Mapping m) {
        return (m.keyCode < 0 ? "scan:" + -m.keyCode : String.valueOf(m.keyCode)) + ":" + targetOf(m);
    }

    /** "BUTTON 3 (190)" from Android's KEYCODE_BUTTON_3; the bare number when Android has no name for it. */
    static String label(String keyCodeName, int keyCode) {
        if (keyCode < 0) return "SCANCODE " + -keyCode;
        if (keyCodeName == null || !keyCodeName.startsWith("KEYCODE_")) return String.valueOf(keyCode);
        return keyCodeName.substring("KEYCODE_".length()).replace('_', ' ') + " (" + keyCode + ")";
    }
}
