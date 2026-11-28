# Release signing: make and keep the two keys

The release APK and the Google Play bundle are signed with your own key. The repo holds the names of four settings and
no value. A release build without them stops and names each missing one. Debug builds, unit tests and lint need no key.

Two keys are involved:

- **App signing key.** Signs what reaches the TVs. Google keeps a copy once you enrol the app in Play App Signing, and
  you keep one too. A self-managed key cannot be reset if you lose it: every installed TV would need the app removed
  (and its data lost) before an update with a new key installs. Back it up off this computer.
- **Upload key.** A second, separate key that only proves to Play that an upload comes from you. If it is lost or leaks,
  Play can replace it. The bundle you upload is signed with this one.

## The four settings

| Setting | What it holds |
|---|---|
| `TVHOME_APP_SIGNING_KEYSTORE_PATH` | path of `app-signing.jks`, the app signing key |
| `TVHOME_APP_SIGNING_KEYSTORE_PASSWORD` | the password `keytool` asked for when that file was made |
| `TVHOME_UPLOAD_KEYSTORE_PATH` | path of `upload.jks`, the upload key |
| `TVHOME_UPLOAD_KEYSTORE_PASSWORD` | the password `keytool` asked for when that file was made |

Set them as environment variables, or append the four lines of `launcher/local.properties.example` to your
`launcher/local.properties` (ignored by the repo; it already holds `sdk.dir`) and fill them in.

The environment wins; an empty value counts as not set. There is no alias setting and no separate key password: the
alias is the one the commands below create (`app-signing`, `upload`), and `keytool` writes a PKCS12 keystore, where the
key has the keystore's password. A keystore made another way (another alias, a separate key password) does not fit.
`tools/scan_tree.py` rejects a tracked `*.jks`, `*.keystore` or `*.p12` file, so a key cannot be committed by accident.

## Create the keys

Keep the files outside the repo, for example in a folder only you can read.

```bash
keytool -genkeypair -v -keystore <folder>/app-signing.jks -alias app-signing \
  -keyalg RSA -keysize 2048 -validity 10000
keytool -genkeypair -v -keystore <folder>/upload.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
```

`keytool` asks for the passwords and your details; type the passwords there, not on the command line. Then:

1. **Back up the app signing key** (`app-signing.jks` and its passwords) in two places off this computer, for example
   a password manager's file store and an encrypted USB stick. Test the backup: open it with
   `keytool -list -keystore <path>`.
2. **Enrol in Play App Signing** in the Play Console and upload the app signing key when it asks (export it for Play with the
   console's `pepk` tool, as its page explains; the tool asks for
   the keystore file, the alias, `app-signing`, and the key password, which is the keystore's password), then
   register the upload key's certificate. Play signs what users
   get; you sign uploads with the upload key.
3. Fill in the four settings.

## Build

```bash
launcher/build-and-install.sh --tv <name>     # APK for a TV, signed with the app signing key
(cd launcher && ./gradlew bundleRelease)       # app/build/outputs/bundle/release/app-release.aab, signed with the upload key, for Play
```

The APK (`assembleRelease`) needs the two app signing settings, the bundle (`bundleRelease`) the two upload settings.
A release task without its pair stops and names the missing settings and the file they belong to; one Gradle run
asking for both needs all four. No pointing the settings at the other key before an upload.
The bundle step has no skip: a missing upload pair, a failed `jarsigner`, or a bundle that `jarsigner -verify`
does not find signed with the upload key, fails the build
and leaves no `.aab` at that path. Do not run a release build with Gradle's `--info` or `--debug`: its log can show the environment
of the signing step.

A TV that holds the older debug-signed app must have it backed up and removed once, then the new one installed and set
up again: Android refuses an update signed with a different key.

## The gate and CI have no key

`launcher/check.sh` and CI build a release APK and bundle only to measure size. For each pair that is not set they
make a throwaway key under `launcher/app/build` (`launcher/throwaway-key.sh`, one keystore with both aliases), say so,
and sign with it; a pair that is set is left alone. That
build is not installable by design: `launcher/build-and-install.sh` never makes a throwaway key and stops at the
missing settings. To sign CI builds with the real key later, store the four settings above as repository secrets and
pass them to the build step.
