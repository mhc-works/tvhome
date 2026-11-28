"""PRIVACY.md names every host the launcher code can call, and the About page points to it.

A new host in the code with no line in the policy fails here. The hosts come from the http:// and https://
string constants in the launcher sources (comments do not count); the policy names each in backticks, as its
host table does.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "launcher/app/src/main/java"
STRINGS = ROOT / "launcher/app/src/main/res/values/strings.xml"


def code_hosts():
    hosts = set()
    for java in SRC.rglob("*.java"):
        for line in java.read_text(encoding="utf-8").splitlines():
            if line.lstrip().startswith(("//", "*", "/*")):
                continue
            hosts.update(re.findall(r'"https?://([a-z0-9.-]+)', line))
    return hosts


class PrivacyPolicyTest(unittest.TestCase):
    def test_code_has_hosts(self):
        self.assertGreaterEqual(len(code_hosts()), 5)

    def test_every_host_in_code_is_in_the_policy(self):
        policy = (ROOT / "PRIVACY.md").read_text(encoding="utf-8")
        for host in sorted(code_hosts()):
            self.assertIn(f"`{host}`", policy, f"{host} is called by the launcher but PRIVACY.md does not name it")

    def test_policy_has_data_safety_draft(self):
        policy = (ROOT / "PRIVACY.md").read_text(encoding="utf-8")
        for word in ("Collected", "Shared", "Encrypted in transit", "Deletion"):
            self.assertIn(word, policy)

    def test_policy_names_one_contact_address(self):
        # Google Play asks for a privacy point of contact. The tree scanner excepts mail addresses in this file,
        # so this test keeps it to the one contact line.
        policy = (ROOT / "PRIVACY.md").read_text(encoding="utf-8")
        lines = [line for line in policy.splitlines() if re.search(r"[\w.+-]+@[\w-]+\.[\w.]+", line)]
        self.assertEqual(len(lines), 1, "PRIVACY.md names exactly one mail address, on its contact line")
        self.assertTrue(lines[0].startswith("Contact:"))
        self.assertEqual(len(re.findall(r"[\w.+-]+@[\w-]+\.[\w.]+", lines[0])), 1)

    def test_about_page_points_to_the_policy(self):
        self.assertRegex(STRINGS.read_text(encoding="utf-8"),
                         r'name="about_privacy" translatable="false">[^<]*PRIVACY\.md')


if __name__ == "__main__":
    unittest.main()
