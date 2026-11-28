"""The Launcher-Einstellungen take every colour from one named resource file, and those names match the spec.

docs/settings-layout-spec.md lists the measured colours with the resource that carries each one. The settings layouts
and drawables refer to those names and hold no hex colours of their own, so a colour changes in one place.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "launcher/app/src/main/res"
SPEC = ROOT / "docs/settings-layout-spec.md"
COLOURS = RES / "values/colors_settings.xml"
LAYOUTS = ["activity_settings_page", "item_setting", "item_category"]
DRAWABLES = ["category_icon_bg", "category_icon_tint", "row_title", "row_summary", "settings_choice_bg",
             "switch_thumb", "switch_track"]
HEX = re.compile(r"#[0-9A-Fa-f]{3,8}\b")


def spec_colours():
    """(what, hex, resource name) for every value of the spec's colour table."""
    text = SPEC.read_text(encoding="utf-8")
    table = text.split("## Colours", 1)[1].split("\n## ", 1)[0]
    rows = [line for line in table.splitlines() if line.startswith("|")][2:]
    found = []
    for row in rows:
        cells = [c.strip() for c in row.strip("|").split("|")]
        values = re.findall(r"`(#[0-9A-Fa-f]{6})`", cells[1])
        names = re.findall(r"`@color/(\w+)`", cells[2]) if len(cells) > 2 else []
        if len(values) != len(names):
            raise AssertionError(f"spec row {cells[0]!r}: {len(values)} colours but {len(names)} resources")
        found += [(cells[0], v, n) for v, n in zip(values, names)]
    return found


def named_colours():
    """Every <color> in the settings colour file as (name, #AARRGGBB), in file order."""
    return [(c.get("name"), c.text.strip().upper()) for c in ET.parse(COLOURS).getroot().iter("color")]


def settings_files():
    for name in LAYOUTS:
        yield from sorted(RES.glob(f"layout*/{name}.xml"))
    for name in DRAWABLES:
        yield from sorted(RES.glob(f"drawable*/{name}.xml"))


class SettingsColours(unittest.TestCase):
    def test_the_spec_table_has_every_measured_colour(self):
        self.assertEqual(len(spec_colours()), 13)

    def test_every_spec_colour_is_named_exactly_once_with_its_value(self):
        named = named_colours()
        names = [n for n, _ in named]
        for what, value, name in spec_colours():
            with self.subTest(what=what, name=name):
                self.assertEqual(names.count(name), 1, f"{name} is not named exactly once")
                self.assertEqual(dict(named)[name], "#FF" + value[1:].upper())
        spec_names = [n for _, _, n in spec_colours()]
        self.assertEqual(len(spec_names), len(set(spec_names)), "two spec values share one resource")

    def test_settings_layouts_and_drawables_hold_no_hex_colours(self):
        files = list(settings_files())
        self.assertEqual(len(files), len(LAYOUTS) + len(DRAWABLES))
        for path in files:
            with self.subTest(file=f"{path.parent.name}/{path.name}"):
                self.assertEqual(HEX.findall(path.read_text(encoding="utf-8")), [])


if __name__ == "__main__":
    unittest.main()
