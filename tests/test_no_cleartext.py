"""The launcher allows no cleartext traffic: no network security config, no cleartextTrafficPermitted,
no usesCleartextTraffic. With targetSdk 34 and later Android then blocks http:// for the app itself.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import unittest
from pathlib import Path

APP = Path(__file__).resolve().parents[1] / "launcher" / "app" / "src" / "main"


class NoCleartext(unittest.TestCase):
    def test_no_cleartext_permission_is_left(self):
        manifest = (APP / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertNotIn("usesCleartextTraffic", manifest)
        self.assertNotIn("networkSecurityConfig", manifest)
        for xml in (APP / "res").rglob("*.xml"):
            self.assertNotIn("cleartextTrafficPermitted=\"true\"", xml.read_text(encoding="utf-8"), xml.name)


if __name__ == "__main__":
    unittest.main()
