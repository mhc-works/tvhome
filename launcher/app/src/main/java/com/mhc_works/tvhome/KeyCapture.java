package com.mhc_works.tvhome;

import android.util.Log;
import android.view.KeyEvent;

/**
 * The "Press the button on your remote" step in Settings. While a listener is set, the key services and the
 * Settings screen hand every remote key here first, so buttons the system routes to a service are caught too.
 * A button with only a scancode is caught as the negative scancode. Keys the TV needs (arrows, OK, Back)
 * pass through, so the screen stays usable and Back cancels.
 */
final class KeyCapture {
    interface Listener {
        void onCaptured(int keyCode, int scanCode);
    }

    private static final String TAG = "TvHome.KeyCapture";

    private static Listener listener;
    private static int down;

    private KeyCapture() { }

    static synchronized void start(Listener l) {
        listener = l;
        down = 0;
    }

    static synchronized void stop(Listener l) {
        if (listener == l) listener = null;
    }

    /** True when the event was taken; the listener hears the key once it is released. Main thread. */
    static boolean offer(KeyEvent event) {
        Listener heard;
        int scan = RemoteKeys.scanOf(event);
        int code = KeyMappings.buttonOf(event.getKeyCode(), scan);
        synchronized (KeyCapture.class) {
            if (listener == null) return false;
            if (!KeyMappings.capturable(code)) {
                Log.d(TAG, "rejected key=" + event.getKeyCode() + " scan=" + scan);
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                down = code;
                return true;
            }
            if (event.getAction() != KeyEvent.ACTION_UP || code != down) return true;
            heard = listener;
            listener = null;
        }
        Log.d(TAG, "captured key=" + event.getKeyCode() + " scan=" + scan + " as " + code);
        heard.onCaptured(code, scan);
        return true;
    }
}
