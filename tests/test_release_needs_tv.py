"""tools/release.py needs-tv reads changed paths on stdin and prints yes when one is device code, else no.

The real tool is called the way the needs-tv workflow calls it.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
from pathlib import Path
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = "launcher/app/src/main/java/com/mhc_works/tvhome/"


def needs_tv(*paths):
    result = subprocess.run([sys.executable, str(ROOT / "tools/release.py"), "needs-tv"], input="\n".join(paths),
                            capture_output=True, text=True, timeout=30)
    assert result.returncode == 0, result.stderr
    return result.stdout.strip()


class NeedsTvTest(unittest.TestCase):
    def test_device_paths_need_a_tv(self):
        for path in (JAVA + "HomeKeyService.java", JAVA + "InputKeyService.java", JAVA + "KeyDispatch.java",
                     JAVA + "RemoteKeys.java", "launcher/app/src/main/res/xml/home_key_service.xml",
                     JAVA + "Config.java", JAVA + "ConfigKeys.java", "launcher/app/src/main/res/values/config.xml",
                     JAVA + "TvChannels.java", JAVA + "TvInputs.java", JAVA + "LiveTvBanner.java",
                     "launcher/app/src/main/AndroidManifest.xml", JAVA + "GamepadPassthrough.java",
                     JAVA + "InputsRequestActivity.java", JAVA + "Grants.java", JAVA + "BootReceiver.java",
                     JAVA + "CoocaaSources.java", JAVA + "WatchNext.java", "themes/default/config.json",
                     "tvs/template.json", "launcher/app/src/main/assets/profiles/ai_pont_de.json"):
            with self.subTest(path=path):
                self.assertEqual("yes", needs_tv(path))

    def test_other_paths_need_no_tv(self):
        self.assertEqual("no", needs_tv("README.md", "docs/adr/0005-mhc-tv-home-stands-alone.md", "tests/test_adb_closed.py",
                                        JAVA + "Artwork.java", JAVA + "Scores.java", JAVA + "BackRule.java", JAVA + "HomeNav.java",
                                        "examples/peaq-ai-pont-de/channels.txt", "examples/philips-ta5/debloat.txt"))

    def test_one_device_path_among_others_needs_a_tv(self):
        self.assertEqual("yes", needs_tv("README.md", JAVA + "VolumeKeys.java", "docs/TROUBLESHOOTING.md"))

    def test_no_paths_need_no_tv(self):
        self.assertEqual("no", needs_tv())

    def test_a_unit_test_of_device_code_is_not_device_code(self):
        self.assertEqual("no", needs_tv("launcher/app/src/test/java/com/mhc_works/tvhome/KeyDispatchTest.java"))


if __name__ == "__main__":
    unittest.main()
