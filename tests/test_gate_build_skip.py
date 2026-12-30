"""launcher/check.sh builds the launcher only when something under launcher/ differs from origin/main or --force-build
is given, and it drops a git hook's environment before anything runs.

The real check.sh runs in a temp repository with a fake gradlew that records its call and writes a small APK.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
GRADLEW = """#!/usr/bin/env bash
touch "$(dirname "$0")/../gradle-ran"
# names only, never values; the keystore file must exist when the build reads it
env | cut -d= -f1 | grep -E '^(TVHOME|ANDROID_KEYSTORE)_' | sort > "$(dirname "$0")/../gradle-env"
[ -z "${ANDROID_KEYSTORE_FILE:-}" ] || [ -f "$ANDROID_KEYSTORE_FILE" ] || echo missing > "$(dirname "$0")/../gradle-env"
echo "$*" > "$(dirname "$0")/../gradle-args"
mkdir -p app/build/outputs/apk/release && echo apk > app/build/outputs/apk/release/app-release.apk
"""
# What the test inside the temp repo sees of the hook's environment.
PROBE = """import os, unittest
class T(unittest.TestCase):
    def test_no_hook_environment(self):
        self.assertNotIn("GIT_DIR", os.environ)
"""


class GateBuildSkipTest(unittest.TestCase):
    def setUp(self):
        self.repo = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.repo, ignore_errors=True)
        self.env = {k: v for k, v in os.environ.items() if not k.startswith(("GIT_", "TVHOME_", "ANDROID_KEYSTORE_"))}   # the outer gate exports a key
        for folder in ("launcher", "tools", "tests"):
            (self.repo / folder).mkdir()
        shutil.copy2(ROOT / "launcher" / "check.sh", self.repo / "launcher" / "check.sh")
        shutil.copy2(ROOT / "launcher" / "apk-size-gate.sh", self.repo / "launcher" / "apk-size-gate.sh")
        shutil.copy2(ROOT / "launcher" / "throwaway-key.sh", self.repo / "launcher" / "throwaway-key.sh")
        shutil.copy2(ROOT / "tools" / "scan_tree.py", self.repo / "tools" / "scan_tree.py")
        gradlew = self.repo / "launcher" / "gradlew"
        gradlew.write_text(GRADLEW)
        gradlew.chmod(0o755)
        (self.repo / "tests" / "test_probe.py").write_text(PROBE)
        (self.repo / ".gitignore").write_text("gradle-ran\nlauncher/app/\n__pycache__/\n")
        for command in (["init", "-q"], ["add", "-A"],
                        ["-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-qm", "base"],
                        ["update-ref", "refs/remotes/origin/main", "HEAD"]):
            subprocess.run(["git", *command], cwd=self.repo, check=True, env=self.env)

    def gate(self, *arguments, **env):
        return subprocess.run(["bash", str(self.repo / "launcher" / "check.sh"), *arguments], cwd=self.repo, text=True,
                              capture_output=True, timeout=120, env=dict(self.env, **env))

    def test_nothing_changed_under_launcher_skips_the_build(self):
        (self.repo / "tools" / "note.txt").write_text("a tools change\n")
        result = self.gate()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("build skipped", result.stdout)
        self.assertFalse((self.repo / "gradle-ran").exists())

    def test_force_build_builds_an_unchanged_launcher(self):
        # The release workflow checks main itself, where launcher/ never differs from origin/main.
        result = self.gate("--force-build")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertTrue((self.repo / "gradle-ran").exists())

    def test_an_unknown_argument_stops_the_gate(self):
        self.assertEqual(self.gate("--force").returncode, 2)

    def test_a_change_under_launcher_builds(self):
        for name in ("tracked", "untracked"):
            with self.subTest(change=name):
                (self.repo / "gradle-ran").unlink(missing_ok=True)
                target = self.repo / "launcher" / ("check.sh" if name == "tracked" else "new.txt")
                with target.open("a") as f:
                    f.write("# changed\n")
                result = self.gate()
                self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
                self.assertTrue((self.repo / "gradle-ran").exists())
                subprocess.run(["git", "checkout", "-q", "--", "launcher"], cwd=self.repo, check=True, env=self.env)
                (self.repo / "launcher" / "new.txt").unlink(missing_ok=True)

    SETTINGS = ["TVHOME_APP_SIGNING_KEYSTORE_PATH", "TVHOME_APP_SIGNING_KEYSTORE_PASSWORD",
                "ANDROID_KEYSTORE_FILE", "ANDROID_KEYSTORE_PASSWORD"]

    def build_with(self, **env):
        with (self.repo / "launcher" / "new.txt").open("a") as f:
            f.write("changed\n")
        return self.gate(**env)

    def test_a_build_without_a_key_gets_a_throwaway_one_and_says_so(self):
        result = self.build_with()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("throwaway", result.stdout)
        self.assertEqual(set(self.SETTINGS), set((self.repo / "gradle-env").read_text().split()))
        self.assertIn("bundleRelease", (self.repo / "gradle-args").read_text())

    def test_a_configured_key_is_left_alone(self):
        result = self.build_with(TVHOME_APP_SIGNING_KEYSTORE_PATH="/nonexistent/own.key",
                                 ANDROID_KEYSTORE_FILE="/nonexistent/up.key",
                                 TVHOME_APP_SIGNING_KEYSTORE_PASSWORD="x", ANDROID_KEYSTORE_PASSWORD="x")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertNotIn("throwaway", result.stdout)
        self.assertEqual("missing", (self.repo / "gradle-env").read_text().strip())

    def test_a_hooks_git_environment_does_not_reach_the_tests(self):
        elsewhere = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, elsewhere, ignore_errors=True)
        result = self.gate(GIT_DIR=elsewhere)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
