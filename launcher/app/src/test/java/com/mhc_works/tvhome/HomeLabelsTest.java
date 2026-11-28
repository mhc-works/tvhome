package com.mhc_works.tvhome;

import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;

/** The names Home shows in every language, so no English label sits between translated ones. */
public class HomeLabelsTest {
    private static final File RES = new File("src/main/res");

    /** The tabs, the header icons' names, the Home rows and the TV tab's two sections. */
    private static final String[] LABELS = {"tab_home", "tab_apps", "tab_tv", "search", "inputs", "wifi",
            "notifications", "settings", "row_watching", "row_watchlist", "row_recent", "row_recommended", "row_tv",
            "tv_channels"};

    private static Set<String> names(File strings) {
        Set<String> names = new HashSet<>();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            NodeList nodes = factory.newDocumentBuilder().parse(strings).getElementsByTagName("string");
            for (int i = 0; i < nodes.getLength(); i++) names.add(((Element) nodes.item(i)).getAttribute("name"));
        } catch (Exception e) {
            throw new AssertionError("cannot read " + strings, e);
        }
        return names;
    }

    @Test public void everyShippedLanguageNamesTheTabsHeaderAndRows() {
        List<String> missing = new ArrayList<>();
        for (File dir : RES.listFiles((d, name) -> name.startsWith("values-"))) {
            File strings = new File(dir, "strings.xml");
            if (!strings.exists()) continue;
            String qualifier = dir.getName();
            Set<String> names = names(strings);
            for (String label : LABELS) {
                if (!names.contains(label)) missing.add(qualifier + ": " + label);
            }
        }
        assertTrue(String.join("\n", missing), missing.isEmpty());
    }
}
