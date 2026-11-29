"""The needs-tv workflow can write PR labels, asks tools/release.py, skips forks and pins its actions.

A static read of the workflow file; no YAML parser is needed for these facts.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
from pathlib import Path
import re
import unittest

WORKFLOW = (Path(__file__).resolve().parents[1] / ".github/workflows/needs-tv.yml").read_text()


class NeedsTvWorkflowTest(unittest.TestCase):
    def test_may_write_pull_requests_and_only_read_contents(self):
        self.assertRegex(WORKFLOW, r"(?m)^permissions:\n  contents: read\n  pull-requests: write\n")

    def test_asks_the_release_tool_about_the_pr_diff(self):
        self.assertIn("gh pr diff", WORKFLOW)
        self.assertIn("python3 tools/release.py needs-tv", WORKFLOW)
        self.assertIn("--add-label needs-tv", WORKFLOW)
        self.assertIn("--remove-label needs-tv", WORKFLOW)

    def test_a_failed_diff_fails_the_step(self):
        self.assertIn("shell: bash\n", WORKFLOW)   # an explicit bash shell runs with -e -o pipefail

    def test_runs_on_the_three_pull_request_events(self):
        self.assertIn("types: [opened, synchronize, reopened]", WORKFLOW)

    def test_a_newer_push_cancels_the_older_run_of_the_same_pr(self):
        self.assertRegex(WORKFLOW, r"(?m)^    concurrency:\n      group: needs-tv-\$\{\{ github\.event\.pull_request\.number \}\}\n"
                                   r"      cancel-in-progress: true\n")
        self.assertNotRegex(WORKFLOW, r"(?m)^concurrency:")

    def test_skips_pull_requests_from_forks(self):
        self.assertIn("if: github.event.pull_request.head.repo.full_name == github.repository", WORKFLOW)

    def test_every_action_is_pinned_to_a_commit(self):
        uses = re.findall(r"(?m)^\s*-?\s*uses:\s*(\S+)(.*)$", WORKFLOW)
        self.assertTrue(uses)
        for action, rest in uses:
            with self.subTest(action=action):
                self.assertRegex(action, r"@[0-9a-f]{40}$")
                self.assertRegex(rest, r"#\s*v\d")


if __name__ == "__main__":
    unittest.main()
