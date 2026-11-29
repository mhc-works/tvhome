"""The release workflow (.github/workflows/release.yml) starts only for a merged PR with the `release` label, never
overlaps itself, holds `contents: write` and `pull-requests: read` only, pins every action to a commit, calls the release tool and the size
gate instead of redoing them, and holds no secret value (only `secrets.` references).

The file is read as text: no YAML parser is installed, and the checks are about words in the file.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = (ROOT / ".github" / "workflows" / "release.yml").read_text()
ALLOWED_SECRETS = {"TVHOME_UPLOAD_KEYSTORE_BASE64", "TVHOME_UPLOAD_KEYSTORE_PASSWORD", "PLAY_SERVICE_ACCOUNT_JSON",
                   "GITHUB_TOKEN"}


class ReleaseWorkflowTest(unittest.TestCase):
    def test_every_action_is_pinned_to_a_commit(self):
        uses = re.findall(r"^\s*-?\s*uses:\s*(\S+)(.*)$", WORKFLOW, re.MULTILINE)
        self.assertGreaterEqual(len(uses), 5)
        for action, rest in uses:
            self.assertRegex(action, r"@[0-9a-f]{40}$", action)
            self.assertRegex(rest, r"#\s*v\d", f"{action}: the tag belongs in a comment")

    def test_starts_only_for_a_merged_pr_with_the_release_label(self):
        self.assertRegex(WORKFLOW, r"pull_request:\s*\n\s*types: \[closed\]\s*\n\s*branches: \[main\]")
        condition = re.search(r"^    if: >-\n((?:      .+\n)+)", WORKFLOW, re.MULTILINE).group(1)
        self.assertIn("github.event.pull_request.merged == true", condition)
        self.assertIn("contains(github.event.pull_request.labels.*.name, 'release')", condition)
        self.assertIn("github.event.pull_request.head.repo.full_name == github.repository", condition)
        self.assertNotIn("push:", WORKFLOW)

    def test_a_running_release_is_never_cancelled(self):
        self.assertRegex(WORKFLOW, r"concurrency:\s*\n\s*group: release\s*\n\s*cancel-in-progress: false")

    def test_the_concurrency_group_is_on_the_job_not_the_workflow(self):
        self.assertNotRegex(WORKFLOW, r"(?m)^concurrency:")
        job = WORKFLOW[WORKFLOW.index("\njobs:"):]
        self.assertRegex(job, r"(?m)^    concurrency:\n      group: release\n      cancel-in-progress: false")

    def test_the_notes_stop_at_the_merge_commit_time(self):
        self.assertIn('release.py notes --until "$MERGED_AT"', WORKFLOW)
        self.assertIn("MERGED_AT: ${{ github.event.pull_request.merged_at }}", WORKFLOW)

    def test_the_token_writes_contents_and_only_reads_pull_requests(self):
        block = re.search(r"^permissions:\n((?:[ ]+\S.*\n)+)", WORKFLOW, re.MULTILINE).group(1)
        self.assertEqual(block.split(), ["contents:", "write", "pull-requests:", "read"])
        self.assertEqual(len(re.findall(r"^\s*permissions:", WORKFLOW, re.MULTILINE)), 1)

    def test_the_tool_and_the_gate_are_called_not_reimplemented(self):
        self.assertIn("tools/release.py next-version --release", WORKFLOW)
        self.assertIn("tools/release.py notes", WORKFLOW)
        self.assertIn("launcher/apk-size-gate.sh", WORKFLOW)
        self.assertNotIn("655360", WORKFLOW)
        self.assertIn("-PtvhomeVersionName", WORKFLOW)
        self.assertIn("-PtvhomeVersionCode", WORKFLOW)

    def test_the_upload_goes_to_the_internal_track(self):
        for line in ("packageName: com.mhc_works.tvhome", "track: internal", "status: completed",
                     "whatsNewDirectory: whatsnew", "serviceAccountJsonPlainText: ${{ secrets.PLAY_SERVICE_ACCOUNT_JSON }}"):
            self.assertIn(line, WORKFLOW)
        self.assertIn("r0adkll/upload-google-play@", WORKFLOW)

    def test_notes_then_tag_then_upload(self):
        self.assertLess(WORKFLOW.index("release.py notes"), WORKFLOW.index("git push origin"))
        self.assertLess(WORKFLOW.index("git push origin"), WORKFLOW.index("r0adkll/upload-google-play"))

    def test_the_app_signing_key_never_appears(self):
        self.assertNotIn("APP_SIGNING", WORKFLOW.replace("throwaway-key.sh", ""))

    def test_secrets_are_only_referenced_never_written(self):
        names = set(re.findall(r"secrets\.([A-Za-z0-9_]+)", WORKFLOW))
        self.assertTrue(names <= ALLOWED_SECRETS, names - ALLOWED_SECRETS)
        self.assertEqual(len(re.findall(r"^\s*TVHOME_UPLOAD_KEYSTORE_PASSWORD:\s*\$\{\{ secrets\.", WORKFLOW,
                                        re.MULTILINE)), 1)
        self.assertNotRegex(WORKFLOW, r"(?i)(password|keystore_base64|json\w*):\s*[\"']?(?!\$\{\{)[A-Za-z0-9+/=]{12,}")


    def test_the_workflows_install_the_platform_the_build_compiles_against(self):
        # A compileSdk change must reach every workflow that installs the platform, or the release run fails.
        compile_sdk = re.search(r"^\s*compileSdk (\d+)", (ROOT / "launcher" / "app" / "build.gradle").read_text(),
                                re.MULTILINE).group(1)
        for workflow_name in ("release.yml", "ci.yml"):
            workflow_text = (ROOT / ".github" / "workflows" / workflow_name).read_text()
            self.assertIn(f"platforms;android-{compile_sdk} ", workflow_text, workflow_name)

if __name__ == "__main__":
    unittest.main()
