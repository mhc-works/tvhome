"""The release workflow (.github/workflows/release.yml) only calls the shared one of mhc-works/android-release: on a
push to main, pinned to a commit, one release at a time, with the least rights and the three secrets named one by one.

The file is read as text: no YAML parser is installed, and the checks are about words in the file.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = (ROOT / ".github" / "workflows" / "release.yml").read_text()


class ReleaseWorkflowTest(unittest.TestCase):
    def test_the_shared_workflow_is_pinned_to_a_commit(self):
        self.assertEqual(len(re.findall(r"\buses:", WORKFLOW)), 1)
        self.assertRegex(WORKFLOW, r"uses: mhc-works/android-release/\.github/workflows/release\.yml@[0-9a-f]{40} # main, \d{4}-")

    def test_starts_only_on_a_push_to_main(self):
        # The environment `release` admits only main; GitHub counts a PR's run as another ref, also after the merge.
        self.assertRegex(WORKFLOW, r"(?m)^on:\n  push:\n    branches: \[main\]\n\npermissions:")

    def test_a_waiting_or_running_release_is_never_cancelled(self):
        self.assertRegex(WORKFLOW, r"(?m)^    concurrency:\n      group: release\n      queue: max$")

    def test_the_token_writes_contents_and_only_reads_pull_requests(self):
        self.assertRegex(WORKFLOW, r"(?m)^permissions:\n  contents: read\n\n")
        self.assertRegex(WORKFLOW, r"(?m)^    permissions:\n      contents: write .*\n      pull-requests: read .*\n    uses:")

    def test_the_check_command_builds_on_main_too(self):
        # Without the switch the gate skips the build on main, and with it the size gate.
        self.assertIn("check_command: ./check.sh --force-build\n", WORKFLOW)

    def test_the_upload_key_is_named_by_its_public_fingerprint(self):
        self.assertRegex(WORKFLOW, r"upload_key_sha256: [0-9A-F]{2}(:[0-9A-F]{2}){31}\b")

    def test_secrets_are_passed_one_by_one_and_never_the_app_signing_key(self):
        self.assertEqual(re.findall(r"secrets\.(\w+)", WORKFLOW),
                         ["TVHOME_UPLOAD_KEYSTORE_BASE64", "TVHOME_UPLOAD_KEYSTORE_PASSWORD", "PLAY_SERVICE_ACCOUNT_JSON"])
        self.assertNotIn("secrets: inherit\n", WORKFLOW)

    def test_ci_installs_the_platform_the_build_compiles_against(self):
        compile_sdk = re.search(r"^\s*compileSdk (\d+)", (ROOT / "launcher" / "app" / "build.gradle").read_text(),
                                re.MULTILINE).group(1)
        self.assertIn(f"platforms;android-{compile_sdk} ", (ROOT / ".github" / "workflows" / "ci.yml").read_text())


if __name__ == "__main__":
    unittest.main()
