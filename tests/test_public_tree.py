"""Nothing local to one machine or one TV is tracked, and .gitignore keeps it that way.

work/, backup/, shots/, themes-local/ and traces/ hold TV dumps, screenshots and API keys; tools/adbkey is an ADB
credential; tools/venv, graphify-out/ and .claude/worktrees are local output. None of them may be tracked, and
.gitignore must name each one so a stray `git add .` cannot pick it up.
"""
import subprocess
import unittest
from pathlib import Path

from test_package_name import tracked_files

ROOT = Path(__file__).resolve().parent.parent
LOCAL_DIRS = ("work/", "backup/", "shots/", "themes-local/", "traces/", "graphify-out/", "tools/venv/",
              ".claude/worktrees/", "tools/adbkey/")
LOCAL_SUFFIXES = (".apk", ".aab", ".jks", ".keystore", ".pem", ".p12", ".pfx")
# What .gitignore must ignore, probed with `git check-ignore` on a path that does not exist.
MUST_IGNORE = ("work/x", "backup/x", "shots/x", "themes-local/x/config.json", "tvs/x/config.json", "graphify-out/x", "tools/adbkey/adbkey",
               "tools/adbkey.pub", "tools/venv/x", "a.apk", "launcher/local.properties", ".claude/worktrees/x")


def tracked():
    return [name for name, _ in tracked_files()]


class PublicTreeTest(unittest.TestCase):
    def test_no_local_directory_is_tracked(self):
        self.assertEqual([], [n for n in tracked() if n.startswith(LOCAL_DIRS)])

    def test_no_key_or_package_file_is_tracked(self):
        bad = [n for n in tracked() if n.endswith(LOCAL_SUFFIXES) or Path(n).name.startswith("adbkey")
               or Path(n).name == "local.properties" or Path(n).name.startswith(".env")]
        self.assertEqual([], bad)

    def test_gitignore_covers_them(self):
        missing = [p for p in MUST_IGNORE
                   if subprocess.run(["git", "check-ignore", "-q", p], cwd=ROOT).returncode != 0]
        self.assertEqual([], missing)


if __name__ == "__main__":
    unittest.main()
