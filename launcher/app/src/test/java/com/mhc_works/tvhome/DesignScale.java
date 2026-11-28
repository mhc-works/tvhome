package com.mhc_works.tvhome;

import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * The design scale read from values/: text colours ({@code text_*}), text sizes ({@code text_size_*}) and radii
 * ({@code radius_*}), with a check that reports every value in a resource file that is not on it. A shape's stroke
 * width is a hairline, not spacing, and is not checked.
 */
final class DesignScale {
    final Set<String> textColors = new HashSet<>();
    final Set<Float> textSizes = new HashSet<>();
    final Set<Float> radii = new HashSet<>();
    private final Map<String, String> values = new HashMap<>();

    private DesignScale() {}

    /** Reads every color and dimen in res/values/, and picks the scale out of them by name. */
    static DesignScale load(File res) {
        DesignScale scale = new DesignScale();
        File[] files = new File(res, "values").listFiles((dir, name) -> name.endsWith(".xml"));
        for (File file : files) {
            Element root = parse(read(file));
            for (String tag : new String[] {"color", "dimen"}) {
                NodeList nodes = root.getElementsByTagName(tag);
                for (int i = 0; i < nodes.getLength(); i++) {
                    Element e = (Element) nodes.item(i);
                    scale.values.put("@" + tag + "/" + e.getAttribute("name"), e.getTextContent().trim());
                }
            }
        }
        for (Map.Entry<String, String> entry : scale.values.entrySet()) {
            String key = entry.getKey();
            String value = scale.resolve(entry.getValue());
            if (key.startsWith("@color/text_")) scale.textColors.add(value.toUpperCase(Locale.ROOT));
            else if (key.startsWith("@dimen/text_size_")) scale.textSizes.add(number(value));
            else if (key.startsWith("@dimen/radius_")) scale.radii.add(number(value));
        }
        return scale;
    }

    /**
     * This scale with the colours named {@code @color/<prefix>*} also allowed as text colours: for a screen that
     * keeps a measured palette of its own, such as the Launcher-Einstellungen ({@code settings_}).
     */
    DesignScale withTextColours(String prefix) {
        DesignScale scale = new DesignScale();
        scale.values.putAll(values);
        scale.textColors.addAll(textColors);
        scale.textSizes.addAll(textSizes);
        scale.radii.addAll(radii);
        for (String key : values.keySet()) {
            if (key.startsWith("@color/" + prefix)) scale.textColors.add(resolve(key).toUpperCase(Locale.ROOT));
        }
        return scale;
    }

    /** The values in a resource file that are off the scale; for styles.xml only the named styles count. */
    List<String> violations(File file, String... styles) {
        return violations(file.getPath(), read(file), styles);
    }

    List<String> violations(String label, String xml, String... styles) {
        List<String> found = new ArrayList<>();
        Element root = parse(xml);
        if (styles.length > 0) {
            NodeList list = root.getElementsByTagName("style");
            Set<String> wanted = withParents(list, styles);
            for (int i = 0; i < list.getLength(); i++) {
                Element style = (Element) list.item(i);
                if (!wanted.contains(style.getAttribute("name"))) continue;
                NodeList items = style.getElementsByTagName("item");
                for (int j = 0; j < items.getLength(); j++) {
                    Element item = (Element) items.item(j);
                    String name = item.getAttribute("name").replace("android:", "");
                    check(label + " " + style.getAttribute("name"), "style", name, item.getTextContent().trim(),
                            found);
                }
            }
            return found;
        }
        walk(label, root, found);
        return found;
    }

    /** The named styles and every style they inherit from in the same file, by parent or by a dotted name. */
    private static Set<String> withParents(NodeList list, String... styles) {
        Map<String, String> parents = new HashMap<>();
        for (int i = 0; i < list.getLength(); i++) {
            Element style = (Element) list.item(i);
            String name = style.getAttribute("name");
            String parent = style.getAttribute("parent").replace("@style/", "");
            if (parent.isEmpty() && name.contains(".")) parent = name.substring(0, name.lastIndexOf('.'));
            parents.put(name, parent);
        }
        Set<String> wanted = new HashSet<>();
        for (String name : styles) {
            String s = name;
            while (s != null && !s.isEmpty() && wanted.add(s)) s = parents.get(s);
        }
        return wanted;
    }

    private void walk(String label, Element e, List<String> found) {
        if (e.getTagName().equals("dimen")) check(label, "dimen", "dimen", e.getTextContent().trim(), found);
        NamedNodeMap attributes = e.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node a = attributes.item(i);
            if (!a.getNodeName().startsWith("android:")) continue;
            String raw = a.getNodeValue().trim();
            if (e.getTagName().equals("corners")) raw = outerEdge(e, raw);
            check(label, e.getTagName(), a.getNodeName().substring(8), raw, found);
        }
        NodeList children = e.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element) walk(label, (Element) children.item(i), found);
        }
    }

    /**
     * A corner radius of a shape with a stroke, measured at the stroke's outer edge: the stroke is centred on the
     * shape's edge, so a 4dp ring that rounds at 10dp fills a 12dp card's corners exactly. A hairline (under 2dp,
     * such as a pop-up's 1dp border) is the shape's own outline, not a ring, so its radius is read as written.
     */
    private String outerEdge(Element corners, String raw) {
        NodeList strokes = ((Element) corners.getParentNode()).getElementsByTagName("stroke");
        if (strokes.getLength() == 0) return raw;
        String width = resolve(((Element) strokes.item(0)).getAttribute("android:width").trim());
        String radius = resolve(raw);
        if (!width.endsWith("dp") || !radius.endsWith("dp") || number(width) < 2) return raw;
        float edge = number(radius) + number(width) / 2;
        return (edge == Math.round(edge) ? String.valueOf(Math.round(edge)) : String.valueOf(edge)) + "dp";
    }

    /** One value: a text colour is a role, a text size a step, a radius from the set, any other dp on 4dp. */
    private void check(String where, String tag, String name, String raw, List<String> found) {
        if (raw.startsWith("@drawable/") || raw.startsWith("@android:") || raw.startsWith("?")) return;
        String value = resolve(raw);
        boolean ok = true;
        if (tag.equals("stroke") && name.equals("width")) return; // a hairline, not spacing
        if (name.equals("textColor") || (tag.equals("item") && name.equals("color"))) {
            ok = textColors.contains(value.toUpperCase(Locale.ROOT));
        } else if (name.equals("textSize")) {
            ok = textSizes.contains(number(value));
        } else if (name.equals("radius") || (name.endsWith("Radius") && !name.equals("shadowRadius"))) {
            ok = radii.contains(number(value));
        } else if (value.endsWith("dp")) {
            ok = number(value) % 4 == 0;
        }
        if (!ok) found.add(where + ": " + name + "=" + raw + " is off the design scale");
    }

    private String resolve(String raw) {
        String value = raw;
        for (int depth = 0; depth < 8 && values.containsKey(value); depth++) value = values.get(value);
        return value;
    }

    private static float number(String value) {
        return Float.parseFloat(value.replaceAll("[a-z]+$", ""));
    }

    private static String read(File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError("cannot read " + file, e);
        }
    }

    private static Element parse(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            return factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
        } catch (Exception e) {
            throw new AssertionError("not XML: " + e.getMessage(), e);
        }
    }
}
