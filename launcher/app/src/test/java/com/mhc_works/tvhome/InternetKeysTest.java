package com.mhc_works.tvhome;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.*;

/** Which key a source uses, when it is asked at all, and how a key is shown; no network. */
public class InternetKeysTest {
    @Test public void aKeyFromTheAppWinsOverTheThemes() {
        assertEquals("app", InternetKeys.choose("app", "theme"));
        assertEquals("app", InternetKeys.choose("  app ", "theme"));
    }

    @Test public void theThemesKeyStillWorksWithNoAppKey() {
        assertEquals("theme", InternetKeys.choose(null, "theme"));
    }

    @Test public void anEmptyAppKeyIsNoStateJustNoKey() {
        assertEquals("theme", InternetKeys.choose("", "theme"));
        assertEquals("theme", InternetKeys.choose("   ", " theme "));
    }

    @Test public void noKeyAnywhereIsNull() {
        assertNull(InternetKeys.choose(null, null));
        assertNull(InternetKeys.choose("", "  "));
        assertNull(InternetKeys.choose(null, "  "));
    }

    @Test public void aSourceIsAskedOnlyWithItsSwitchOnAndItsKeyIfItNeedsOne() {
        assertTrue(InternetKeys.asks(true, true, "k"));
        assertFalse(InternetKeys.asks(true, true, null));
        assertTrue(InternetKeys.asks(true, false, null));
        // Off means no request, key or no key.
        assertFalse(InternetKeys.asks(false, true, "k"));
        assertFalse(InternetKeys.asks(false, false, null));
    }

    @Test public void aMaskedKeyShowsItsLastFourCharactersOnly() {
        assertEquals("••••abcd", InternetKeys.mask("0123456789abcd"));
        assertEquals("••••2345", InternetKeys.mask("12345"));
        assertEquals("••••", InternetKeys.mask("1234"));
        assertEquals("••••", InternetKeys.mask("ab"));
        assertEquals("", InternetKeys.mask(null));
        assertFalse(InternetKeys.mask("0123456789abcd").contains("0123"));
    }

    @Test public void theKeysNeverReachTheExport() throws Exception {
        JSONObject root = UserSettings.decode("");
        root.getJSONObject("config").put(InternetKeys.OMDB, "OMDBSECRET").put(InternetKeys.TMDB, "TMDBSECRET")
                .put("columns", 5);
        String text = SettingsBackup.export(root, Map.of());
        assertFalse(text.contains("OMDBSECRET"));
        assertFalse(text.contains("TMDBSECRET"));
        assertFalse(text.contains(InternetKeys.OMDB));
        assertTrue(text.contains("columns"));
        // And an import carrying one is refused, not applied.
        String sneaked = new JSONObject(text).put("config", new JSONObject().put(InternetKeys.OMDB, "x")).toString();
        assertFalse(SettingsBackup.parse(sneaked).config.has(InternetKeys.OMDB));
    }
}
