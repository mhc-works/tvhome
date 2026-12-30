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
| `ANDROID_KEYSTORE_FILE` | path of `upload.jks`, the upload key |
| `ANDROID_KEYSTORE_PASSWORD` | the password `keytool` asked for when that file was made |

The names of the upload pair are the ones the
[shared release workflow](https://github.com/mhc-works/android-release) uses for every app.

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
Android Gradle signs the APK and the bundle of one run with the same key, and Play rejects a bundle that was repacked
and signed again afterwards. So a run that builds the bundle signs everything with the upload key (its APK, as in
`launcher/check.sh` and CI, only feeds the size gate and is not for a TV), and a run without it, as
`build-and-install.sh`, signs the APK with the app signing key. A release task without its pair stops and names the
missing settings and the file they belong to. No pointing the settings at the other key before an upload.
After the bundle, `jarsigner -verify` checks that it carries the upload key; when it does not, the build fails and
leaves no `.aab` at that path. Do not run a release build with Gradle's `--info` or `--debug`: its log can show the environment
of the signing step.

A TV that holds the older debug-signed app must have it backed up and removed once, then the new one installed and set
up again: Android refuses an update signed with a different key.

## The gate and CI have no key

`launcher/check.sh` and CI build a release APK and bundle only to measure size. For each pair that is not set they
make a throwaway key under `launcher/app/build` (`launcher/throwaway-key.sh`, one keystore with both aliases), say so,
and sign with it; a pair that is set is left alone. That
build is not installable by design: `launcher/build-and-install.sh` never makes a throwaway key and stops at the
missing settings. The release workflow signs a release bundle with the upload key only, from the secrets of the GitHub
environment `release` ([One-time Play Console setup](#one-time-play-console-setup), step 5); the app signing key never
goes to GitHub.

## One-time Play Console setup

Do this once, by hand, in the order below; after it a release needs no hand (`docs/adr/0012-releases-reach-the-tvs-through-plays-internal-test-track.md` says why). Menu names are Google's; Google renames them now and then, so when one is missing, search the console's search box for the step's key word. Never paste a key, a password, an email address or a JSON file into an issue, a PR or a chat: the commands below read them from files.

1. **Create the app.** [Play Console](https://play.google.com/console) > **Create app**. App name: `MHC TV-Home`. Default language: **German (Germany) – de-DE**, because the workflow writes the what's-new text as `whatsnew-de-DE` and Play only takes release notes for a listing language. App or game: **App**. Free or paid: **Free**. Contact email: the address of `PRIVACY.md`. Tick the declarations (Developer Program Policies, US export laws, Play App Signing terms) and **Create app**. Play takes the package name from the first bundle you upload: it must be `com.mhc_works.tvhome`, and it cannot be changed afterwards.
2. **Add the Android TV form factor.** **Test and release > Advanced settings** (German console: **Test und Release > Erweiterte Einstellungen**), tab **Form factors**, **+ Add form factor**, **Android TV**. The opt-in below it ("Opt-in to Android TV and agree to the review policy") stays locked until the store listing has the Android TV banner and screenshots (step 6); come back after step 6 and tick it. (Google moves this page now and then; if it is missing, search "form factors".) Play checks two things the launcher already has: a home banner (`android:banner`, 320 x 180 px) and an activity with the `LEANBACK_LAUNCHER` category. `leanback` is declared `required="false"`, which Play accepts for TV. Since 1 August 2026 Play also asks TV apps for 64-bit support and 16 KB page sizes: the launcher has no native code, so nothing is to do; read the pre-launch report if Play says otherwise.
3. **Turn on Play App Signing with the existing app signing key.** **Protected with Play > Play Store protection > Manage Play app signing** (or **Test and release > Setup > App signing**). Accept the terms, choose to use the key you already have and **Download the PEPK tool**. Export the key; the tool asks for the passwords, type them there, not on the command line:
   ```bash
   java -jar pepk.jar --keystore=<folder>/app-signing.jks --alias=app-signing \
     --output=<folder>/app-signing-for-play.zip --include-cert --rsa-aes-encryption \
     --encryption-key-path=<folder>/play-encryption-public-key.pem
   ```
   The encryption key file is the one Play's page offers for download; use the file names and flags the page gives if they differ. Upload `app-signing-for-play.zip` where the page asks, then delete the zip. Play now signs what users get with the same key that is on the TVs, so a Play update installs over the installed launcher.
4. **Register the upload key.** On the same page, in "Upload key certificate", register the certificate of `upload.jks` (the page names the format; export it with `keytool -export -rfc -keystore <folder>/upload.jks -alias upload -file <folder>/upload-certificate.pem`). If Play offers to make its own upload key, decline: the release workflow signs with the `upload` alias made above. Compare the SHA-256 fingerprint that the page shows for the upload key with `upload_key_sha256` in `.github/workflows/release.yml`; the workflow refuses a bundle signed with another key.
5. **Store the upload key in the environment `release` and build the first bundle.** Create the environment before you store anything, as [the first release](https://github.com/mhc-works/android-release/blob/main/docs/first-release.md#2-store-the-upload-key-as-secrets) of the shared workflow shows: it must admit only the branch `main`. Then, in a clone of this repository with `gh auth login` done (nothing is printed):
   ```bash
   base64 -w0 <folder>/upload.jks | gh secret set TVHOME_UPLOAD_KEYSTORE_BASE64 --env release
   gh secret set TVHOME_UPLOAD_KEYSTORE_PASSWORD --env release        # prompts; type the password there
   ```
   On macOS use `base64 -i <folder>/upload.jks | tr -d '\n'` instead of `base64 -w0`. Never store the app signing key here. Never store a key as a secret of the repository: a workflow on any branch could read it.

   Then merge a PR with the label `release`. The service account of step 12 is still missing, so the workflow tags the version and keeps the signed bundle in its run. Download the bundle from that run:
   ```bash
   gh run download <run ID> -n signed-release-bundle
   ```
6. **Fill in the store listing minimum.** **Grow users > Store presence > Main store listing** (German console: **Nutzer gewinnen > Store-Präsenz > Haupt-Store-Eintrag**). Everything it asks for is ready in [`docs/play-store/`](play-store/README.md): the German short and full description, the app icon (512 x 512 px), the feature graphic (1024 x 500 px), the phone screenshots, and in the **Android TV** section the TV banner (1280 x 720 px) and the TV screenshots (1920 x 1080 px); the page says which file goes in which field. New screenshots: blur Wi-Fi names, people's names and cities. The internal test track needs only this minimum; the production listing is out of scope.
7. **Upload the first bundle to the internal track.** **Test and release > Testing > Internal testing > Create new release**. Upload `app-release.aab`. Release name: the version name. Release notes: one line, in German, for example `Erste Version über Play.` **Next**, then **Save and publish** (the button may read "Start rollout to Internal testing").
8. **Answer the content rating questionnaire.** **Monitor and improve > Policy and programs > App content**, **Content ratings**, **Start questionnaire**. Category: utility, productivity or other tool. Answer no to violence, sexual content, language, drugs, gambling and user-generated content. Save, then **Submit**.
9. **Fill in the data safety form.** **App content > Data safety > Start**. The ready text, derived from `PRIVACY.md` (check each line against it before you submit):
   - Does the app collect or share required user data types? **Yes.**
   - Data shared: the title of the programme or the name of the channel in focus (closest type: **App activity > Other user-generated content**, or search history). It goes to TVmaze, TMDB, OMDb and the channel logo source, to fetch pictures, ratings and logos, only after the viewer agrees at first start, only for the item in focus and only while the feature is on. Purpose: **App functionality**. Not used for advertising, not for analytics, not sold. Nothing reaches the developer, who runs no server.
   - Is all of the data encrypted in transit? **Yes** (HTTPS).
   - Can users ask for their data to be deleted? Nothing is stored on a server of the developer; the viewer clears the app's data or uninstalls. Pick the form's closest option and say so in the free text.
   - Installed apps, usage statistics, notifications and key presses are processed on the TV only and never transmitted: leave them unticked.
   - Privacy policy URL: the address of `PRIVACY.md` on the repository's `main` branch (copy it from the browser).
10. **Declare the accessibility services.** The launcher has two, `HomeKeyService` and `InputKeyService`. Both are off until the viewer turns them on in the TV's accessibility settings. Both only filter key events (`flagRequestFilterKeyEvents`, no accessibility event types). `InputKeyService` can also read the window content of the Live TV app (`canRetrieveWindowContent`), and does so only when the device profile sets `live_tv_banner` and the viewer agreed. Neither is built to help users with disabilities. Play asks for the declaration in **App content** (a declaration about the AccessibilityService API); if no entry shows, Play asks when it reviews the bundle. Ready text:
    > MHC TV-Home is a launcher for Android TV. It declares two optional AccessibilityService classes. They are used only to receive remote-control key events (the Home, All-apps and Input buttons and buttons the viewer assigned) so that a button the TV's firmware sends to its own launcher opens this launcher, the TV's input picker or an app the viewer chose. They do not act on the screen, do not perform gestures and do not collect or transmit any data. One of them can, only if the viewer agreed in the app's own consent and a device profile turns it on, read the channel name shown by the TV's Live TV app, to list recently watched channels on the TV. That name stays on the device. The viewer turns each service on in the TV's Accessibility settings. Without the services the launcher works and the buttons keep the TV's own behaviour.

    If Play asks for a video, record the launcher's "Remote buttons" settings page, the TV's Accessibility switch for the service and a button press.
11. **Set up the testers.** **Test and release > Testing > Internal testing > Testers** tab > **Create email list**. List name: `TVs`. Add the Google account of each TV (the Philips TA5 and the PEAQ; type them in the console only), **Save changes**, then **Create**. Tick the list under Testers, enter a feedback email (the address of `PRIVACY.md`), copy the opt-in link and **Save changes**. Open the link on each TV's account (in a browser signed in with that account, or on the TV), choose **Become a tester**, then open the launcher's page in the TV's Play Store. The link works once the app is published to the internal track (step 7).
12. **Make the CI service account.** In [Google Cloud Console](https://console.cloud.google.com): create a project (or take one), enable the **Google Play Android Developer API** (**APIs & Services > Library**), then **IAM & Admin > Service Accounts > Create service account**, name `play-release`, no roles. Open it, **Keys > Add key > Create new key > JSON**, save the file outside the repo (for example `<folder>/play-service-account.json`). In Play Console: **Users and permissions > Invite new users**, enter the service account's email, under "App permissions" add this app, grant **Release to testing tracks** (and the view permissions the upload action reads); **Invite user**.
13. **Store the service account in the environment `release`**, beside the two secrets of step 5. Keep the file with the keys, off this computer, once it is stored:
    ```bash
    gh secret set PLAY_SERVICE_ACCOUNT_JSON --env release < <folder>/play-service-account.json
    ```
    `gh secret list --env release` must now show the three names in `.github/workflows/release.yml`. If the repository itself still holds secrets with these names, wait for the first release that succeeds, then delete each one with `gh secret delete <name>`. GitHub takes a secret of the repository if the environment lacks it, so only the next release proves the environment.
14. **Done when** the first bundle shows under **Test and release > Testing > Internal testing** as available to internal testers, and each TV, on its tester account, shows the launcher's Play Store page with the version of the first bundle (**Update** or **Open**). From then on a merged PR labelled `release` publishes the next version. If a release fails, the [README of the shared workflow](https://github.com/mhc-works/android-release#when-a-release-fails) names the next step.
