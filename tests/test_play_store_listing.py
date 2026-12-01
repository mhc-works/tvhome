"""The Play Store listing texts in docs/play-store/README.md fit the lengths the Play Console accepts.

The console cuts or refuses a longer text, and the owner pastes these by hand. The app name may not carry the
platform's name either: Play's metadata policy keeps "Android" and "Google TV" out of a title.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LISTING_FILE = ROOT / "docs" / "play-store" / "README.md"

# Play Console's limits, in characters, by the bold label the listing file gives each text.
MAX_LENGTH = {"App name": 30, "Short description": 80, "Full description": 4000}
NOT_IN_APP_NAME = ("Android", "Google TV")


def listing_texts(markdown):
    """The text under each label of MAX_LENGTH: the app name from its `code` span, the others from their text block."""
    texts = {}
    for label in MAX_LENGTH:
        after_label = markdown.split("**" + label + "**", 1)
        if len(after_label) < 2:
            continue
        found = re.match(r"[^\n]*`([^`\n]+)`", after_label[1]) or re.match(r"[^\n]*\n+```text\n(.*?)\n```",
                                                                         after_label[1], re.S)
        if found:
            texts[label] = found.group(1)
    return texts


class PlayStoreListingTest(unittest.TestCase):
    def setUp(self):
        self.texts = listing_texts(LISTING_FILE.read_text(encoding="utf-8"))

    def test_every_text_is_there_and_fits(self):
        for label, max_length in MAX_LENGTH.items():
            with self.subTest(text=label):
                self.assertIn(label, self.texts, "not found in " + LISTING_FILE.name)
                self.assertLessEqual(len(self.texts[label]), max_length)
                self.assertTrue(self.texts[label].strip())

    def test_the_app_name_leaves_the_platform_out(self):
        for platform in NOT_IN_APP_NAME:
            self.assertNotIn(platform.lower(), self.texts["App name"].lower())

    def test_a_text_block_is_read_whole(self):
        sample = "**Short description** (80 characters at most):\n\n```text\none\ntwo\n```\n"
        self.assertEqual({"Short description": "one\ntwo"}, listing_texts(sample))


if __name__ == "__main__":
    unittest.main()
