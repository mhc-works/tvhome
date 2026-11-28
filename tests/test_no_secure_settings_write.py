"""The app changes no system setting itself (docs/adr/0008-no-silent-repair.md).

WRITE_SECURE_SETTINGS may appear in the manifest only as the `android:permission` that guards a component
(the profile provider the tools write through: the adb shell holds it, ordinary apps do not), never as a
`uses-permission` of the app, and no Java code writes a Settings.Secure, Settings.Global or Settings.System value
through the settings API or holds a shell command as text (the in-app ADB client that sent such text is gone).

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "launcher" / "app" / "src" / "main"
MANIFEST = MAIN / "AndroidManifest.xml"
PERMISSION = "android.permission.WRITE_SECURE_SETTINGS"
# Comments hold prose such as "uses-permission"; look at the tags only.
COMMENT = re.compile(r"<!--.*?-->", re.S)
# shortcut: sees the fully qualified call only, not a static import of put* or reflection; parse the imports
# too if the launcher ever starts importing Settings.Secure on its own.
WRITE = re.compile(r"Settings\.(Secure|Global|System)\.put\w*\(")
# A shell command as text: a string literal that starts with a command the adb shell knows.
# shortcut: sees only a literal that starts with the command word, not one joined from pieces; a tripwire.
SHELL = re.compile(r'"\s*(settings|pm|cmd|appops|dumpsys|am|svc)\s+[a-z-]')


class NoSecureSettingsWrite(unittest.TestCase):
    def test_manifest_does_not_request_the_permission(self):
        text = COMMENT.sub("", MANIFEST.read_text(encoding="utf-8"))
        for tag in re.findall(r"<uses-permission[^>]*>", text):
            self.assertNotIn(PERMISSION, tag)

    def test_manifest_asks_for_no_location(self):
        # The Wi-Fi name needed it; the bar shows "Wi-Fi" now, so no tag may ask for a location right.
        text = COMMENT.sub("", MANIFEST.read_text(encoding="utf-8"))
        for tag in re.findall(r"<uses-permission[^>]*>", text):
            self.assertNotIn("LOCATION", tag)

    def test_manifest_asks_for_no_bluetooth_and_no_java_code_requests_it(self):
        # The accessories tile needed BLUETOOTH_CONNECT; the tile is gone (docs/adr/0011), so the right stays out.
        text = COMMENT.sub("", MANIFEST.read_text(encoding="utf-8"))
        for tag in re.findall(r"<uses-permission[^>]*>", text):
            self.assertNotIn("BLUETOOTH_CONNECT", tag)
        for path in (MAIN / "java").rglob("*.java"):
            self.assertNotIn("BLUETOOTH_CONNECT", path.read_text(encoding="utf-8"), path.name)

    def test_manifest_still_guards_the_profile_provider_with_it(self):
        text = COMMENT.sub("", MANIFEST.read_text(encoding="utf-8"))
        provider = re.search(r"<provider[^>]*ThemeProvider[^>]*>", text, re.S)
        self.assertIsNotNone(provider)
        self.assertIn(f'android:permission="{PERMISSION}"', provider.group(0))

    def test_no_java_code_writes_a_system_setting(self):
        for path in (MAIN / "java").rglob("*.java"):
            self.assertIsNone(WRITE.search(path.read_text(encoding="utf-8")), path.name)

    def test_no_java_code_holds_a_shell_command(self):
        for path in (MAIN / "java").rglob("*.java"):
            self.assertIsNone(SHELL.search(path.read_text(encoding="utf-8")), path.name)


if __name__ == "__main__":
    unittest.main()
