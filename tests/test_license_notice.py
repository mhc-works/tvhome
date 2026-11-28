"""The licence and where the project came from.

LICENSE is the AGPL-3.0 text; NOTICE holds the section 7(b) term and Clean Your TV's MIT text with its
copyright line, word for word; the README names Clean Your TV, and NOTICE and the About screen also name the
fork the launcher came through.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import hashlib
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ORIGIN = "https://github.com/Gathin23/cleanyourtv"
# The Google TV style launcher (home, settings, games, reliability) came in through this MIT-licensed fork.
FORK = "https://github.com/SferaDev/android-tv"
MIT_START = "MIT License\n\nCopyright (c) 2026 Gathin\n"
MIT_END = "DEALINGS IN THE\nSOFTWARE.\n"
# gnu.org/licenses/agpl-3.0.txt
AGPL_SHA256 = "0d96a4ff68ad6d4b6f1f30f713b18d5184912ba8dd389f86aa7710db079abcb0"


def read(name):
    return (ROOT / name).read_text(encoding="utf-8")


class LicenceTest(unittest.TestCase):
    def test_license_is_the_agpl_3_text(self):
        data = (ROOT / "LICENSE").read_bytes()
        self.assertEqual(AGPL_SHA256, hashlib.sha256(data).hexdigest())

    def test_notice_states_agpl_or_later_and_the_7b_term(self):
        text = read("NOTICE")
        self.assertIn("AGPL-3.0-or-later", text)
        self.assertIn("section 7(b)", text)
        self.assertIn("About", text)

    def test_notice_keeps_the_template_mit_text_and_copyright(self):
        text = read("NOTICE")
        start, end = text.index(MIT_START), text.index(MIT_END) + len(MIT_END)
        mit = text[start:end]
        self.assertIn("Copyright (c) 2026 Gathin", mit)
        self.assertIn("The above copyright notice and this permission notice shall be included in all", mit)
        self.assertIn('THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND', mit)
        self.assertIn(ORIGIN, text)

    def test_notice_names_the_fork_the_launcher_came_through(self):
        text = read("NOTICE")
        self.assertIn(FORK, text)

    def test_readme_names_the_template_with_link(self):
        self.assertIn(f"[Clean Your TV]({ORIGIN})", read("README.md"))

    def test_about_screen_names_both(self):
        strings = read("launcher/app/src/main/res/values/strings.xml")
        self.assertIn("MHC TV-Home", strings)
        self.assertIn("AGPL-3.0-or-later", strings)
        self.assertIn("Clean Your TV", strings)
        self.assertIn(ORIGIN.removeprefix("https://"), strings)
        self.assertIn(FORK.removeprefix("https://"), strings)   # NOTICE asks for the origin in both places

    def test_no_template_owner_contact_links(self):
        for name in ("README.md", "CONTRIBUTING.md", "SECURITY.md", "CODE_OF_CONDUCT.md"):
            text = read(name)
            for bad in ("buymeacoffee", "x.com/gathint", "cleanyour.tv", "producthunt"):
                self.assertNotIn(bad, text, name)

    def test_contributing_names_dco_and_agents(self):
        text = read("CONTRIBUTING.md")
        self.assertIn("Signed-off-by", text)
        self.assertIn("AGENTS.md", text)

    def test_security_names_private_reporting_of_this_repo(self):
        text = read("SECURITY.md")
        self.assertIn("mhc-works/tvhome", text)
        self.assertRegex(text, re.compile("private vulnerability reporting", re.I))


if __name__ == "__main__":
    unittest.main()
