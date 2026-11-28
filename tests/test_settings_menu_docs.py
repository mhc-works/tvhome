"""The Settings gear menu is written down where a reader is sent for it.

The gear in the header opens a short menu (Launcher settings, plus Module cards and App library when
their switches are on); "All settings" is the gear in the Schnelleinstellungen. The README block a reader
is sent to - "Launcher settings and the default home" - names each row of that menu.

The row names are read out of the menu code and out of the string resources, so renaming a row moves
the requirement with it - nothing here says what a row is called or how the sentence reads.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import html
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN_ACTIVITY = ROOT / "launcher" / "app" / "src" / "main" / "java" / "com" / "mhc_works" / "tvhome" / "MainActivity.java"
STRINGS = ROOT / "launcher" / "app" / "src" / "main" / "res" / "values" / "strings.xml"
README = ROOT / "README.md"

METHOD = "private void showSettingsMenu()"
BLOCK = "<summary><b>Launcher settings and the default home</b></summary>"
# addSettingsMenuRow(rows, popup, R.string.<name>, ...), however the call is wrapped.
ROW = re.compile(r"addSettingsMenuRow\(\s*rows,\s*popup,\s*(?:getString\()?R\.string\.([a-z_]+)")


def method_body(text, name=METHOD):
    """The lines of the method whose declaration starts with `name`, up to its closing brace."""
    lines = text.split("\n")
    start = next((i for i, line in enumerate(lines) if line.strip().startswith(name)), None)
    if start is None:
        return ""
    for i in range(start + 1, len(lines)):
        if lines[i] == "    }":          # the method's own closing brace, not a nested block
            return "\n".join(lines[start + 1:i])
    return "\n".join(lines[start + 1:])


def without_comments(body):
    """The body with `//` comments dropped, so a row that was commented out is not a row."""
    return "\n".join(line.split("//", 1)[0] for line in body.split("\n"))


def menu_rows(body):
    """The string resources the menu adds a row for, in the order the menu adds them."""
    rows = []
    for line in without_comments(body).split("\n"):
        rows.extend(ROW.findall(line))
    return rows


def string_text(name, xml):
    """What R.string.<name> says in the default (English) strings.xml."""
    match = re.search(r'<string\s+name="%s"[^>]*>(.*?)</string>' % re.escape(name), xml, re.S)
    if match is None:
        raise AssertionError(
            f"the Settings menu names a row R.string.{name} that values/strings.xml does not define")
    return html.unescape(match.group(1)).strip()


def settings_block(text):
    """The README block that answers how to reach the launcher's and the TV's settings."""
    start = text.find(BLOCK)
    if start < 0:
        return ""
    end = text.find("</details>", start)
    return text[start:end]


class SettingsMenuDocumentedTest(unittest.TestCase):
    def setUp(self):
        self.body = method_body(MAIN_ACTIVITY.read_text(encoding="utf-8"))
        self.xml = STRINGS.read_text(encoding="utf-8")
        self.block = settings_block(README.read_text(encoding="utf-8"))

    def test_every_menu_row_is_named_in_the_readme_block(self):
        rows = menu_rows(self.body)
        self.assertGreaterEqual(len(rows), 3, "read no rows out of showSettingsMenu(): the reader is broken")
        self.assertTrue(self.block, f"README.md has no {BLOCK} block")
        for name in rows:
            with self.subTest(row=name):
                text = string_text(name, self.xml)
                self.assertIn(text, self.block,
                              f"the Settings menu's {text!r} row (R.string.{name}) is not in the README block")


class MenuReaderTest(unittest.TestCase):
    """The reader above, against code written here, so a broken one fails instead of passing quietly."""

    def test_a_wrapped_call_is_one_row(self):
        body = """        if (moduleCards) addSettingsMenuRow(rows, popup, R.string.module_cards, () -> {
            openSomething();
        });"""
        self.assertEqual(menu_rows(body), ["module_cards"])

    def test_a_commented_out_row_is_not_a_row(self):
        body = """        // addSettingsMenuRow(rows, popup, R.string.native_settings, this::openVendor);
        addSettingsMenuRow(rows, popup, R.string.reorder, this::toggleReorder);"""
        self.assertEqual(menu_rows(body), ["reorder"])

    def test_a_string_resource_read_with_getstring_is_a_row(self):
        body = """        addSettingsMenuRow(rows, popup, getString(R.string.reorder), this::toggleReorder);"""
        self.assertEqual(menu_rows(body), ["reorder"])

    def test_a_label_that_is_not_a_string_resource_is_not_a_row(self):
        body = """        addSettingsMenuRow(rows, popup, labels.get(0), this::toggleReorder);"""
        self.assertEqual(menu_rows(body), [])

    def test_the_real_menu_is_read(self):
        # Three rows today: launcher settings, module cards, app library.
        body = method_body(MAIN_ACTIVITY.read_text(encoding="utf-8"))
        self.assertEqual(menu_rows(body),
                         ["launcher_settings", "module_cards", "app_library"])

    def test_a_row_with_no_string_is_reported(self):
        with self.assertRaisesRegex(AssertionError, r"R\.string\.not_a_string"):
            string_text("not_a_string", STRINGS.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
