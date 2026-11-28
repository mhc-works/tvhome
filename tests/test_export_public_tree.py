"""tools/export_public_tree.py writes what git tracks into an empty folder and prints one checksum of it.

The real launcher/check.sh is never run here: most tests use --skip-checks, the checks tests use a fake one.
"""
import os
import subprocess
import sys
import tempfile
import unittest
from unittest import mock
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import export_public_tree  # noqa: E402

from export_public_tree import ENVIRONMENT_WITHOUT_GIT_VARIABLES  # noqa: E402


def git(folder, *args):
    subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.com", *args], cwd=folder,
                   check=True, env=ENVIRONMENT_WITHOUT_GIT_VARIABLES, capture_output=True)


def make_repo(folder):
    """A repo whose main branch tracks one plain file and one script; an ignored and an untracked file sit beside."""
    git(folder, "init", "-q", "-b", "main")
    (folder / "tracked.txt").write_text("tracked\n")
    (folder / "run.sh").write_text("#!/bin/sh\n")
    (folder / "run.sh").chmod(0o755)
    (folder / ".gitignore").write_text("secret.txt\n")
    git(folder, "add", "-A")
    git(folder, "commit", "-q", "-m", "first")
    (folder / "secret.txt").write_text("ignored\n")
    (folder / "untracked.txt").write_text("untracked\n")


def run_cli(repo, target, skip_checks=True, ref="main"):
    return subprocess.run([sys.executable, str(ROOT / "tools" / "export_public_tree.py"),
                           *(["--skip-checks"] if skip_checks else []),
                           "--repo", str(repo), "--ref", ref, str(target)],
                          capture_output=True, text=True, env=ENVIRONMENT_WITHOUT_GIT_VARIABLES)


def commit_fake_check_script(repo, script_body):
    """Track a launcher/check.sh with `script_body`: the export runs it instead of the real gate."""
    (repo / "launcher").mkdir()
    check_script = repo / "launcher" / "check.sh"
    check_script.write_text("#!/bin/sh\n" + script_body + "\n")
    check_script.chmod(0o755)
    git(repo, "add", "-A")
    git(repo, "commit", "-q", "-m", "fake check")


class ExportPublicTreeTest(unittest.TestCase):
    def setUp(self):
        self.temporary_directory = tempfile.TemporaryDirectory()
        base = Path(self.temporary_directory.name)
        self.repo = base / "repo"
        self.repo.mkdir()
        make_repo(self.repo)
        self.first_target = base / "first"
        self.second_target = base / "second"
        self.first_target.mkdir()
        self.second_target.mkdir()

    def tearDown(self):
        self.temporary_directory.cleanup()

    def test_only_tracked_files_arrive_and_two_exports_have_the_same_checksum(self):
        results = [run_cli(self.repo, folder) for folder in (self.first_target, self.second_target)]
        for result in results:
            self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual([".gitignore", "run.sh", "tracked.txt"],
                         sorted(entry.name for entry in self.first_target.iterdir()))
        self.assertTrue(os.access(self.first_target / "run.sh", os.X_OK))
        self.assertEqual(results[0].stdout, results[1].stdout)
        self.assertRegex(results[0].stdout.strip(), r"^[0-9a-f]{64}$")

    def test_checksum_changes_with_content_and_with_the_exec_bit(self):
        export_public_tree.export_tree(self.repo, "main", self.first_target)
        before = export_public_tree.tree_checksum(self.first_target)
        (self.first_target / "run.sh").chmod(0o644)
        self.assertNotEqual(before, export_public_tree.tree_checksum(self.first_target))
        (self.first_target / "run.sh").chmod(0o755)
        (self.first_target / "tracked.txt").write_text("other\n")
        self.assertNotEqual(before, export_public_tree.tree_checksum(self.first_target))

    def test_a_target_with_content_is_refused_and_left_alone(self):
        (self.first_target / "mine.txt").write_text("keep\n")
        result = run_cli(self.repo, self.first_target)
        self.assertNotEqual(0, result.returncode)
        self.assertEqual(["mine.txt"], [entry.name for entry in self.first_target.iterdir()])
        self.assertEqual("keep\n", (self.first_target / "mine.txt").read_text())

    def test_a_missing_or_wrong_target_and_a_bad_ref_give_one_line_messages(self):
        missing = run_cli(self.repo, self.first_target / "nope")
        self.assertIn("does not exist", missing.stderr)
        (self.first_target / "file.txt").write_text("x\n")
        not_a_folder = run_cli(self.repo, self.first_target / "file.txt")
        self.assertIn("is not a folder", not_a_folder.stderr)
        bad_ref = run_cli(self.repo, self.second_target, ref="no-such-ref")
        self.assertIn("is not a commit", bad_ref.stderr)
        for result in (missing, not_a_folder, bad_ref):
            self.assertNotIn("Traceback", result.stderr)

    def test_the_exit_code_of_the_checks_is_passed_on_and_the_checksum_still_printed(self):
        commit_fake_check_script(self.repo, "echo build output; exit 3")
        result = run_cli(self.repo, self.first_target, skip_checks=False)
        self.assertEqual(3, result.returncode, result.stderr)
        self.assertRegex(result.stdout, r"^[0-9a-f]{64}\n$")
        self.assertIn("build output", result.stderr)

    def test_a_failed_extraction_empties_the_target_again(self):
        real_run = subprocess.run

        def tar_fails_halfway(command, **options):
            if command[0] != "tar":
                return real_run(command, **options)
            (self.first_target / "half.txt").write_text("half\n")
            (self.first_target / "half-folder").mkdir()
            raise subprocess.CalledProcessError(2, command)

        with mock.patch.object(export_public_tree.subprocess, "run", tar_fails_halfway):
            with self.assertRaises(SystemExit) as refusal:
                export_public_tree.export_tree(self.repo, "main", self.first_target)
        self.assertIn("the target is empty again", str(refusal.exception))
        self.assertEqual([], list(self.first_target.iterdir()))


if __name__ == "__main__":
    unittest.main()
