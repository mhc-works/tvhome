"""Static rules for every workflow in .github/workflows, read as text (no YAML parser: the repo adds no dependency).

Every `uses:` is pinned to a full commit SHA, and the emulator smoke job runs only on a PR labelled `release`.
A new workflow is covered by the pin test with no edit; a new rule for one workflow goes in the table below.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
from pathlib import Path

WORKFLOW_DIRECTORY = Path(__file__).resolve().parents[1] / ".github" / "workflows"
WORKFLOW_FILES = sorted(WORKFLOW_DIRECTORY.glob("*.yml"))
USES_LINE = re.compile(r"^\s*-?\s*uses:\s*(\S+)", re.MULTILINE)
FULL_SHA = re.compile(r"^[^@\s]+@[0-9a-f]{40}$")
EMULATOR_WORKFLOW = WORKFLOW_DIRECTORY / "emulator-smoke.yml"
EMULATOR_SCRIPT = WORKFLOW_DIRECTORY.parent / "scripts" / "emulator-smoke.sh"


class WorkflowTest(unittest.TestCase):
    def test_workflows_exist(self):
        self.assertTrue(WORKFLOW_FILES)

    def test_every_action_is_pinned_to_a_commit(self):
        for workflow_file in WORKFLOW_FILES:
            for action in USES_LINE.findall(workflow_file.read_text()):
                if action.startswith("./"):
                    continue
                with self.subTest(workflow=workflow_file.name, action=action):
                    self.assertRegex(action, FULL_SHA)

    def test_every_pin_names_its_version_in_a_comment(self):
        for workflow_file in WORKFLOW_FILES:
            for line in workflow_file.read_text().splitlines():
                if USES_LINE.match(line):
                    with self.subTest(workflow=workflow_file.name, line=line.strip()):
                        self.assertRegex(line, r"#\s*v\d")

    def test_emulator_job_runs_only_on_the_release_label(self):
        text = EMULATOR_WORKFLOW.read_text()
        self.assertRegex(text, r"(?m)^\s+if:\s*contains\(github\.event\.pull_request\.labels\.\*\.name,\s*'release'\)")
        for event in ("opened", "reopened", "synchronize", "labeled"):
            self.assertIn(event, text)
        self.assertIn("android-emulator-runner@", text)

    def test_emulator_job_fails_on_a_crash_or_anr(self):
        self.assertIn("emulator-smoke.sh", EMULATOR_WORKFLOW.read_text())
        text = EMULATOR_SCRIPT.read_text()
        self.assertIn("FATAL EXCEPTION", text)
        self.assertIn("ANR in com.mhc_works.tvhome", text)


if __name__ == "__main__":
    unittest.main()
