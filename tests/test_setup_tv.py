"""tools/setup-tv.py leads a new user to the first connection, against a fake TV (no terminal, no device).

The questions, the reachability check and the probe are injected, so the three ways a connection fails
and the good case run here without a network. One test uses real sockets for the closed-port check.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import importlib.util
import json
from pathlib import Path
import socket
import tempfile
import unittest

from own_tools import own_tools


ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("setup_tv", ROOT / "tools" / "setup-tv.py")
setup_tv = importlib.util.module_from_spec(spec)
with own_tools(ROOT / "tools"):   # leaves no tvtarget of the real tools/ behind for the tests of temp trees
    spec.loader.exec_module(setup_tv)

ADDRESS = "192.168.1.50"
SERIAL = "SN-0123456789"
PROPS = {"ro.product.model": "TA5-Fake", "ro.build.version.release": "14", "ro.build.display.id": "UKN2.241117.001"}


class FakeTV:
    """mode: good, no-answer (wrong address), refused (closed port), rejected (prompt not confirmed)."""

    def __init__(self, mode="good"):
        self.mode, self.reached, self.probed = mode, [], []

    def reach(self, host, port):
        self.reached.append((host, port))
        if self.mode == "no-answer":
            raise TimeoutError
        if self.mode == "refused":
            raise ConnectionRefusedError

    def probe(self, host):
        self.probed.append(host)
        if self.mode == "rejected":
            raise setup_tv.NotConfirmed
        return dict(PROPS, **{"ro.serialno": SERIAL})


class Session:
    """One run with scripted answers: name, Enter after the steps, address."""

    def __init__(self, answers, tv, tvs_dir):
        self.answers, self.said, self.asked = list(answers), [], []
        self.code = setup_tv.run(self.ask, self.said.append, tv.reach, tv.probe, tvs_dir)
        self.text = "\n".join(self.said + self.asked)

    def ask(self, prompt):
        self.asked.append(prompt)
        return self.answers.pop(0)


class SetupTvTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = Path(tmp.name)
        (self.dir / "template.json").write_text(
            '{"tv_host": "192.168.1.50", "channels": ["A"], "tmdb_api_key": ""}', encoding="utf-8")
        self.config = self.dir / "den" / "config.json"

    def start(self, mode, answers=("den", "", ADDRESS)):
        return Session(answers, FakeTV(mode), self.dir)

    def test_good_case_writes_the_file_and_names_the_device(self):
        s = self.start("good")
        self.assertEqual(s.code, 0)
        data = json.loads(self.config.read_text(encoding="utf-8"))
        self.assertEqual(data["tv_host"], ADDRESS)
        self.assertEqual(data["channels"], ["A"])
        for shown in ("TA5-Fake", "14", "UKN2.241117.001"):
            self.assertIn(shown, s.text)
        self.assertIn("developer options", s.text.lower())

    def test_nothing_private_is_printed(self):
        for mode in ("good", "no-answer", "refused", "rejected"):
            s = self.start(mode)
            self.assertNotIn(ADDRESS, s.text, mode)
            self.assertNotIn(SERIAL, s.text, mode)
            if self.config.exists():
                self.config.unlink()

    def test_wrong_address_says_where_to_look_on_the_tv(self):
        s = self.start("no-answer")
        self.assertEqual(s.code, 1)
        self.assertIn("Network", s.said[-1])
        self.assertFalse(self.config.exists())

    def test_closed_port_says_to_switch_on_debugging(self):
        s = self.start("refused")
        self.assertEqual(s.code, 1)
        self.assertIn("USB debugging", s.said[-1])
        self.assertFalse(self.config.exists())

    def test_rejected_prompt_says_to_allow_it(self):
        s = self.start("rejected")
        self.assertEqual(s.code, 1)
        self.assertIn("Allow", s.said[-1])
        self.assertFalse(self.config.exists())

    def test_second_start_leaves_the_file_byte_for_byte(self):
        self.start("good")
        before = self.config.read_bytes()
        tv = FakeTV("good")
        s = Session(["den"], tv, self.dir)
        self.assertEqual(s.code, 0)
        self.assertEqual(self.config.read_bytes(), before)
        self.assertEqual(tv.reached + tv.probed, [])

    def test_bad_name_and_bad_address_stop_before_any_connection(self):
        for answers in (["../x"], ["den", "", "not an address"], ["den", "", "999.1.1.1"]):
            tv = FakeTV("good")
            s = Session(answers, tv, self.dir)
            self.assertEqual(s.code, 2, answers)
            self.assertEqual(tv.reached, [])
            self.assertNotIn(answers[-1], "\n".join(s.said))

    def test_port_in_the_address_is_used(self):
        tv = FakeTV("good")
        Session(["den", "", ADDRESS + ":5600"], tv, self.dir)
        self.assertEqual(tv.reached, [(ADDRESS, 5600)])

    def test_probe_reads_what_tv_py_prints_and_hands_the_address_over_by_environment(self):
        fake = "import os, sys\nassert sys.argv[1:] == ['--probe']\n" \
               "print('ro.product.model = ' + os.environ['TV_HOST'])\nprint('connected')\n" \
               "sys.exit(int(os.environ['TV_HOST'].endswith('.51')))\n"
        with tempfile.TemporaryDirectory() as tools:
            (Path(tools) / "tv.py").write_text(fake)
            real, setup_tv.TOOLS = setup_tv.TOOLS, tools
            try:
                self.assertEqual({"ro.product.model": ADDRESS}, setup_tv.probe(ADDRESS))
                with self.assertRaises(setup_tv.NotConfirmed):
                    setup_tv.probe("192.168.1.51")
            finally:
                setup_tv.TOOLS = real

    def test_reach_tells_open_from_closed_on_real_sockets(self):
        with socket.socket() as server:
            server.bind(("127.0.0.1", 0))
            server.listen(1)
            port = server.getsockname()[1]
            setup_tv.reach("127.0.0.1", port)
        with self.assertRaises(ConnectionRefusedError):
            setup_tv.reach("127.0.0.1", port)


if __name__ == "__main__":
    unittest.main()
