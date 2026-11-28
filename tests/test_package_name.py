"""The app carries one package id, com.mhc_works.tvhome, and no trace of the template's.

Searches every tracked file for the old package id in its three spellings (dotted,
as a source path, as a bare suffix) and for the Gradle property that once overrode
the application id. Only NOTICE may name the old id: it states where the project
came from. References to the template's tickets (Gathin23/cleanyourtv/...) never
contain the old id, so they pass.
"""
import subprocess
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OLD = "gathin"
FORBIDDEN = [
    "com." + OLD + ".tvhome",
    "com/" + OLD + "/tvhome",
    OLD + ".tvhome",
    OLD + "/tvhome",
    "launcher" + "ApplicationId",
]
ALLOWED_FILES = {"NOTICE"}
NEW = "com.mhc_works.tvhome"


def tracked_files():
    names = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, check=True,
                           capture_output=True).stdout.decode().split("\0")
    for name in filter(None, names):
        path = ROOT / name
        if path.is_file():
            yield name, path


class PackageNameTest(unittest.TestCase):
    def test_old_package_id_is_gone(self):
        hits = []
        for name, path in tracked_files():
            if name in ALLOWED_FILES:
                continue
            if OLD in name.lower():
                hits.append(name)
            try:
                text = path.read_text(encoding="utf-8")
            except (UnicodeDecodeError, OSError):
                continue
            for needle in FORBIDDEN:
                if needle in text:
                    hits.append(f"{name}: {needle}")
        self.assertEqual([], hits)

    def test_application_id_and_namespace(self):
        gradle = (ROOT / "launcher" / "app" / "build.gradle").read_text(encoding="utf-8")
        self.assertIn(f"namespace '{NEW}'", gradle)
        self.assertIn(f"applicationId '{NEW}'", gradle)

    def test_java_sources_live_in_the_new_package(self):
        base = ROOT / "launcher" / "app" / "src" / "main" / "java"
        self.assertTrue((base / "com" / "mhc_works" / "tvhome").is_dir())
        self.assertFalse((base / "com" / OLD).exists())


if __name__ == "__main__":
    unittest.main()
