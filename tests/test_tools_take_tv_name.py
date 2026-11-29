"""Every tool that addresses a TV takes its name: `--tv <name>` (or TV=<name>), resolved from tvs/<name>/config.json.

A fake tv.py logs the address each tool was about to use, so the name is checked against the wrong TV: a stale
TV_HOST in the environment must never redirect a call that names a TV. No TV is contacted.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import importlib.util
import io
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

from own_tools import own_tools

ROOT = Path(__file__).resolve().parents[1]
TA5, PEAQ, STALE = "192.0.2.10", "192.0.2.20", "192.0.2.99"

# Stands in for tools/tv.py: logs TV_HOST when a tool connects or runs it as a command, and answers nothing.
FAKE_TV = r'''
import json
import os
import sys

ROOT = os.environ["FAKE_ROOT"]
HOST = os.environ.get("TV_HOST") or sys.exit("TV_HOST is not set")


def log(what):
    with open(os.path.join(ROOT, "log.jsonl"), "a") as f:
        f.write(json.dumps({"host": os.environ.get("TV_HOST"), "what": what}) + "\n")


class Device:
    max_chunk_size = 4096

    def shell(self, command, read_timeout_s=None, decode=True):
        return b"" if not decode else ""

    def close(self):
        pass


def front_package(dumpsys):
    return None


def connect(timeout=120):
    log("connect")
    if os.environ.get("FAKE_DEVICE"):
        return Device()
    raise OSError("fake TV")


if __name__ == "__main__":
    log(" ".join(sys.argv[1:]))
    if "--batch" in sys.argv:
        sys.stdin.read()
'''


class Tree:
    """A copy of tools/ and of the named scripts, the fake tv.py, and two TVs under tvs/."""

    def __init__(self, test, scripts, fake_tv=True):
        self.base = Path(tempfile.mkdtemp())
        test.addCleanup(shutil.rmtree, self.base, ignore_errors=True)
        self.tools = self.base / "tools"
        self.tools.mkdir()
        for name in [*scripts, "tools/tvtarget.py", "tools/tvname.sh"]:
            dst = self.base / name
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(ROOT / name, dst)
        if fake_tv:
            (self.tools / "tv.py").write_text(FAKE_TV)
        python = self.tools / "venv" / "bin" / "python"
        python.parent.mkdir(parents=True)
        python.symlink_to(sys.executable)
        self.add_tv("ta5", {"tv_host": TA5, "channels": ["Das Erste HD"]})
        self.add_tv("peaq", {"tv_host": PEAQ, "channels": ["Das Erste HD", "ZDF HD"]})

    def add_tv(self, name, config):
        (self.base / "tvs" / name).mkdir(parents=True, exist_ok=True)
        (self.base / "tvs" / name / "config.json").write_text(json.dumps(config))

    def run(self, command, cwd=None, **env):
        full = {k: v for k, v in os.environ.items() if k not in ("TV", "TV_HOST", "TV_PORT")}
        full.update(FAKE_ROOT=str(self.base), HOME=str(self.base), **env)
        return subprocess.run(command, cwd=cwd or self.base, env=full, capture_output=True, text=True, timeout=120)

    def hosts(self):
        log = self.base / "log.jsonl"
        return {json.loads(line)["host"] for line in log.read_text().splitlines()} if log.exists() else set()

    def forget(self):
        (self.base / "log.jsonl").unlink(missing_ok=True)


class PythonToolsTest(unittest.TestCase):
    TOOLS = [("bench.py", ["--out-dir", "out"]), ("trace.py", ["cold"]), ("channels.py", ["check"]),
             ("privacy.py", []), ("check.py", ["list.txt"])]

    def setUp(self):
        self.tree = Tree(self, [f"tools/{name}" for name, _ in self.TOOLS] + ["tools/recovery.py"])
        (self.tree.base / "list.txt").write_text("# My TV\ncom.example.app\n")

    def call(self, script, args, **env):
        command = [sys.executable, str(self.tree.tools / script), *args]
        return self.tree.run(command, FAKE_DEVICE="1" if script == "bench.py" else "", **env)

    def test_the_name_wins_over_a_stale_address(self):
        for script, args in self.TOOLS:
            with self.subTest(tool=script):
                self.tree.forget()
                result = self.call(script, ["--tv", "peaq", *args], TV_HOST=STALE)
                self.assertEqual(self.tree.hosts(), {PEAQ}, result.stdout + result.stderr)

    def test_the_name_in_the_environment_is_enough(self):
        for script, args in self.TOOLS:
            with self.subTest(tool=script):
                self.tree.forget()
                result = self.call(script, args, TV="ta5")
                self.assertEqual(self.tree.hosts(), {TA5}, result.stdout + result.stderr)

    def test_an_unknown_name_contacts_no_tv_and_says_so(self):
        for script, args in self.TOOLS:
            with self.subTest(tool=script):
                self.tree.forget()
                result = self.call(script, ["--tv", "attic", *args], TV_HOST=STALE)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("attic", result.stdout + result.stderr)
                self.assertEqual(self.tree.hosts(), set())

    def test_channels_come_from_the_tvs_file(self):
        spec = importlib.util.spec_from_file_location("channels_by_name", self.tree.tools / "channels.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        own = own_tools(self.tree.tools)   # names_of_tv imports tvtarget when called
        own.__enter__()
        self.addCleanup(own.__exit__, None, None, None)
        self.assertEqual(module.names_of_tv("peaq"), ["Das Erste HD", "ZDF HD"])
        self.tree.add_tv("bare", {"tv_host": "192.0.2.30"})
        with self.assertRaises(module.Stop) as raised:
            module.names_of_tv("bare")
        self.assertIn("channels", str(raised.exception))
        (self.tree.base / "tvs" / "bare" / "config.json").write_text("not json")
        for name in ("bare", "attic", "../peaq"):   # broken file, no file, a name that leaves tvs/
            with self.subTest(name=name), self.assertRaises(module.Stop):
                module.names_of_tv(name)


class SmallToolsTest(unittest.TestCase):
    """Tools that make no ADB call of their own are loaded in this process; tv.py with adb_shell stubbed."""

    def setUp(self):
        self.tree = Tree(self, ["tools/adb-closed.py", "tools/relay.py", "tools/tv.py"], fake_tv=False)

    def load(self, name):
        spec = importlib.util.spec_from_file_location("small_" + name.replace("-", "_"), self.tree.tools / name)
        module = importlib.util.module_from_spec(spec)
        stubs = {n: mock.MagicMock() for n in ("adb_shell", "adb_shell.auth", "adb_shell.adb_device",
                                              "adb_shell.auth.keygen", "adb_shell.auth.sign_pythonrsa")}
        with own_tools(self.tree.tools), mock.patch.dict(sys.modules, stubs):
            spec.loader.exec_module(module)
        return module

    def run_main(self, module, argv, env):
        with mock.patch.dict(os.environ, env, clear=True), mock.patch.object(sys, "argv", ["x", *argv]), \
                own_tools(self.tree.tools):
            return module.main()

    def test_adb_closed_checks_the_named_tv(self):
        module = self.load("adb-closed.py")
        with mock.patch.object(module.socket, "create_connection", side_effect=ConnectionRefusedError) as connect:
            self.assertEqual(self.run_main(module, ["--tv", "peaq"], {"TV_HOST": STALE}), 0)
        connect.assert_called_once_with((PEAQ, 5555), timeout=module.TIMEOUT_S)
        with mock.patch.object(module.socket, "create_connection", side_effect=ConnectionRefusedError) as connect:
            self.assertEqual(self.run_main(module, ["--tv", "peaq", "5600"], {"TV_HOST": STALE}), 0)
        connect.assert_called_once_with((PEAQ, 5600), timeout=module.TIMEOUT_S)   # the port, not a host named 5600

    def test_relay_forwards_to_the_named_tv(self):
        module = self.load("relay.py")
        out = io.StringIO()
        with mock.patch.object(module, "serve", side_effect=KeyboardInterrupt), mock.patch("sys.stdout", out):
            self.run_main(module, ["--tv", "peaq", "--port", "0"], {"TV_HOST": STALE})
        self.assertIn(f"-> {PEAQ}:5555", out.getvalue())

    def test_tv_py_connects_to_the_named_tv(self):
        with mock.patch.dict(os.environ, {"TV_HOST": STALE}), mock.patch.object(sys, "argv", ["tv.py", "--tv", "peaq", "--probe"]):
            module = self.load("tv.py")
            self.assertEqual(module.HOST, PEAQ)
            self.assertEqual(sys.argv, ["tv.py", "--probe"], "the switch is consumed before the command is read")


class ScriptsTest(unittest.TestCase):
    """The shell scripts: the name decides, and the TV they talk to is the one in its file."""

    def setUp(self):
        self.tree = Tree(self, ["tools/disable.sh", "tools/restore.sh", "tools/recovery.py", "tools/b64push.py",
                                "launcher/build-and-install.sh", ".claude/skills/tv-deploy/deploy.sh",
                                "tools/theme.sh"])
        self.list = self.tree.base / "list.txt"
        self.list.write_text("# My TV\ncom.example.app\n")
        # A launcher folder the install script stops in, before it builds anything: this TV is older than minSdk.
        app = self.tree.base / "launcher" / "app"
        app.mkdir()
        (app / "build.gradle").write_text("android {\n    minSdk 26\n}\n")

    def bash(self, script, *args, **env):
        return self.tree.run(["bash", str(self.tree.base / script), *args], **env)

    def test_disable_and_restore_reach_the_named_tv_only(self):
        for script in ("tools/disable.sh", "tools/restore.sh"):
            with self.subTest(script=script):
                self.tree.forget()
                result = self.bash(script, "--tv", "peaq", str(self.list), TV_HOST=STALE)
                self.assertEqual(self.tree.hosts(), {PEAQ}, result.stdout + result.stderr)

    def test_the_install_reaches_the_named_tv_only(self):
        result = self.bash("launcher/build-and-install.sh", "--tv", "peaq", TV_HOST=STALE)
        self.assertEqual(self.tree.hosts(), {PEAQ}, result.stdout + result.stderr)

    def test_the_deploy_skill_reaches_the_named_tv_only(self):
        result = self.bash(".claude/skills/tv-deploy/deploy.sh", "--tv", "peaq", TV_HOST=STALE)
        self.assertEqual(self.tree.hosts(), {PEAQ}, result.stdout + result.stderr)

    def test_the_deploy_skill_takes_no_profile_before_or_after_the_name(self):
        for args in (["--no-profile", "--tv", "peaq"], ["--tv", "peaq", "--no-profile"]):
            with self.subTest(args=args):
                self.tree.forget()
                result = self.bash(".claude/skills/tv-deploy/deploy.sh", *args, TV_HOST=STALE)
                self.assertEqual(self.tree.hosts(), {PEAQ}, result.stdout + result.stderr)

    def test_the_deploy_skill_ignores_a_stale_address_beside_the_name(self):
        result = self.bash(".claude/skills/tv-deploy/deploy.sh", TV="ta5", TV_HOST=STALE)
        self.assertEqual(self.tree.hosts(), {TA5}, result.stdout + result.stderr)

    def test_the_name_in_the_environment_is_enough(self):
        result = self.bash("tools/disable.sh", str(self.list), TV="ta5")
        self.assertEqual(self.tree.hosts(), {TA5}, result.stdout + result.stderr)

    def test_an_unknown_name_stops_before_any_tv_is_asked(self):
        for script, args in (("tools/disable.sh", [str(self.list)]), ("tools/restore.sh", [str(self.list)]),
                             ("launcher/build-and-install.sh", []), (".claude/skills/tv-deploy/deploy.sh", [])):
            with self.subTest(script=script):
                result = self.bash(script, "--tv", "attic", *args, TV_HOST=STALE)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("attic", result.stdout + result.stderr)
                self.assertEqual(self.tree.hosts(), set())


@unittest.skipUnless(shutil.which("pwsh"), "pwsh is not installed: the PowerShell twins are not run here")
class PowerShellTwinsTest(unittest.TestCase):
    """The .ps1 twins under PowerShell. Off Windows only the parts that build their paths with Join-Path run to
    the end (disable.ps1, restore.ps1); theme.ps1 and build-and-install.ps1 are parsed and asked for an unknown TV."""

    TWINS = ["tools/disable.ps1", "tools/restore.ps1", "tools/theme.ps1", "launcher/build-and-install.ps1"]

    def setUp(self):
        self.tree = Tree(self, [*self.TWINS, "tools/recovery.py"])
        scripts = self.tree.tools / "venv" / "Scripts"   # where the twins look for Python
        scripts.mkdir(parents=True, exist_ok=True)
        (scripts / "python.exe").symlink_to(sys.executable)
        self.list = self.tree.base / "list.txt"
        self.list.write_text("# My TV\ncom.example.app\n")

    def pwsh(self, *args, **env):
        quiet = {"POWERSHELL_TELEMETRY_OPTOUT": "1", "POWERSHELL_UPDATECHECK": "Off", "NO_COLOR": "1"}
        return self.tree.run(["pwsh", "-NoLogo", "-NoProfile", "-NonInteractive", *args], **quiet, **env)

    def test_every_twin_parses(self):
        check = ("$e = $null; [void][System.Management.Automation.Language.Parser]::ParseFile($env:TWIN, "
                 "[ref]$null, [ref]$e); $e | ForEach-Object { \"$($_.Extent.StartLineNumber): $($_.Message)\" }; "
                 "exit $e.Count")
        for twin in self.TWINS:
            with self.subTest(twin=twin):
                result = self.pwsh("-Command", check, TWIN=str(self.tree.base / twin))
                self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_disable_and_restore_reach_the_named_tv_only(self):
        for twin in ("tools/disable.ps1", "tools/restore.ps1"):
            with self.subTest(twin=twin):
                self.tree.forget()
                result = self.pwsh("-File", str(self.tree.base / twin), "-TvName", "peaq", str(self.list),
                                   TV_HOST=STALE)
                self.assertEqual(self.tree.hosts(), {PEAQ}, result.stdout + result.stderr)

    def test_an_unknown_name_stops_before_any_tv_is_asked(self):
        for twin in self.TWINS:
            with self.subTest(twin=twin):
                args = [str(self.list)] if twin in ("tools/disable.ps1", "tools/restore.ps1") else []
                result = self.pwsh("-File", str(self.tree.base / twin), "-TvName", "attic", *args, TV_HOST=STALE)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("attic", result.stdout + result.stderr)
                self.assertEqual(self.tree.hosts(), set())


class OldFoldersTest(unittest.TestCase):
    ALLOWED = {".gitignore", "AGENTS.md", "tests/test_public_tree.py", "tests/test_tools_take_tv_name.py"}

    def test_no_tool_skill_or_doc_reads_the_old_local_folders(self):
        tracked = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True).stdout.split("\n")
        pattern = re.compile(r"themes-local|(?<![\w/.-])work/")
        found = []
        for name in tracked:
            path = ROOT / name
            if not name or name in self.ALLOWED or name.startswith("launcher/app/src") or not path.is_file():
                continue
            try:
                text = path.read_text(encoding="utf-8")
            except UnicodeDecodeError:
                continue
            found += [f"{name}:{n}" for n, line in enumerate(text.split("\n"), 1) if pattern.search(line)]
        self.assertEqual(found, [])

    def test_install_ta5_is_gone(self):
        self.assertFalse((ROOT / "install-ta5.sh").exists())


if __name__ == "__main__":
    unittest.main()
