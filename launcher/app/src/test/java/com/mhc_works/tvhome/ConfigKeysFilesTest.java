package com.mhc_works.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The table against the files that must agree with it: res/values/config.xml and themes/README.md's Keys table. */
public class ConfigKeysFilesTest {
    private static final File CONFIG_XML = new File("src/main/res/values/config.xml");
    private static final File THEMES_README = new File("../../themes/README.md");
    /** config.xml lines a build sets that are no Schlüssel; docs/sky.md documents them (no theme moves the sun). */
    private static final Set<String> NOT_KEYS = new TreeSet<>(Arrays.asList("latitude", "longitude"));
    /** Rows of the Keys table that are no Schlüssel: the tools' own TV file, and API keys (InternetKeys). */
    private static final Set<String> NOT_IN_TABLE = new TreeSet<>(Arrays.asList("tv_host", "channels", "tmdb_api_key"));
    private static final Map<String, String> TAG = new HashMap<>();

    static {
        TAG.put("BOOL", "bool");
        TAG.put("INT", "integer");
        TAG.put("STRING", "string");
        TAG.put("OBJECT", "string");
        TAG.put("STRINGS", "string-array");
        TAG.put("INTS", "integer-array");
    }

    /** name -> element, for every resource in config.xml. */
    static Map<String, Element> resources() throws Exception {
        NodeList nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(CONFIG_XML)
                .getDocumentElement().getChildNodes();
        Map<String, Element> out = new HashMap<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node n = nodes.item(i);
            if (n instanceof Element) out.put(((Element) n).getAttribute("name"), (Element) n);
        }
        return out;
    }

    /** The config.xml Schicht as Config#xmlLayer builds it on the TV, read from the source file. */
    static JSONObject xmlLayer() throws Exception {
        Map<String, Element> res = resources();
        JSONObject out = new JSONObject();
        for (ConfigKey<?> key : ConfigKeys.all()) {
            Element e = res.get(key.name);
            if (key.xmlRes == 0 || e == null) continue;
            String text = e.getTextContent().trim();
            switch (key.shape) {
                case BOOL: out.put(key.name, Boolean.parseBoolean(text)); break;
                case INT: out.put(key.name, Integer.parseInt(text)); break;
                case STRINGS:
                case INTS:
                    JSONArray a = new JSONArray();
                    NodeList items = e.getElementsByTagName("item");
                    for (int i = 0; i < items.getLength(); i++) {
                        String item = items.item(i).getTextContent().trim();
                        if (key.shape == ConfigKey.Shape.INTS) a.put(Integer.parseInt(item));
                        else a.put(item);
                    }
                    out.put(key.name, a);
                    break;
                default: out.put(key.name, text);
            }
        }
        return out;
    }

    /** The keys the first cell of each row of the '## Keys' table names. */
    private static Set<String> readmeKeys() throws Exception {
        Set<String> out = new TreeSet<>();
        boolean on = false;
        Pattern key = Pattern.compile("`([a-z][a-z0-9_]*)`");
        for (String line : Files.readAllLines(THEMES_README.toPath(), StandardCharsets.UTF_8)) {
            if (line.startsWith("## ")) on = line.trim().equals("## Keys");
            if (!on || !line.startsWith("| `")) continue;
            Matcher m = key.matcher(line.split("\\|")[1]);
            while (m.find()) out.add(m.group(1));
        }
        return out;
    }

    @Test public void everyKeyConfigXmlSetsHasItsDefaultThereWithTheRightType() throws Exception {
        Map<String, Element> res = resources();
        for (ConfigKey<?> key : ConfigKeys.all()) {
            if (key.xmlRes == 0) continue;
            Element e = res.get(key.name);
            assertTrue(key.name + " has no default in config.xml", e != null);
            assertEquals(key.name + " has another type in config.xml", TAG.get(key.shape.name()), e.getTagName());
        }
    }

    @Test public void everySettingInConfigXmlIsATableEntry() throws Exception {
        List<String> missing = new ArrayList<>();
        for (String name : resources().keySet()) {
            ConfigKey<?> key = ConfigKeys.named(name);
            if (!NOT_KEYS.contains(name) && (key == null || key.xmlRes == 0)) missing.add(name);
        }
        assertEquals("config.xml settings without a ConfigKeys entry", new ArrayList<String>(), missing);
    }

    @Test public void everyKeyATvOrThemeSetsHasItsReadmeRowAndTheReverse() throws Exception {
        Set<String> rows = readmeKeys();
        assertTrue("the Keys table moved or lost its rows", rows.size() > 60);
        Set<String> settable = new TreeSet<>();
        for (ConfigKey<?> key : ConfigKeys.all()) {
            // A key only the viewer sets is documented by Launcher settings, not by the theme guide.
            if (key.allowedIn(ConfigKey.XML) || key.allowedIn(ConfigKey.PROFILE) || key.allowedIn(ConfigKey.THEME)) {
                settable.add(key.name);
            }
        }
        Set<String> noRow = new TreeSet<>(settable);
        noRow.removeAll(rows);
        assertEquals("keys without a row in themes/README.md", new TreeSet<String>(), noRow);
        Set<String> noKey = new TreeSet<>(rows);
        noKey.removeAll(settable);
        noKey.removeAll(NOT_IN_TABLE);
        assertEquals("themes/README.md rows without a ConfigKeys entry", new TreeSet<String>(), noKey);
    }

    @Test public void aConfigXmlOnlyRowIsAKeyNoThemeCanSet() throws Exception {
        for (String line : Files.readAllLines(THEMES_README.toPath(), StandardCharsets.UTF_8)) {
            if (!line.startsWith("| `") || !line.split("\\|")[2].contains("`config.xml` only")) continue;
            Matcher m = Pattern.compile("`([a-z][a-z0-9_]*)`").matcher(line.split("\\|")[1]);
            while (m.find()) {
                ConfigKey<?> key = ConfigKeys.named(m.group(1));
                assertTrue(m.group(1) + " says config.xml only", key != null && !key.allowedIn(ConfigKey.THEME)
                        && !key.allowedIn(ConfigKey.PROFILE) && !key.allowedIn(ConfigKey.VIEWER));
            }
        }
    }

    @Test public void theSkysPlaceIsNoKey() {
        // docs/sky.md: the place is a build setting; a theme, profile or viewer cannot move the sun.
        for (String name : NOT_KEYS) assertTrue(name + " is a key now", ConfigKeys.named(name) == null);
    }

    @Test public void theFilesAreWhereTheTestLooks() throws Exception {
        // A test that reads nothing passes for any table.
        assertTrue(resources().size() > 50);
        assertTrue(xmlLayer().has("dock_apps"));
    }
}
