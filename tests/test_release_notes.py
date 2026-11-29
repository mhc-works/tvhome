"""tools/release.py notes prints the titles of the PRs merged into main since the last v* tag, one per line, at most
500 characters, cut at a line end.

The real tool runs in a temp git repository with a fake `gh` first on the PATH.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
FAKE_GH = """#!/usr/bin/env bash
echo "$*" > "$FAKE_GH_DIR/gh-args"
if [ -e "$FAKE_GH_DIR/gh-fails" ]; then
    count=$(cat "$FAKE_GH_DIR/gh-fails")
    if [ "$count" -gt 0 ]; then echo $((count - 1)) > "$FAKE_GH_DIR/gh-fails"; echo "HTTP 502" >&2; exit 1; fi
fi
cat "$FAKE_GH_DIR/gh-answer.json"
"""
TAG_TIME = "2026-11-20T10:00:00+00:00"


class ReleaseNotesTest(unittest.TestCase):
    def setUp(self):
        self.repo = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.repo, ignore_errors=True)
        self.fake_dir = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.fake_dir, ignore_errors=True)
        fake_gh = self.fake_dir / "gh"
        fake_gh.write_text(FAKE_GH)
        fake_gh.chmod(0o755)
        self.env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        self.env.update(PATH=f"{self.fake_dir}{os.pathsep}{os.environ['PATH']}", FAKE_GH_DIR=str(self.fake_dir))
        subprocess.run(["git", "init", "-q"], cwd=self.repo, check=True, env=self.env)

    def commit_and_tag(self, tag):
        commit_env = dict(self.env, GIT_COMMITTER_DATE=TAG_TIME, GIT_AUTHOR_DATE=TAG_TIME)
        subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-q",
                        "--allow-empty", "-m", "base"], cwd=self.repo, check=True, env=commit_env)
        subprocess.run(["git", "tag", tag], cwd=self.repo, check=True, env=self.env)

    def merged(self, *titles_and_times):
        answer = [{"title": title, "mergedAt": merged_at} for title, merged_at in titles_and_times]
        (self.fake_dir / "gh-answer.json").write_text(json.dumps(answer))

    def notes(self, *arguments):
        return subprocess.run([sys.executable, str(ROOT / "tools" / "release.py"), "notes", *arguments], cwd=self.repo,
                              text=True, capture_output=True, timeout=60, env=self.env)

    def gh_fails(self, times):
        (self.fake_dir / "gh-fails").write_text(f"{times}\n")

    def test_a_failing_git_stops_instead_of_listing_every_pr(self):
        shutil.rmtree(self.repo / ".git")
        self.env["GIT_CEILING_DIRECTORIES"] = str(self.repo.parent)
        self.merged(("Old change", "2020-01-01T00:00:00Z"))
        result = self.notes()
        self.assertNotEqual(result.returncode, 0)
        self.assertNotIn("Old change", result.stdout)

    def test_a_failed_gh_read_is_tried_again(self):
        self.commit_and_tag("v2026.11.20.1")
        self.merged(("Fix the clock", "2026-11-21T09:00:00Z"))
        self.gh_fails(1)
        result = self.notes()
        self.assertEqual((result.returncode, result.stdout), (0, "Fix the clock\n"), result.stderr)

    def test_three_failed_gh_reads_fail_the_notes(self):
        self.commit_and_tag("v2026.11.20.1")
        self.merged(("Fix the clock", "2026-11-21T09:00:00Z"))
        self.gh_fails(3)
        result = self.notes()
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(result.stdout, "")

    def test_titles_since_the_last_tag_oldest_first(self):
        self.commit_and_tag("v2026.11.20.1")
        self.merged(("Newer fix", "2026-11-23T10:00:00Z"), ("Older fix", "2026-11-21T10:00:00Z"))
        result = self.notes()
        self.assertEqual((result.returncode, result.stdout), (0, "Older fix\nNewer fix\n"), result.stderr)
        self.assertIn("--base main", (self.fake_dir / "gh-args").read_text())

    def test_the_release_pr_of_the_last_tag_is_not_repeated(self):
        self.commit_and_tag("v2026.11.20.1")
        tag_commit = subprocess.run(["git", "rev-parse", "HEAD"], cwd=self.repo, capture_output=True, text=True,
                                    check=True, env=self.env).stdout.strip()
        # GitHub's mergedAt is often a second or two after the merge commit's own time.
        answer = [{"title": "Already released", "mergedAt": "2026-11-20T10:00:02Z", "mergeCommit": {"oid": tag_commit}},
                  {"title": "New", "mergedAt": "2026-11-20T10:00:03Z", "mergeCommit": {"oid": "1" * 40}}]
        (self.fake_dir / "gh-answer.json").write_text(json.dumps(answer))
        self.assertEqual(self.notes().stdout, "New\n")

    def test_over_500_characters_is_cut_at_a_line_end(self):
        self.commit_and_tag("v2026.11.20.1")
        titles = [(f"{number:02d} " + "x" * 95, f"2026-11-21T10:00:{number:02d}Z") for number in range(10)]
        self.merged(*titles)
        result = self.notes()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertLessEqual(len(result.stdout), 500)
        self.assertEqual(result.stdout.splitlines(), [title for title, _ in titles[:5]])
        self.assertTrue(result.stdout.endswith("\n"))

    def test_a_pr_merged_after_this_release_is_left_for_the_next_one(self):
        self.commit_and_tag("v2026.11.20.1")
        self.merged(("This release", "2026-11-21T10:00:00Z"), ("Merged later", "2026-11-21T10:00:01Z"))
        self.assertEqual(self.notes("--until", "2026-11-21T11:00:00+01:00").stdout, "This release\n")   # 10:00:00Z

    def test_a_first_title_over_500_characters_is_cut(self):
        self.commit_and_tag("v2026.11.20.1")
        self.merged(("y" * 600, "2026-11-21T10:00:00Z"), ("Second", "2026-11-21T10:00:01Z"))
        result = self.notes()
        self.assertEqual((result.returncode, result.stdout), (0, "y" * 499 + "\n"), result.stderr)

    def test_no_pr_since_the_last_tag_gives_a_default_line(self):
        self.commit_and_tag("v2026.11.20.1")
        self.merged()
        result = self.notes()
        self.assertEqual((result.returncode, result.stdout), (0, "Improvements and fixes.\n"), result.stderr)

    def test_no_tag_yet_lists_every_merged_pr(self):
        self.merged(("First", "2026-11-21T10:00:00Z"))
        self.assertEqual(self.notes().stdout, "First\n")


if __name__ == "__main__":
    unittest.main()
