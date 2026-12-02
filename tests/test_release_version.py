"""tools/release.py next-version prints the next CalVer version from the date and the existing v* tags.

The real tool runs in a temp git repository with made-up tags and a fixed date.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import datetime
import importlib.util
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

ROOT = Path(__file__).resolve().parents[1]


class NextVersionTest(unittest.TestCase):
    def setUp(self):
        self.repo = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.repo, ignore_errors=True)
        self.env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        for command in (["init", "-q"], ["-c", "user.name=t", "-c", "user.email=t@example.com",
                                          "commit", "-q", "--allow-empty", "-m", "base"]):
            subprocess.run(["git", *command], cwd=self.repo, check=True, env=self.env)

    def tag(self, *names):
        for name in names:
            subprocess.run(["git", "tag", name], cwd=self.repo, check=True, env=self.env)

    def run_tool(self, *arguments):
        return subprocess.run([sys.executable, str(ROOT / "tools" / "release.py"), "next-version", *arguments],
                              cwd=self.repo, text=True, capture_output=True, timeout=60, env=self.env)

    def next_version(self, date="2026-11-28"):
        return self.run_tool("--date", date)

    def test_first_release_of_a_day(self):
        result = self.next_version()
        self.assertEqual((result.returncode, result.stdout), (0, "2026.11.28.1 26112801\n"), result.stderr)

    def test_second_release_of_the_same_day(self):
        self.tag("v2026.11.28.1")
        self.assertEqual(self.next_version().stdout, "2026.11.28.2 26112802\n")

    def test_a_new_day_starts_at_one_again(self):
        self.tag("v2026.11.28.1", "v2026.11.28.2")
        self.assertEqual(self.next_version("2026-11-29").stdout, "2026.11.29.1 26112901\n")

    def test_other_tags_are_ignored(self):
        self.tag("v2026.11.27.5", "v2026.11.28.rc", "release-1")
        self.assertEqual(self.next_version().stdout, "2026.11.28.1 26112801\n")

    def commit(self):
        subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-q", "--allow-empty",
                        "-m", "next"], cwd=self.repo, check=True, env=self.env)

    def test_a_release_after_the_newest_tag_is_allowed(self):
        self.tag("v2026.11.28.1")
        self.commit()
        self.assertEqual(self.run_tool("--date", "2026-11-28", "--release").stdout, "2026.11.28.2 26112802\n")

    def test_a_rerun_on_the_tagged_commit_is_allowed(self):
        self.tag("v2026.11.28.1")
        self.assertEqual(self.run_tool("--date", "2026-11-28", "--release").returncode, 0)

    def test_a_stale_rerun_behind_a_newer_release_fails(self):
        subprocess.run(["git", "checkout", "-q", "-b", "newer"], cwd=self.repo, check=True, env=self.env)
        self.commit()
        self.tag("v2026.11.28.1")
        subprocess.run(["git", "checkout", "-q", "-"], cwd=self.repo, check=True, env=self.env)
        result = self.run_tool("--date", "2026-11-28", "--release")
        self.assertEqual((result.returncode, result.stdout), (1, ""))
        self.assertIn("newer release", result.stderr)

    def test_without_release_a_stale_checkout_still_numbers(self):
        subprocess.run(["git", "checkout", "-q", "-b", "newer"], cwd=self.repo, check=True, env=self.env)
        self.commit()
        self.tag("v2026.11.28.1")
        subprocess.run(["git", "checkout", "-q", "-"], cwd=self.repo, check=True, env=self.env)
        self.assertEqual(self.run_tool("--date", "2026-11-28").returncode, 0)

    def test_a_local_build_keeps_the_last_release_code(self):
        # The next Play release must stay above a TV that got a local build (TA5, 2026-12-02: same code, no update).
        self.tag("v2026.11.27.3", "v2026.11.28.1", "v2026.11.28.rc")
        self.assertEqual(self.run_tool("--date", "2026-11-28", "--local").stdout, "2026.11.28.2-local 26112801\n")
        self.assertEqual(self.next_version().stdout, "2026.11.28.2 26112802\n")

    def test_a_local_build_before_any_release_takes_the_next_code(self):
        self.assertEqual(self.run_tool("--date", "2026-11-28", "--local").stdout, "2026.11.28.1-local 26112801\n")

    def test_above_99_fails(self):
        self.tag("v2026.11.28.99")
        result = self.next_version()
        self.assertEqual((result.returncode, result.stdout), (1, ""))
        self.assertIn("99", result.stderr)

    def test_the_default_date_is_today(self):
        result = self.run_tool()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertRegex(result.stdout, r"^\d{4}\.\d\d\.\d\d\.1 \d{8}\n$")


class BerlinTodayTest(unittest.TestCase):
    def test_without_tzdata_the_local_date_is_used(self):
        module_spec = importlib.util.spec_from_file_location("release", ROOT / "tools" / "release.py")
        release = importlib.util.module_from_spec(module_spec)
        module_spec.loader.exec_module(release)
        with mock.patch.object(release, "ZoneInfo", side_effect=release.ZoneInfoNotFoundError):
            self.assertEqual(release.berlin_today(), datetime.date.today())


if __name__ == "__main__":
    unittest.main()
