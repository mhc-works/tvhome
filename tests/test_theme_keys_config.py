"""The Keys table in themes/README.md: the settings_fallback_components row, and the table's shape.

Which keys the table must list is the settings table's business: ConfigKeysFilesTest (JUnit) checks every
ConfigKeys entry against config.xml and this table, and the reverse, so no test here greps Java for names.

What stays here is what that test cannot see. `settings_fallback_components`, the list SystemSettings.java
walks when nothing usable answers the standard Settings action, has a row that says why: the three vendor
screens it ships with, the `CTSDummy` stub Fire OS resolves the action to, and that a package named here also
has to be in the launcher's `<queries>`, so a fourth set needs a build rather than a theme push.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
README = ROOT / "themes" / "README.md"
CONFIG_XML = ROOT / "launcher" / "app" / "src" / "main" / "res" / "values" / "config.xml"
MANIFEST = ROOT / "launcher" / "app" / "src" / "main" / "AndroidManifest.xml"
SYSTEM_SETTINGS = ROOT / "launcher" / "app" / "src" / "main" / "java" / "com" / "mhc_works" / "tvhome" / \
    "SystemSettings.java"

# A key is lowercase to stay readable next to `config.xml`; `app_keys` qualifies, a backticked value such
# as `false` or `#RRGGBB` does not.
KEY = re.compile(r"`([a-z][a-z0-9_]*)`")
FALLBACK_ITEM = re.compile(r"<item>([^<]+)</item>")
QUERIES_PACKAGE = re.compile(r'<package\s+android:name="([^"]+)"')


def keys_section(body):
    """The lines of the '## Keys' section, up to the next '## ' heading (the table lives here)."""
    lines = body.split("\n")
    start = next((i for i, line in enumerate(lines) if line.strip() == "## Keys"), None)
    if start is None:
        return []
    end = next((i for i in range(start + 1, len(lines)) if lines[i].startswith("## ")), len(lines))
    return lines[start + 1:end]


def table_rows(section):
    """The body rows of the first table in the section: no header, no '|---|' separator, no blanks."""
    rows, seen_header = [], False
    for line in section:
        if not line.startswith("|"):
            if seen_header:
                break            # the table ended; a second table in the section is not this one
            continue
        cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
        if not seen_header:
            seen_header = True   # the header row itself
            continue
        if all(set(cell) <= set("-: ") and cell for cell in cells):
            continue             # the |---|---| separator
        rows.append(line)
    return rows


def table_keys(text):
    """key -> its row, from the first cell of each body row (the meaning cell names other keys)."""
    found = {}
    for row in table_rows(keys_section(text)):
        first = row.strip().strip("|").split("|")[0]
        for key in KEY.findall(first):
            found[key] = row
    return found


def cell(row, i):
    cells = [c.strip() for c in row.strip().strip("|").split("|")]
    return cells[i] if len(cells) > i else ""


class KeysTableTest(unittest.TestCase):
    def setUp(self):
        self.text = README.read_text(encoding="utf-8")
        self.config = CONFIG_XML.read_text(encoding="utf-8")

    def test_the_table_is_there(self):
        self.assertGreaterEqual(len(table_keys(self.text)), 60,
                                "the Keys table moved or lost its rows: is the parser still right?")

    def test_settings_fallback_components_has_its_row(self):
        row = table_keys(self.text).get("settings_fallback_components", "")
        self.assertTrue(row, "the Keys table has no settings_fallback_components row")
        self.assertIn("config.xml", cell(row, 1), "the row has to say the key is config.xml only")
        for fact in ("CTSDummy", "<queries>", "package/activity"):
            with self.subTest(fact=fact):
                self.assertIn(fact, cell(row, 2), f"the row does not state {fact}")

    def test_the_row_survives_a_change_in_the_code(self):
        # The row describes what SystemSettings.java does with the list; if that moves, the row has to move too.
        code = SYSTEM_SETTINGS.read_text(encoding="utf-8")
        self.assertIn('"CTSDummy"', code, "the CTSDummy skip is gone from SystemSettings.java: the row "
                                         "still claims Fire OS's stub counts as missing")

    def test_the_fallback_entries_are_visible_to_the_launcher(self):
        # config.xml asks for it: a vendor screen whose package is not in <queries> is never found on
        # Android 11, so a new entry that forgets the manifest line would silently do nothing.
        block = re.search(r'<string-array name="settings_fallback_components".*?</string-array>',
                          self.config, re.S)
        array = block.group(0) if block else ""
        self.assertTrue(array, "settings_fallback_components is not a string-array in config.xml")
        items = [item.strip() for item in FALLBACK_ITEM.findall(array)]
        self.assertTrue(items, "settings_fallback_components has no entries left")
        visible = set(QUERIES_PACKAGE.findall(MANIFEST.read_text(encoding="utf-8")))
        for item in items:
            with self.subTest(item=item):
                self.assertIn("/", item, "an entry is not package/activity")
                package = item.split("/")[0]
                self.assertIn(package, visible,
                              f"`{package}` is a settings fallback but not in the manifest's <queries>: "
                              f"package visibility hides it, so the fallback can never match")


class CheckerTest(unittest.TestCase):
    """The parser against small inputs: a parser that finds nothing passes for any table."""

    HEADER = "| Key | Type | Meaning |\n|---|---|---|\n"

    def test_a_table_that_is_not_there_reads_as_no_keys(self):
        body = "## Wallpapers\n\n| `dock_row` | bool | not this table |\n"
        self.assertEqual(table_keys(body), {})

    def test_the_section_stops_at_the_next_heading(self):
        body = "## Keys\n\n" + self.HEADER + "| `dock_row` | bool | here |\n\n## Wallpapers\n\n" \
               "| `columns` | 1 to 8 | not this table |\n"
        self.assertEqual(list(table_keys(body)), ["dock_row"])

    def test_only_the_first_cell_defines_keys(self):
        body = "## Keys\n\n" + self.HEADER + "| `app_library` | bool | needs `show_stats` |\n"
        self.assertEqual(list(table_keys(body)), ["app_library"])


if __name__ == "__main__":
    unittest.main()
