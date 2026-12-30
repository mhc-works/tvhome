"""Static rules for every workflow in .github/workflows, read as text (no YAML parser: the repo adds no dependency).

Every `uses:` is pinned to a full commit SHA, and the emulator smoke job runs only on a PR labelled `release`.
A new workflow is covered by the pin test with no edit; a new rule for one workflow goes in the table below.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import os
import re
import shutil
import subprocess
import tempfile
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
        # Our own shared workflow has no version tags: its comment names the branch and the day.
        for workflow_file in WORKFLOW_FILES:
            for line in workflow_file.read_text().splitlines():
                if USES_LINE.match(line):
                    with self.subTest(workflow=workflow_file.name, line=line.strip()):
                        self.assertRegex(line, r"#\s*(v\d|main, \d{4}-\d\d-\d\d)")

    def test_emulator_job_runs_only_on_the_release_label(self):
        text = EMULATOR_WORKFLOW.read_text()
        self.assertRegex(text, r"(?m)^\s+if:\s*contains\(github\.event\.pull_request\.labels\.\*\.name,\s*'release'\)"
                                 r"\s*&&\s*\(github\.event\.action != 'labeled' \|\| github\.event\.label\.name == 'release'\)")
        for event in ("opened", "reopened", "synchronize", "labeled"):
            self.assertIn(event, text)
        self.assertIn("android-emulator-runner@", text)

    def test_emulator_concurrency_sits_on_the_job(self):
        text = EMULATOR_WORKFLOW.read_text()
        self.assertNotRegex(text, r"(?m)^concurrency:")
        self.assertRegex(text, r"(?m)^    concurrency:\n      group: emulator-smoke-")

    def test_emulator_job_calls_the_smoke_script(self):
        self.assertIn("emulator-smoke.sh", EMULATOR_WORKFLOW.read_text())


# A fake adb records every call, prints $FAKE_LOGCAT for "logcat -d", $FAKE_FRONT as the resumed activity and
# for each UI dump the next line of $FAKE_SCREENS as the button on screen ("Recent apps", no dialog, once empty);
# a fake sleep returns at once.
FAKE_ADB = """#!/usr/bin/env bash
echo "$*" >> "$FAKE_CALLS"
case "$*" in
    "logcat -d"*) cat "$FAKE_LOGCAT" ;;
    "shell dumpsys activity activities") echo "  mResumedActivity: ActivityRecord{1 u0 $FAKE_FRONT t5}" ;;
    "shell uiautomator dump /sdcard/window.xml") echo "UI hierchary dumped to: /sdcard/window.xml" ;;
    "exec-out cat /sdcard/window.xml")
        [ -z "${FAKE_DUMP_BROKEN:-}" ] || exit 0
        text=$(head -1 "$FAKE_SCREENS"); sed -i 1d "$FAKE_SCREENS"
        printf '<hierarchy><node index="0" text="%s" class="android.widget.Button" bounds="[100,200][300,400]"/></hierarchy>\\n' "${text:-Recent apps}" ;;
esac
"""
OUR_LAUNCHER = "com.mhc_works.tvhome/.MainActivity"
CLEAN_LOG = "11-28 10:00:00.000  100  100 I ActivityManager: Start proc com.mhc_works.tvhome\n"
OTHER_CRASH = ("11-28 10:00:01.000  200  200 E AndroidRuntime: FATAL EXCEPTION: main\n"
               "11-28 10:00:01.000  200  200 E AndroidRuntime: Process: com.android.systemui, PID: 200\n")
OUR_CRASH = ("11-28 10:00:01.000  300  300 E AndroidRuntime: FATAL EXCEPTION: main\n"
             "11-28 10:00:01.000  300  300 E AndroidRuntime: Process: com.mhc_works.tvhome, PID: 300\n")
OUR_NATIVE_CRASH = ("11-28 10:00:03.000  500  500 F libc    : Fatal signal 11 (SIGSEGV), code 1, fault addr 0x0 in tid 500 (main), "
                    "pid 500 (com.mhc_works.tvhome)\n")
OTHER_NATIVE_CRASH = ("11-28 10:00:03.000  600  600 F libc    : Fatal signal 11 (SIGSEGV), code 1, fault addr 0x0 in tid 600 (main), "
                      "pid 600 (com.android.systemui)\n")
OUR_ANR = "11-28 10:00:02.000  400  400 E ActivityManager: ANR in com.mhc_works.tvhome (.MainActivity)\n"


class EmulatorSmokeScriptTest(unittest.TestCase):
    def run_script(self, log, front=OUR_LAUNCHER, screens=("DECLINE", "Don't ask again", "DON'T ASK AGAIN"),
                   dump_broken=""):
        folder = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, folder, ignore_errors=True)
        fake_bin = folder / "bin"
        fake_bin.mkdir()
        for name, body in (("adb", FAKE_ADB), ("sleep", "#!/usr/bin/env bash\n")):
            (fake_bin / name).write_text(body)
            (fake_bin / name).chmod(0o755)
        (folder / "logcat").write_text(log)
        (folder / "screens").write_text("".join(f"{screen}\n" for screen in screens))
        environment = dict(os.environ, PATH=f"{fake_bin}:{os.environ['PATH']}",
                           FAKE_CALLS=str(folder / "calls"), FAKE_LOGCAT=str(folder / "logcat"),
                           FAKE_FRONT=front, FAKE_SCREENS=str(folder / "screens"), FAKE_DUMP_BROKEN=dump_broken)
        result = subprocess.run(["bash", str(EMULATOR_SCRIPT), "app.apk", str(folder / "out")], env=environment,
                                capture_output=True, text=True, timeout=60)
        self.assertTrue((folder / "out" / "logcat.txt").exists())
        return result, (folder / "calls").read_text().splitlines()

    def test_a_clean_log_passes_and_presses_every_direction_in_order(self):
        result, calls = self.run_script(CLEAN_LOG)
        self.assertEqual(result.returncode, 0, result.stderr)
        presses = [call.rsplit("_", 1)[1] for call in calls if call.startswith("shell input keyevent")]
        self.assertEqual(presses, [d for d in ("UP", "DOWN", "LEFT", "RIGHT") for _ in range(8)])

    def test_each_first_start_dialog_is_answered_with_a_tap_on_its_button(self):
        result, calls = self.run_script(CLEAN_LOG)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual([call for call in calls if call.startswith("shell input tap")], ["shell input tap 200 300"] * 3)

    def test_a_broken_ui_dump_fails_instead_of_reading_as_no_dialog(self):
        result = self.run_script(CLEAN_LOG, dump_broken="yes")[0]
        self.assertEqual(result.returncode, 1)
        self.assertIn("UI dump failed", result.stderr)

    def test_a_dialog_that_never_goes_away_fails(self):
        result = self.run_script(CLEAN_LOG, screens=["Decline"] * 20)[0]
        self.assertEqual(result.returncode, 1)
        self.assertIn("still open", result.stderr)

    def test_another_app_in_front_at_the_end_fails(self):
        self.assertEqual(self.run_script(CLEAN_LOG, front="com.google.android.tvlauncher/.MainActivity")[0].returncode, 1)

    def test_a_crash_of_another_app_passes(self):
        self.assertEqual(self.run_script(OTHER_CRASH)[0].returncode, 0)

    def test_a_crash_of_the_launcher_fails(self):
        self.assertEqual(self.run_script(OUR_CRASH)[0].returncode, 1)

    def test_an_anr_of_the_launcher_fails(self):
        self.assertEqual(self.run_script(OUR_ANR)[0].returncode, 1)

    def test_a_native_crash_of_the_launcher_fails(self):
        self.assertEqual(self.run_script(OUR_NATIVE_CRASH)[0].returncode, 1)

    def test_a_native_crash_of_another_app_passes(self):
        self.assertEqual(self.run_script(OTHER_NATIVE_CRASH)[0].returncode, 0)


if __name__ == "__main__":
    unittest.main()
