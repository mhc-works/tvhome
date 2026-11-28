"""The pop-up menus share one calm look: an opaque panel with a hairline, rows that sit inside it, the three text
roles of the design scale (values/design_scale.xml).

Reads the layouts and drawables as the TV draws them and checks the result, not how the files are built.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "launcher/app/src/main/res"
ANDROID = "{http://schemas.android.com/apk/res/android}"
PANELS = ["popup_card_menu", "popup_inputs", "popup_notifications", "popup_cards"]
ROWS = ["item_popup", "item_input", "item_notification", "item_card_row"]
LAYOUTS = PANELS + ROWS + ["dialog_card_prompt"]
ROW_BACKGROUNDS = ["popup_item_bg", "input_row_bg"]
PANEL = "@drawable/popup_panel"
TEXT_ROLE = r"@color/text_(primary|secondary|muted)"


def parse_res(rel):
    return ET.parse(RES / rel).getroot()


def android(el, name, default=None):
    return el.get(ANDROID + name, default)


def layout_files(name):
    """Every variant of a layout (layout/ and any qualified variant): each one is drawn on some TV."""
    return sorted(RES.glob(f"layout*/{name}.xml"))


def layout_elements(names):
    for name in names:
        for path in layout_files(name):
            for el in ET.parse(path).getroot().iter():
                yield f"{path.parent.name}/{name}", el


DIMENS = {f"@dimen/{d.get('name')}": d.text.strip() for path in sorted(RES.glob("values/*.xml"))
          for d in ET.parse(path).getroot().iter("dimen")}


def size(value):
    """The number of a dp or sp value such as '12dp', or of a @dimen/ that holds one, else None."""
    value = DIMENS.get(value, value)
    m = re.fullmatch(r"(-?[\d.]+)(?:dp|sp)", value or "")
    return float(m.group(1)) if m else None


def is_spacing(name):
    return name.startswith(("layout_margin", "padding")) or name == "lineSpacingExtra"


def alpha(color):
    """The alpha byte of an #AARRGGBB colour."""
    return int(color[1:3], 16)


class PopupResources(unittest.TestCase):
    def test_every_panel_draws_the_shared_surface(self):
        for name in PANELS + ["dialog_card_prompt"]:
            self.assertEqual(android(parse_res(f"layout/{name}.xml"), "background"), PANEL, name)

    def test_panels_are_opaque_with_a_faint_white_hairline(self):
        # popup_panel: the pop-up menus; side_panel: the same menus as a side panel along the screen edge.
        colors = {c.get("name"): c.text for c in parse_res("values/colors.xml").iter("color")}

        def color(value):
            return colors[value.removeprefix("@color/")] if value.startswith("@color/") else value

        for name in ["popup_panel", "side_panel"]:
            bg = parse_res(f"drawable/{name}.xml")
            self.assertEqual(alpha(color(android(bg.find("solid"), "color"))), 0xFF, f"{name} must be opaque")
            stroke = bg.find("stroke")
            self.assertIsNotNone(stroke, f"{name} needs a hairline instead of a shadow")
            self.assertEqual(size(android(stroke, "width")), 1)
            line = color(android(stroke, "color"))
            self.assertEqual(line[3:].upper(), "FFFFFF", f"{name}: the hairline is white")
            self.assertAlmostEqual(alpha(line) / 255, 0.08, delta=0.02)

    def test_no_pop_up_casts_a_shadow(self):
        for name, el in layout_elements(LAYOUTS):
            self.assertIsNone(android(el, "elevation"), f"{name} has an elevation")

    def test_all_panels_pad_the_same(self):
        pads = {name: android(parse_res(f"layout/{name}.xml"), "padding") for name in PANELS}
        self.assertEqual(len(set(pads.values())), 1, pads)

    def test_row_corners_sit_concentric_inside_the_panel(self):
        panel = size(android(parse_res("drawable/popup_panel.xml").find("corners"), "radius"))
        pad = size(android(parse_res(f"layout/{PANELS[0]}.xml"), "padding"))  # the same in every panel, see above
        # Concentric corners: the row radius is the panel radius minus the gap between them (at least 4dp).
        for name in ROW_BACKGROUNDS:
            for corners in parse_res(f"drawable/{name}.xml").iter("corners"):
                radius = size(android(corners, "radius"))
                self.assertLess(radius, panel, name)
                self.assertEqual(radius, max(panel - pad, 4), name)

    def test_all_rows_are_one_height(self):
        def height(row):  # a row that wraps its text grows from its minimum height
            h = android(row, "layout_height")
            return android(row, "minHeight") if h == "wrap_content" else h

        heights = {path.name: height(ET.parse(path).getroot()) for name in ROWS for path in layout_files(name)}
        self.assertEqual(len(set(heights.values())), 1, heights)

    def test_sizes_are_on_the_4_grid(self):
        for name, el in layout_elements(LAYOUTS):
            for attr, value in el.attrib.items():
                key = attr.replace(ANDROID, "")
                dp = size(value) if value.endswith("dp") or is_spacing(key) else None
                if dp is not None:
                    self.assertEqual(dp % 4, 0, f"{name} {key}={value}")

    def test_no_all_caps_and_no_tracking_on_small_text(self):
        for name, el in layout_elements(LAYOUTS):
            self.assertNotEqual(android(el, "textAllCaps"), "true", name)
            text_size = size(android(el, "textSize"))
            if text_size is not None and text_size <= 16:
                self.assertLessEqual(float(android(el, "letterSpacing", "0")), 0, f"{name} spaces small text")

    def test_text_uses_the_three_roles(self):
        """A text colour is a role, or a focus-pill selector whose unfocused colour is a role."""
        colors = {c.get("name") for c in parse_res("values/design_scale.xml").iter("color")}
        self.assertTrue({"text_primary", "text_secondary", "text_muted"} <= colors)
        for name, el in layout_elements(LAYOUTS):
            value = android(el, "textColor")
            if not value:
                continue
            if value.startswith("@drawable/"):
                selector = parse_res(f"drawable/{value.removeprefix('@drawable/')}.xml")
                unfocused = [android(i, "color") for i in selector.iter("item") if android(i, "state_focused") is None]
                self.assertEqual(len(unfocused), 1, value)
                value = unfocused[0]
            self.assertRegex(value, f"^{TEXT_ROLE}$", name)


if __name__ == "__main__":
    unittest.main()
