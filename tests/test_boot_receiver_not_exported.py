"""BootReceiver restores Home after an update; no other app may trigger it.

The system delivers MY_PACKAGE_REPLACED to the app's own receiver even when it is not exported.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
from pathlib import Path

MANIFEST = Path(__file__).resolve().parents[1] / "launcher" / "app" / "src" / "main" / "AndroidManifest.xml"
# shortcut: a regex, not an XML parser; a ">" inside an attribute value would cut the tag short. Switch to xml.etree if the manifest grows such values.
COMMENT = re.compile(r"<!--.*?-->", re.S)
RECEIVER = re.compile(r"<receiver\b[^>]*android:name=\"\.BootReceiver\"[^>]*>", re.S)


class BootReceiverNotExported(unittest.TestCase):
    def test_boot_receiver_is_not_exported(self):
        text = COMMENT.sub("", MANIFEST.read_text(encoding="utf-8"))
        match = RECEIVER.search(text)
        self.assertIsNotNone(match, "BootReceiver is not declared in the manifest")
        self.assertIn('android:exported="false"', match.group(0))


if __name__ == "__main__":
    unittest.main()
