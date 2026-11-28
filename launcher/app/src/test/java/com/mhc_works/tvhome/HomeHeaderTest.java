package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;

/** The Home header in both layout folders: the clock and the spacing of the round icons. */
public class HomeHeaderTest {
    private static final File RES = new File("src/main/res");
    private static final String[] LAYOUTS = {"layout/activity_main.xml"};

    private static Element root(String path) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            return factory.newDocumentBuilder().parse(new File(RES, path)).getDocumentElement();
        } catch (Exception e) {
            throw new AssertionError("cannot read " + path, e);
        }
    }

    private static Element byId(Element root, String id) {
        NodeList all = root.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            Element e = (Element) all.item(i);
            if (("@+id/" + id).equals(e.getAttribute("android:id"))) return e;
        }
        throw new AssertionError("no view " + id);
    }

    /** Tabular figures: every digit is as wide as the others, so the clock does not change width each minute. */
    @Test public void theClockHasTabularFigures() {
        for (String path : LAYOUTS) {
            assertEquals(path, "tnum", byId(root(path), "clock").getAttribute("android:fontFeatureSettings"));
        }
    }

    /** Every dimen in values/, by name. */
    private static Map<String, String> dimens() {
        Map<String, String> dimens = new HashMap<>();
        for (File file : new File(RES, "values").listFiles((dir, name) -> name.endsWith(".xml"))) {
            NodeList nodes = root("values/" + file.getName()).getElementsByTagName("dimen");
            for (int i = 0; i < nodes.getLength(); i++) {
                Element e = (Element) nodes.item(i);
                dimens.put("@dimen/" + e.getAttribute("name"), e.getTextContent().trim());
            }
        }
        return dimens;
    }

    /** The HeaderIcon style's attributes, by name. */
    private static Map<String, String> headerIcon() {
        Map<String, String> items = new HashMap<>();
        NodeList styles = root("values/styles.xml").getElementsByTagName("style");
        for (int i = 0; i < styles.getLength(); i++) {
            Element style = (Element) styles.item(i);
            if (!style.getAttribute("name").equals("HeaderIcon")) continue;
            NodeList list = style.getElementsByTagName("item");
            for (int j = 0; j < list.getLength(); j++) {
                Element item = (Element) list.item(j);
                items.put(item.getAttribute("name"), item.getTextContent().trim());
            }
        }
        return items;
    }

    /** One attribute of a header view in dp: its own value, else the HeaderIcon style's, else 0. */
    private static float dp(Element view, String name, Map<String, String> icon, Map<String, String> dimens) {
        String value = view.getAttribute(name);
        if (value.isEmpty() && view.getAttribute("style").equals("@style/HeaderIcon")) value = icon.get(name);
        if (value == null || value.isEmpty()) return 0;
        for (int depth = 0; depth < 8 && dimens.containsKey(value); depth++) value = dimens.get(value);
        return Float.parseFloat(value.replace("dp", ""));
    }

    /**
     * Unfocused, a round icon is bare, so what the eye measures is the space from one glyph to the next: the
     * padding and margins between them. It is the same between every two icons and between an icon and the clock.
     */
    @Test public void theHeaderIconsAreEvenlySpaced() {
        Map<String, String> icon = headerIcon();
        Map<String, String> dimens = dimens();
        for (String path : LAYOUTS) {
            List<Element> items = new ArrayList<>();
            NodeList children = byId(root(path), "header").getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                if (!(children.item(i) instanceof Element)) continue;
                Element child = (Element) children.item(i);
                if (child.getAttribute("style").equals("@style/HeaderIcon")
                        || child.getAttribute("android:id").equals("@+id/clockBlock")) {
                    items.add(child);
                }
            }
            assertEquals(path, 5, items.size());
            List<Float> gaps = new ArrayList<>();
            for (int i = 1; i < items.size(); i++) {
                Element a = items.get(i - 1);
                Element b = items.get(i);
                gaps.add(dp(a, "android:layout_marginEnd", icon, dimens) + dp(a, "android:paddingEnd", icon, dimens)
                        + dp(b, "android:layout_marginStart", icon, dimens)
                        + dp(b, "android:paddingStart", icon, dimens));
            }
            for (float gap : gaps) assertEquals(path + " " + gaps, gaps.get(0), gap, 0.01f);
        }
    }
}
