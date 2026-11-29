"""The release is signed with the owner's own key, and the tree names the settings but holds no value.

The Gradle file reads four settings by name, two per key file (environment or the ignored launcher/local.properties;
a run that builds the bundle signs with the upload key, a run without it signs the APK with the app signing key) and aborts
a release build that lacks one; the install script cannot install a build the gate signed with its throwaway key;
the guide for creating the keys is linked from the README.

Run from the repository root: python3 -m unittest discover -s tests -v
"""
import os
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
# shortcut: the Gradle checks below read build.gradle as text and break on a harmless reformat; upgrade to running
# Gradle on a small test project when a signing bug slips past them.
GRADLE = (ROOT / "launcher" / "app" / "build.gradle").read_text()
NAMES = ["TVHOME_APP_SIGNING_KEYSTORE_PATH", "TVHOME_APP_SIGNING_KEYSTORE_PASSWORD",
         "TVHOME_UPLOAD_KEYSTORE_PATH", "TVHOME_UPLOAD_KEYSTORE_PASSWORD"]


BOTH = {NAMES[0], NAMES[2]}


class ReleaseSigningTest(unittest.TestCase):
    def test_gradle_names_every_setting(self):
        for name in NAMES:
            self.assertRegex(GRADLE, rf"['\"]{name}['\"]")

    def test_gradle_holds_no_hard_coded_release_version(self):
        self.assertNotRegex(GRADLE, r"\bversionCode\s*\(?\s*\d")
        self.assertNotRegex(GRADLE, r"\bversionName\s*\(?\s*['\"]")
        for name in ("tvhomeVersionName", "tvhomeVersionCode", "release.py"):
            self.assertIn(name, GRADLE)

    def test_the_release_is_not_debug_signed(self):
        self.assertNotIn("signingConfigs.debug", GRADLE)
        self.assertIn("signingConfigs.release", GRADLE)

    def test_gradle_holds_no_value(self):
        self.assertNotRegex(GRADLE, r"\b(storePassword|keyPassword|keyAlias|storeFile)\s*\(?\s*['\"]")

    def test_install_script_builds_with_the_real_key_only(self):
        script = (ROOT / "launcher" / "build-and-install.sh").read_text()
        self.assertNotIn("throwaway", script)   # it never makes a key; the Gradle abort names what is missing

    def test_a_missing_pair_is_named_with_its_file(self):
        self.assertIn("app-signing.jks", GRADLE)
        self.assertIn("upload.jks", GRADLE)
        self.assertRegex(GRADLE, r"'packageRelease'")
        self.assertRegex(GRADLE, r"'bundleRelease'")

    def throwaway(self, props="", **env):
        """Source a copy of throwaway-key.sh in a temp dir; return which key paths now point at the throwaway keystore."""
        with tempfile.TemporaryDirectory() as d:
            (Path(d) / "throwaway-key.sh").write_text((ROOT / "launcher" / "throwaway-key.sh").read_text())
            (Path(d) / "local.properties").write_text(props)
            e = {k: v for k, v in os.environ.items() if not k.startswith("TVHOME_")}
            e.update(env)
            probe = "; ".join(f'case "${n}" in *throwaway.jks) echo {n};; esac' for n in (NAMES[0], NAMES[2]))
            out = subprocess.run(["bash", "-c", f". {d}/throwaway-key.sh >/dev/null; {probe}; true"],
                                 capture_output=True, text=True, env=e, timeout=60)
            self.assertEqual(out.returncode, 0, out.stderr)
            return set(out.stdout.split())

    def test_the_throwaway_key_sets_both_pairs(self):
        self.assertEqual(self.throwaway(), BOTH)

    def test_the_throwaway_key_steps_aside_per_pair(self):
        self.assertEqual(self.throwaway(props="TVHOME_UPLOAD_KEYSTORE_PATH=/a/upload.jks\n"
                                      "TVHOME_UPLOAD_KEYSTORE_PASSWORD=x\n"),
                         {NAMES[0]})
        self.assertEqual(self.throwaway(TVHOME_APP_SIGNING_KEYSTORE_PATH="/a/app-signing.jks",
                                        TVHOME_APP_SIGNING_KEYSTORE_PASSWORD="x"), {NAMES[2]})
        self.assertEqual(self.throwaway(props="".join(f"{n}=x\n" for n in NAMES)),
                         set())

    def test_an_empty_value_does_not_count_as_configured(self):
        empty = "".join(f"{n}=\n" for n in NAMES)
        self.assertEqual(self.throwaway(props=empty), BOTH)
        self.assertEqual(self.throwaway(props=empty, TVHOME_UPLOAD_KEYSTORE_PATH=""), BOTH)

    def test_the_script_reads_properties_like_gradle(self):
        for form in ("{n}=x", "{n}: x", "{n} x", "  {n} = x", "\t{n}:x"):
            props = "".join(form.format(n=n) + "\n" for n in NAMES)
            self.assertEqual(self.throwaway(props=props), set(), form)
        for form in ("{n}:", "{n}", "{n} =", "{n} :  ", "# {n}=x", "{n}_X=x"):
            props = "".join(form.format(n=n) + "\n" for n in NAMES)
            self.assertEqual(self.throwaway(props=props), BOTH, form)

    def test_a_run_that_builds_the_bundle_signs_with_the_upload_key(self):
        # Play rejected a bundle that was repacked and signed again after Android Gradle built it: the bundle must be
        # signed by Android Gradle itself, with the upload key whenever the run builds a bundle.
        self.assertIn("def releaseKey = bundleRequested ? keyFiles.upload : keyFiles.appSigning", GRADLE)
        self.assertIn("taskNames.any { it.toLowerCase().contains('bundle') }", GRADLE)
        signing = GRADLE[GRADLE.index("signingConfigs {"):GRADLE.index("buildTypes")]
        self.assertIn("keyAlias releaseKey.alias", signing)
        for repack in ("ant.zip", "-signedjar", "Files.move"):
            self.assertNotIn(repack, GRADLE)

    def test_the_bundle_check_cannot_skip_and_verifies_the_upload_key(self):
        task = GRADLE[GRADLE.index("'verifyReleaseBundleUploadKey'"):GRADLE.index("finalizedBy verify")]
        self.assertNotIn("onlyIf", task)
        # A bare -verify exits 0 for an unsigned jar and for the wrong key: it must check alias and output.
        self.assertIn("'-strict'", task)
        self.assertIn("keyFiles.upload.alias", task.split("'-verify'")[1])
        self.assertIn("jar verified.", task)
        # Any failure, jarsigner not starting included, removes the bundle before the build fails.
        self.assertRegex(task, r"try \{\s*def check = exec")
        self.assertRegex(task, r"catch \(Throwable t\) \{\s*aab\.delete\(\)[^\n]*\n\s*throw t")

    def test_an_abbreviated_bundle_task_stops_before_signing(self):
        check = GRADLE[GRADLE.index("gradle.taskGraph.whenReady"):GRADLE.index("// The bundle goes to Play")]
        self.assertIn("'bundleRelease' in releaseTasks && !bundleRequested", check)
        self.assertIn("throw new GradleException('Write the bundle task out in full", check)

    def test_a_half_configured_pair_is_replaced_whole(self):
        self.assertEqual(self.throwaway(props="TVHOME_UPLOAD_KEYSTORE_PATH=/a/upload.jks\n"), BOTH)

    def test_the_template_holds_exactly_the_four_names_and_no_value(self):
        lines = (ROOT / "launcher" / "local.properties.example").read_text().splitlines()
        assigned = [l for l in lines if re.match(r"\s*[A-Za-z_.]+\s*=", l)]
        self.assertEqual(assigned, [f"{n}=" for n in NAMES])
        self.assertIn("# sdk.dir=", lines)
        self.assertIn("launcher/local.properties.example", (ROOT / "docs" / "release-signing.md").read_text())
        self.assertIn("local.properties.example", (ROOT / "docs" / "agents" / "repo-map.md").read_text())

    def test_the_guide_is_linked_from_the_readme_and_names_both_keys(self):
        guide = (ROOT / "docs" / "release-signing.md").read_text()
        for name in NAMES:
            self.assertIn(name, guide)
        for word in ("upload key", "app signing key", "keytool", "bundleRelease"):
            self.assertIn(word, guide)
        self.assertIn("docs/release-signing.md", (ROOT / "README.md").read_text())


if __name__ == "__main__":
    unittest.main()
