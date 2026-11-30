package com.mhc_works.tvhome;

import org.json.JSONObject;
import org.junit.Test;

import java.io.FileInputStream;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DeviceProfileTest {
    private static final String PROFILE_DIR = "src/main/assets/profiles/";

    private static JSONObject profileOf(String model) {
        return Config.profile(model, name -> new FileInputStream(PROFILE_DIR + name));
    }

    @Test public void theModelNameChoosesTheProfileFile() {
        assertEquals("philips_google_tv_ta5.json", Config.profileFileName("Philips Google TV TA5"));
        assertEquals("ai_pont_de.json", Config.profileFileName("AI PONT DE"));
        assertNull(Config.profileFileName(null));
        assertNull(Config.profileFileName("  "));
    }

    @Test public void theTa5ProfileHoldsWhatOnlyThePhilipsHas() throws Exception {
        JSONObject profile = profileOf("Philips Google TV TA5");
        assertEquals("org.droidtv.playtv", profile.getString("live_tv_package"));
        assertTrue(profile.getJSONArray("hidden_apps").toString().contains("org.droidtv.demome"));
        assertTrue(profile.getJSONArray("app_keys").toString().contains("scan:772:com.netflix.ninja"));
    }

    @Test public void thePeaqProfileNamesTheMediaTekLiveTvApp() throws Exception {
        JSONObject profile = profileOf("AI PONT DE");
        assertEquals("com.mediatek.wwtv.tvcenter", profile.getString("live_tv_package"));
        assertEquals(580, profile.getInt("app_button_scancode"));
    }

    @Test public void anUnknownModelHasNoProfile() {
        assertNull(profileOf("Some Other TV"));
        assertNull(profileOf(null));
    }

    @Test public void inputSourcesComeFromJsonOrKeepTheFallback() throws Exception {
        String[] fallback = {"HW1=1"};
        assertEquals(Arrays.asList("HW5=23", "HW8=-"), Arrays.asList(Config.inputSources(
                new JSONObject("{\"input_sources\": [\"HW5=23\", \"HW8=-\"]}"), fallback)));
        assertEquals(Arrays.asList(fallback), Arrays.asList(Config.inputSources(new JSONObject("{}"), fallback)));
        assertEquals(Arrays.asList(fallback), Arrays.asList(Config.inputSources(null, fallback)));
    }

    @Test public void theShippedButtonsAreThoseOfTheProfileNotOfConfigXml() throws Exception {
        List<String> xml = Arrays.asList("scan:1:apps");
        JSONObject ta5 = new JSONObject("{\"app_keys\": [\"scan:772:com.netflix.ninja\"]}");
        assertEquals(Arrays.asList("scan:772:com.netflix.ninja"), Config.shippedAppKeys(ta5, xml));
        assertEquals(xml, Config.shippedAppKeys(new JSONObject("{}"), xml));
        assertEquals(xml, Config.shippedAppKeys(null, xml));
    }

    @Test public void theProfileLiesUnderTheThemeAndTheTvsChoice() throws Exception {
        JSONObject profile = new JSONObject("{\"live_tv_package\": \"a\", \"columns\": 5}");
        JSONObject theme = new JSONObject("{\"columns\": 6}");
        JSONObject merged = Config.overlay(profile, theme);
        assertEquals("a", merged.getString("live_tv_package"));
        assertEquals(6, merged.getInt("columns"));
    }
}
