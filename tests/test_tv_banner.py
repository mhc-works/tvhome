"""The launcher's Android TV banner has the size Google Play's TV quality guideline asks for.

The guideline wants a 320 x 180 px banner with the app's name on it, named by `android:banner` in the manifest.
A test cannot read the name off the picture, so it holds the two things it can: the manifest points at the
banner, and the banner has that size.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_themes import jpeg_size  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "launcher" / "app" / "src" / "main"
BANNER_FILE = MAIN / "res" / "drawable-nodpi" / "banner.jpg"
BANNER_SIZE = (320, 180)


class TvBannerTest(unittest.TestCase):
    def test_the_manifest_names_the_banner(self):
        manifest = (MAIN / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn('android:banner="@drawable/' + BANNER_FILE.stem + '"', manifest)

    def test_the_banner_is_320_by_180(self):
        self.assertEqual(BANNER_SIZE, jpeg_size(BANNER_FILE.read_bytes()))


if __name__ == "__main__":
    unittest.main()
