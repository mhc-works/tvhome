package com.mhc_works.tvhome;

import java.util.Collections;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * What both key services share for the buttons app_keys maps: key capture and volume keys first, then the Aktion maps
 * (scancode before keycode), the once-per-release rule, tap against hold, the Doppelklick wait and the firmware delay.
 * The services turn a KeyEvent into a Press and keep their own fallbacks; time and launching come in as a Scheduler
 * and an Executor, so nothing here touches Android.
 */
final class KeyDispatch {

    /** One key event, as the services see it. */
    static final class Press {
        final boolean up;
        final int keyCode;
        final int scanCode;
        final long eventTime;
        final long downTime;
        final boolean canceled;

        Press(boolean up, int keyCode, int scanCode, long eventTime, long downTime, boolean canceled) {
            this.up = up;
            this.keyCode = keyCode;
            this.scanCode = scanCode;
            this.eventTime = eventTime;
            this.downTime = downTime;
            this.canceled = canceled;
        }
    }

    /** Runs a task later; production posts to the main looper. */
    interface Scheduler {
        void postDelayed(Runnable task, long delayMs);

        void remove(Runnable task);
    }

    /** Runs an Aktion; {@code log} is the line to write for it (key, scancode, target, which service). */
    interface Executor {
        void run(String target, String log);
    }

    /** What comes before any mapped key, in this order; each answers whether it consumed the press. */
    interface Intercept {
        /** A key offered to key capture (Taste hinzufügen). */
        boolean capture();

        /** A volume key, when consume_volume_keys is on. Asked only when capture let the key through. */
        boolean volume();
    }

    private final Scheduler scheduler;

    private Map<Integer, String> appKeys = Collections.emptyMap();
    private Map<Integer, String> appScancodes = Collections.emptyMap();
    private Map<Integer, String> holdAppKeys = Collections.emptyMap();
    private Map<Integer, String> holdAppScancodes = Collections.emptyMap();
    private Map<Integer, String> doubleAppScancodes = Collections.emptyMap();

    /** The tap waiting for a second press, and the scancode of the button it belongs to. */
    private Runnable pendingTap;
    private int pendingScan;

    private long handledTime = -1;
    private int handledKey = -1;

    KeyDispatch(Scheduler scheduler) {
        this.scheduler = scheduler;
    }

    /** Rebuilds the maps from the app_keys entries, key names resolved by {@code names}. */
    synchronized void reload(Iterable<String> entries, ToIntFunction<String> names) {
        appKeys = RemoteKeys.parseAppKeys(entries, names);
        appScancodes = RemoteKeys.parseAppScancodes(entries);
        holdAppKeys = RemoteKeys.parseHoldAppKeys(entries, names);
        holdAppScancodes = RemoteKeys.parseHoldAppScancodes(entries);
        doubleAppScancodes = RemoteKeys.parseDoubleAppScancodes(entries);
    }

    /**
     * Consumes the press: first key capture, then the volume keys, then a key mapped by any entry (below). False means
     * none took it and the service goes on with its own fallbacks.
     */
    boolean handle(Press press, String via, Executor executor, Intercept intercept) {
        return intercept.capture() || intercept.volume() || handleMapped(press, via, executor);
    }

    /**
     * Consumes a key mapped by any entry: on release the hold Aktion after HOLD_MS, otherwise the normal one, and a
     * button with a Doppelklick waits DOUBLE_MS for a second press. False means no entry has this key. A scancode
     * entry is more specific than any keycode, so it goes first; a keycode has no Doppelklick.
     */
    private synchronized boolean handleMapped(Press press, String via, Executor executor) {
        return handle(press, via, executor, appScancodes.get(press.scanCode),
                holdAppScancodes.get(press.scanCode), doubleAppScancodes.get(press.scanCode))
                || handle(press, via, executor, appKeys.get(press.keyCode), holdAppKeys.get(press.keyCode), null);
    }

    private boolean handle(Press press, String via, Executor executor, String app, String holdApp, String doubleApp) {
        if (app == null && holdApp == null && doubleApp == null) return false;
        if (press.up && !press.canceled && !alreadyHandled(press)) {
            // Both key services get every event, so the first to see it runs the action and the other skips it:
            // a panel such as the quick settings closes again when it is started twice.
            int scan = press.scanCode;
            long heldMs = press.eventTime - press.downTime;
            boolean held = heldMs >= RemoteKeys.HOLD_MS && holdApp != null;
            String target = held ? holdApp : app;
            // Only this button's second press cancels its waiting tap: another key, or a long press, leaves it.
            boolean hasDouble = doubleApp != null;
            if (hasDouble && !held && pendingTap != null && pendingScan == scan) {
                scheduler.remove(pendingTap);
                pendingTap = null;
                run(executor, doubleApp, RemoteKeys.delayFor(scan, doubleApp),
                        "scan=" + scan + " -> " + doubleApp + " (double) via " + via);
            } else if (hasDouble && !held) {
                String tap = target;
                pendingScan = scan;
                pendingTap = () -> {
                    pendingTap = null;
                    executor.run(tap, "scan=" + scan + " -> " + tap + " (single)");
                };
                scheduler.postDelayed(pendingTap, Math.max(RemoteKeys.delayFor(scan, tap), RemoteKeys.DOUBLE_MS));
            } else {
                run(executor, target, RemoteKeys.delayFor(scan, target),
                        "key=" + press.keyCode + " scan=" + scan + " -> " + target + " via " + via);
            }
        }
        return true;
    }

    private void run(Executor executor, String target, long delayMs, String log) {
        if (target == null) return;
        if (delayMs > 0) {
            scheduler.postDelayed(() -> executor.run(target, log), delayMs);
        } else {
            executor.run(target, log);
        }
    }

    /** Whether another key service already ran the action for this release; remembers the event otherwise. */
    private boolean alreadyHandled(Press press) {
        if (handledTime == press.eventTime && handledKey == press.keyCode) return true;
        handledTime = press.eventTime;
        handledKey = press.keyCode;
        return false;
    }
}
