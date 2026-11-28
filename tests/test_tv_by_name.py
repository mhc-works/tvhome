"""A TV is addressed by name: tvs/<name>/config.json holds its address and its profile.

tools/tvtarget.py turns the name into the address; tools/theme.sh --tv <name> pushes the file to that TV.
No TV is contacted: the fake tv.py only records which address it was asked to use.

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
TOOLS = ROOT / "tools"
TEMPLATE = ROOT / "tvs" / "template.json"

# Stands in for tools/tv.py: resolves the target exactly as the real one does, logs it, and "pushes" into a
# folder named after the host, so a push to the wrong TV shows up as a file in the wrong folder.
FAKE_TV = r'''
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import tvtarget

HOST = tvtarget.raw_host(os.environ)
ROOT = os.environ["FAKE_ROOT"]
args = sys.argv[1:]
with open(os.path.join(ROOT, "log.jsonl"), "a") as f:
    f.write(json.dumps({"host": HOST, "args": args}) + "\n")
if args and args[0] == "--push":
    dst = os.path.join(ROOT, "tv-" + HOST.replace(":", "_"), args[2].lstrip("/"))
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(args[1], "rb") as src, open(dst, "wb") as out:
        out.write(src.read())
'''


class TvByNameTest(unittest.TestCase):
    def setUp(self):
        self.base = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.base, ignore_errors=True)
        self.tools = self.base / "tools"
        self.tools.mkdir()
        for name in ("theme.sh", "b64push.py", "tvtarget.py"):
            shutil.copy2(TOOLS / name, self.tools / name)
        (self.tools / "tv.py").write_text(FAKE_TV)
        venv = self.tools / "venv" / "bin"
        venv.mkdir(parents=True)
        (venv / "python").symlink_to(sys.executable)
        self.tvs = self.base / "tvs"
        self.add_tv("ta5", {"tv_host": "192.0.2.10", "background": "#101418"})
        self.add_tv("peaq", {"tv_host": "192.0.2.20", "background": "#202428"})

    def add_tv(self, name, config):
        (self.tvs / name).mkdir(parents=True)
        (self.tvs / name / "config.json").write_text(json.dumps(config))

    def run_script(self, script, *args, **env):
        full = {k: v for k, v in os.environ.items() if k not in ("TV", "TV_HOST", "TV_PORT")}
        full.update({"FAKE_ROOT": str(self.base)}, **env)
        command = ["bash" if script.endswith(".sh") else sys.executable, str(self.tools / script), *args]
        return subprocess.run(command, env=full, capture_output=True, text=True, timeout=120, cwd=self.base)

    def hosts_asked(self):
        log = self.base / "log.jsonl"
        return {json.loads(line)["host"] for line in log.read_text().splitlines()} if log.exists() else set()

    def test_theme_push_by_name_reaches_that_tv_only(self):
        result = self.run_script("theme.sh", "--tv", "peaq", TV_HOST="192.0.2.99")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), {"192.0.2.20"}, "the name wins over a stale TV_HOST")
        pushed = self.base / "tv-192.0.2.20" / "data/local/tmp/cyt-theme-config.json"
        self.assertEqual(json.loads(pushed.read_text())["background"], "#202428")
        self.assertFalse((self.base / "tv-192.0.2.10").exists(), "nothing reaches the other TV")

    def test_the_other_name_reaches_the_other_tv(self):
        result = self.run_script("theme.sh", "--tv", "ta5")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), {"192.0.2.10"})

    def test_unknown_name_says_so_and_touches_no_tv(self):
        result = self.run_script("theme.sh", "--tv", "livingroom")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("livingroom", result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), set())

    def test_missing_file_says_so(self):
        (self.tvs / "attic").mkdir()
        result = self.run_script("theme.sh", "--tv", "attic")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("config.json", result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), set())

    def test_unreadable_file_gives_a_message_not_a_traceback(self):
        (self.tvs / "attic" / "config.json").mkdir(parents=True)   # a folder where the file should be
        result = self.run_script("theme.sh", "--tv", "attic")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("cannot read tvs/attic/config.json", result.stderr)
        self.assertNotIn("Traceback", result.stderr)

    def test_a_theme_folder_after_the_name_is_refused(self):
        result = self.run_script("theme.sh", "--tv", "ta5", "themes/aurora")
        self.assertEqual(result.returncode, 2)
        self.assertEqual(self.hosts_asked(), set())

    def test_reset_by_name_resets_that_tv_and_pushes_no_profile(self):
        result = self.run_script("theme.sh", "--tv", "peaq", "--reset", TV_HOST="192.0.2.99")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), {"192.0.2.20"})
        self.assertFalse((self.base / "tv-192.0.2.20" / "data/local/tmp/cyt-theme-config.json").exists())

    def test_file_without_address_never_borrows_another_address(self):
        self.add_tv("garage", {"background": "#000000"})
        result = self.run_script("theme.sh", "--tv", "garage", TV_HOST="192.0.2.99")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("tv_host", result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), set())

    def test_empty_address_counts_as_missing(self):
        self.add_tv("garage", {"tv_host": "  "})
        result = self.run_script("theme.sh", "--tv", "garage")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("tv_host", result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), set())

    def test_a_name_cannot_leave_the_tvs_folder(self):
        (self.base / "outside").mkdir()
        (self.base / "outside" / "config.json").write_text('{"tv_host": "192.0.2.77"}')
        result = self.run_script("theme.sh", "--tv", "../outside")
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(self.hosts_asked(), set())

    def test_a_name_and_a_different_address_stop_the_call(self):
        result = self.run_script("tv.py", "--probe", TV="ta5", TV_HOST="192.0.2.20")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("different TVs", result.stderr)
        self.assertEqual(self.hosts_asked(), set())
        self.assertEqual(self.run_script("tv.py", "--probe", TV="ta5", TV_HOST="192.0.2.10").returncode, 0)

    def test_address_in_the_environment_still_works(self):
        result = self.run_script("theme.sh", str(self.tvs / "ta5"), TV_HOST="192.0.2.30")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.hosts_asked(), {"192.0.2.30"})

    def test_tv_name_in_the_environment_resolves_for_the_client(self):
        result = self.run_script("tvtarget.py", TV="ta5")
        self.assertEqual(result.stdout.strip(), "192.0.2.10", result.stderr)


class TemplateTest(unittest.TestCase):
    def test_template_is_valid_json_without_a_real_address_or_key(self):
        data = json.loads(TEMPLATE.read_text(encoding="utf-8"))
        self.assertEqual(data["tv_host"], "192.168.1.50")
        self.assertEqual(data["tmdb_api_key"], "")

    def test_only_the_template_and_its_readme_are_tracked(self):
        tracked = subprocess.run(["git", "ls-files", "tvs"], cwd=ROOT, capture_output=True, text=True).stdout.split()
        self.assertEqual(sorted(tracked), ["tvs/README.md", "tvs/template.json"])


if __name__ == "__main__":
    unittest.main()
