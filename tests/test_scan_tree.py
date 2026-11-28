"""tools/scan_tree.py finds private values in the files git tracks, and names file, line and pattern, never the value.

The hit values are built at run time from parts, so this file holds nothing the scanner itself would flag.
"""
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import scan_tree  # noqa: E402

# pattern name -> (a hit line, a placeholder line that must pass)
CASES = {
    "ipv4": (".".join(["203", "0", "113", "7"]), ".".join(["192", "168", "1", "50"])),
    "mac": (":".join(["aa", "bb", "cc", "dd", "ee", "01"]), ":".join(["00"] * 6)),
    "email": ("me" + "@" + "mail.test", "me" + "@" + "example.com"),
    "home-path": ("/".join(["", "home", "someone", "x"]), "/".join(["", "home", "<name>", "x"])),
    "private-key": ("-----BEGIN " + "RSA PRIVATE KEY-----", "-----BEGIN " + "PUBLIC KEY-----"),
    "api-key": ("tmdb_api" + "_key = " + "abc123def", "tmdb_api" + "_key = " + '""'),
}


def make_repo(files):
    tmp = tempfile.TemporaryDirectory()
    root = Path(tmp.name)
    subprocess.run(["git", "init", "-q"], cwd=root, check=True, env=scan_tree.GIT_ENV)
    for name, text in files.items():
        (root / name).write_text(text, encoding="utf-8")
    subprocess.run(["git", "add", "-A"], cwd=root, check=True, env=scan_tree.GIT_ENV)
    return tmp, root


def run_cli(root):
    return subprocess.run([sys.executable, str(ROOT / "tools" / "scan_tree.py"), str(root)],
                          capture_output=True, text=True)


class ScanTreeTest(unittest.TestCase):
    def test_each_pattern_hits_its_file_and_passes_its_placeholder(self):
        for name, (hit, placeholder) in CASES.items():
            with self.subTest(pattern=name):
                tmp, root = make_repo({"hit.txt": "ok\n" + hit + "\n", "fine.txt": placeholder + "\n"})
                with tmp:
                    self.assertEqual([("hit.txt", 2, name)], scan_tree.scan(root))

    def test_api_key_in_json_and_xml_form_is_found(self):
        value = "abc123" + "def456"
        lines = ['"tmdb_api' + '_key": "' + value + '"', '<string name="omdb_api' + '_key">' + value + "</string>",
                 '"tmdb_api' + '_key": ""']
        tmp, root = make_repo({"a.txt": "\n".join(lines) + "\n"})
        with tmp:
            self.assertEqual([("a.txt", 1, "api-key"), ("a.txt", 2, "api-key")], scan_tree.scan(root))

    def test_code_that_reads_a_key_is_not_a_key(self):
        lines = ["String tmdb_api" + "_key = readKey();", "tmdb_api" + "_key = config.optString(name)"]
        tmp, root = make_repo({"a.txt": "\n".join(lines) + "\n"})
        with tmp:
            self.assertEqual([], scan_tree.scan(root))

    def test_only_the_exact_placeholders_pass(self):
        lines = [".".join(("127", "0", "0", "10")), "me" + "@" + "noreply.mail.test", "noreply.me" + "@" + "mail.test"]
        tmp, root = make_repo({"a.txt": "\n".join(lines) + "\n"})
        with tmp:
            self.assertEqual([("a.txt", 1, "ipv4"), ("a.txt", 2, "email"), ("a.txt", 3, "email")], scan_tree.scan(root))

    def test_a_keystore_file_is_found_by_its_name_and_a_placeholder_passes(self):
        files = {"a.jks": "x\n", "b.KEYSTORE": "x\n", "c.p12": "x\n", "keystore.properties.example": "x\n"}
        tmp, root = make_repo(files)
        with tmp:
            self.assertEqual([("a.jks", 1, "keystore-file"), ("b.KEYSTORE", 1, "keystore-file"),
                              ("c.p12", 1, "keystore-file")], scan_tree.scan(root))

    def test_a_folder_without_git_is_scanned_whole(self):
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp) / "docs").mkdir()
            (Path(tmp) / "docs" / "a.txt").write_text(CASES["ipv4"][0] + "\n", encoding="utf-8")
            self.assertEqual([("docs/a.txt", 1, "ipv4")], scan_tree.scan(tmp))

    def test_a_text_file_with_one_bad_byte_is_still_read(self):
        tmp, root = make_repo({"ok.txt": "ok\n"})
        with tmp:
            (root / "dump.txt").write_bytes(b"caf\xe9\n" + CASES["home-path"][0].encode() + b"\n")
            subprocess.run(["git", "add", "dump.txt"], cwd=root, check=True, env=scan_tree.GIT_ENV)
            self.assertEqual([("dump.txt", 2, "home-path")], scan_tree.scan(root))

    def test_placeholder_addresses_pass(self):
        lines = [".".join(p) for p in (("127", "0", "0", "1"), ("192", "0", "2", "9"), ("0", "0", "0", "0"))]
        tmp, root = make_repo({"a.txt": "\n".join(lines) + "\n"})
        with tmp:
            self.assertEqual([], scan_tree.scan(root))

    def test_noreply_address_passes(self):
        tmp, root = make_repo({"a.txt": "1+me" + "@users.noreply.github.com\n"})
        with tmp:
            self.assertEqual([], scan_tree.scan(root))

    def test_untracked_and_binary_files_are_skipped(self):
        tmp, root = make_repo({"a.txt": "clean\n"})
        with tmp:
            (root / "untracked.txt").write_text(CASES["email"][0], encoding="utf-8")
            (root / "b.bin").write_bytes(b"\xff\x00" + CASES["email"][0].encode())
            subprocess.run(["git", "add", "b.bin"], cwd=root, check=True, env=scan_tree.GIT_ENV)
            self.assertEqual([], scan_tree.scan(root))

    def test_exception_is_per_file_and_pattern(self):
        tmp, root = make_repo({"a.txt": CASES["ipv4"][0] + "\n", "b.txt": CASES["ipv4"][0] + "\n"})
        with tmp:
            self.assertEqual([("b.txt", 1, "ipv4")], scan_tree.scan(root, {("a.txt", "ipv4"): "test"}))

    def test_cli_prints_file_line_pattern_not_value_and_exits_1(self):
        hit = CASES["email"][0]
        tmp, root = make_repo({"a.txt": "x\n" + hit + "\n"})
        with tmp:
            run = run_cli(root)
        self.assertEqual(1, run.returncode)
        self.assertIn("a.txt:2: email", run.stdout + run.stderr)
        self.assertNotIn(hit, run.stdout + run.stderr)

    def test_cli_exits_0_on_a_clean_folder(self):
        tmp, root = make_repo({"a.txt": "clean\n"})
        with tmp:
            self.assertEqual(0, run_cli(root).returncode)



if __name__ == "__main__":
    unittest.main()
