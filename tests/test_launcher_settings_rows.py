"""Launcher settings: the explanation under a row stays short."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


class ShortHints(unittest.TestCase):
    """The explanation under a Launcher settings row is at most two lines: 100 characters, in the two languages
    the settings are kept short in (English and German)."""
    LIMIT = 100

    def test_hints_fit_two_lines(self):
        res = ROOT / "launcher/app/src/main/res"
        for folder in ("values", "values-de"):
            text = (res / folder / "strings.xml").read_text(encoding="utf-8")
            for name, value in re.findall(r'<string name="([a-z_0-9]+)"[^>]*>(.*?)</string>', text, re.S):
                if name.endswith("_hint") and name.startswith("settings_") or name in (
                        "home_settings_help", "advanced_effects_warning"):
                    self.assertLessEqual(len(value.replace("\\", "")), self.LIMIT, "%s/%s" % (folder, name))


if __name__ == "__main__":
    unittest.main()
