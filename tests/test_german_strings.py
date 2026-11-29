"""Every string the launcher shows has a German text.

CODING_STANDARDS.md asks for a new string in English and German; German is the language this fork's owner reads, and
a long run of strings once shipped there in English. A string only counts as done when values-de has it, so a missing one
fails here instead of showing English on the TV. Names that read the same in German go on SAME_IN_GERMAN.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "launcher/app/src/main/res"
# Proper names, units and codes that are spelled the same in German.
SAME_IN_GERMAN = {
    "shamsi_month_farvardin", "shamsi_month_ordibehesht", "shamsi_month_khordad", "shamsi_month_tir",
    "shamsi_month_mordad", "shamsi_month_shahrivar", "shamsi_month_mehr", "shamsi_month_aban",
    "shamsi_month_azar", "shamsi_month_dey", "shamsi_month_bahman", "shamsi_month_esfand",
    "storage_gb_whole", "storage_gb_decimal",
}
# Texts that are the same word in German, so a copy of the English text is the translation.
SAME_TEXT = {
    "app_name", "live_tv", "offline", "stats_cpu", "tab_apps", "tab_tv",
    "quick_google_home", "settings_apps", "settings_tv", "card_app_name",
    "race_sprint", "race_qualifying", "race_practice_1_short", "race_practice_2_short",
    "race_practice_3_short", "race_sprint_qualifying_short", "race_sprint_short", "race_qualifying_short",
}


def strings(path):
    """name -> text of every translatable <string> (and the name of every <plurals>) in one strings.xml."""
    text = path.read_text(encoding="utf-8")
    out = {name: value for name, attrs, value in re.findall(r'<string name="([^"]+)"([^>]*)>(.*?)</string>', text, re.S)
           if 'translatable="false"' not in attrs}
    out.update({name: "" for name in re.findall(r'<plurals name="([^"]+)"', text)})
    return out


def placeholders(path):
    """name -> the sorted format placeholders (%1$s, %d) of a <string>, each as often as it stands there; for a
    <plurals> each once, since its items repeat them."""
    text = path.read_text(encoding="utf-8")
    holder = re.compile(r"%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[a-zA-Z]")
    blocks = re.findall(r'<(string|plurals) name="([^"]+)"[^>]*>(.*?)</\1>', text, re.S)
    found = {name: (kind, holder.findall(body.replace("%%", ""))) for kind, name, body in blocks}
    return {name: sorted(set(holders) if kind == "plurals" else holders) for name, (kind, holders) in found.items()}


class GermanStrings(unittest.TestCase):
    def test_every_string_has_a_german_text(self):
        default, german = strings(RES / "values/strings.xml"), strings(RES / "values-de/strings.xml")
        missing = sorted(set(default) - set(german) - SAME_IN_GERMAN)
        self.assertEqual(missing, [], "add these to launcher/app/src/main/res/values-de/strings.xml")

    def test_a_german_text_is_not_a_copy_of_the_english_one(self):
        default, german = strings(RES / "values/strings.xml"), strings(RES / "values-de/strings.xml")
        copies = sorted(name for name, text in german.items()
                        if text and default.get(name) == text and name not in SAME_TEXT | SAME_IN_GERMAN)
        self.assertEqual(copies, [], "translate these, or add the name to SAME_TEXT if German spells it the same")

    def test_a_german_text_keeps_the_format_placeholders(self):
        # %1$s, %d: a lost, added or retyped one crashes String.format on the TV. Plurals count too.
        default, german = placeholders(RES / "values/strings.xml"), placeholders(RES / "values-de/strings.xml")
        bad = sorted(name for name, found in german.items() if name in default and found != default[name])
        self.assertEqual(bad, [], "these German texts differ from the English one in their %s/%d placeholders")

    def test_an_input_is_an_eingang_not_a_quelle(self):
        # GLOSSARY.md: Eingang, avoid Quelle. Issue 7: the Inputs icon read "Quellen" while Settings said "Eingänge".
        german = strings(RES / "values-de/strings.xml")
        self.assertEqual(sorted(name for name, text in german.items() if "Quelle" in text), [])

    def test_placeholders_reads_plurals_and_skips_a_literal_percent(self):
        import tempfile
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "strings.xml"
            path.write_text('<resources><string name="a">%1$d%% used of %2$s</string>'
                            '<plurals name="b"><item quantity="one">%1$d App</item>'
                            '<item quantity="other">%1$d Apps</item></plurals>'
                            '<string name="c">50%% done</string><string name="d">%s of %s</string></resources>',
                            encoding="utf-8")
            self.assertEqual({"a": ["%1$d", "%2$s"], "b": ["%1$d"], "c": [], "d": ["%s", "%s"]}, placeholders(path))

    def test_the_exception_lists_name_only_strings_that_exist(self):
        default = strings(RES / "values/strings.xml")
        self.assertEqual(sorted((SAME_IN_GERMAN | SAME_TEXT) - set(default)), [])


if __name__ == "__main__":
    unittest.main()
