"""No tracked file cites a ticket number of this repo: the public repo does not have them.

A reference to a Clean Your TV issue is a full link (`[#805](https://github.com/Gathin23/cleanyourtv/issues/805)`),
so a bare `#<number>` in a comment or doc is a dead or wrong pointer. Colour codes (`"#999"`), the
"Signer #1" line of `apksigner` and markdown link text (`[#805](...)`) are not references.
shortcut: a number right after a quote or `[` passes unseen, since colour codes look the same; tighten the
pattern if such a reference ever slips in.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import subprocess
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BARE = re.compile(r"(?<![\w/&\"'#\[])#\d{1,4}\b(?!\])")


class IssueReferences(unittest.TestCase):
    def test_no_bare_ticket_numbers(self):
        files = subprocess.check_output(["git", "ls-files"], cwd=ROOT, text=True).splitlines()
        found = []
        for name in files:
            if name == "tests/test_issue_references.py":
                continue
            try:
                text = (ROOT / name).read_text(encoding="utf-8")
            except (UnicodeDecodeError, FileNotFoundError):
                continue
            text = text.replace("Signer #1", "")
            for n, line in enumerate(text.splitlines(), 1):
                if BARE.search(line):
                    found.append(f"{name}:{n}")
        self.assertEqual([], found, "write a Clean Your TV issue as a full link, drop one of this repo")


if __name__ == "__main__":
    unittest.main()
