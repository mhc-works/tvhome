"""launcher/apk-size-gate.sh passes an APK under 640 KB (655,360 B) and fails one at or over it.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAX_APK_BYTES = 655360


class ApkSizeGateTest(unittest.TestCase):
    def gate_exit_code(self, apk_size_bytes):
        with tempfile.TemporaryDirectory() as directory:
            apk_file_path = Path(directory) / "app-release.apk"
            apk_file_path.write_bytes(b"\0" * apk_size_bytes)
            return subprocess.run(["bash", str(ROOT / "launcher" / "apk-size-gate.sh"), str(apk_file_path)],
                                  capture_output=True, text=True, timeout=30).returncode

    def test_one_byte_under_the_limit_passes(self):
        self.assertEqual(self.gate_exit_code(MAX_APK_BYTES - 1), 0)

    def test_the_limit_itself_fails(self):
        self.assertEqual(self.gate_exit_code(MAX_APK_BYTES), 1)


if __name__ == "__main__":
    unittest.main()
