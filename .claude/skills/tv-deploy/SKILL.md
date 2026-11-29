---
name: tv-deploy
description: Use when building and installing the launcher on one of our TVs (Philips TA5 or PEAQ), pushing its profile, verifying on the device with screenshots, or checking Home owner, accessibility services and notification listener.
---

# Deploy the launcher to a TV

Every TV has a name: a folder `tvs/<name>/` with its `config.json` (address, profile, channel favourites; see `tvs/README.md`, git-ignored). Ours are the Philips TA5 and the PEAQ "AI PONT DE", but any named TV works. `.claude/skills/tv-deploy/deploy.sh --tv <name>` does steps 1 to 4 below (front check, install, grants, profile push, verification) and prints one line; `--no-profile` skips the profile push for a plain reinstall; exit 3 means another app is in front. Run it first, and read the steps when it fails or you need a screenshot. Ask which TV when the owner does not say.

Every tool takes the same switch: `--tv <name>` first on the command line, or `TV=<name>` in the environment. The address stays in the TV's file, never in a tracked file, a commit or a PR. A `--tv` wins over a stale `TV_HOST` in the shell; tv.py has no TLS, so the `tv_host` is the IP only, not the wireless-debugging port. If the folder is missing, `tvs/README.md` says how to make it (ask the owner for the IP).
`T="tools/venv/bin/python tools/tv.py --tv <name>"`.

0. Start every `$T` call that launches an activity or presses a key with `--guard` (`$T --guard --screenshot a.png HOME`). It checks once, before the call: another app in front means exit 3 and no command, so stop and ask. A `--batch` is checked once for all its lines.
1. Check first. `$T --front` prints the app in front and exits 0 only when it is our launcher. Any other
   exit means someone is watching: stop and ask. Never interrupt another app or a Moonlight stream.
   `tools/venv/bin/python tools/adb-closed.py --tv <name>` says whether port 5555 is open (it answers when ADB is on).
2. Build and install. Android turns the key services off on every reinstall, so pass the flags each time. `JAVA_HOME` is JDK 17 and
   `ANDROID_HOME` the SDK: Linux `/usr/lib/jvm/java-17-openjdk-amd64` and `~/Android/Sdk`, macOS Homebrew
   `/opt/homebrew/opt/openjdk@17` and `/opt/homebrew/share/android-commandlinetools`. `HOME_KEY_SERVICE=1` gives the remote's gear
   (scancode 141) the quick settings and the app-list button (scancode 801) the Apps tab, in any app; on the Philips TA5 any key helper
   costs held volume keys their repeat (one step per press), so `HOME_KEY_SERVICE=0` gives both up and the ramp back.
   `build-and-install.sh` needs the two `TVHOME_APP_SIGNING_KEYSTORE_*` settings (environment or `launcher/local.properties`, template `local.properties.example`); `docs/release-signing.md` says how to make them.
   ```sh
   JAVA_HOME=<jdk17> ANDROID_HOME=<sdk> INPUT_KEY_SERVICE=1 HOME_KEY_SERVICE=1 \
     bash launcher/build-and-install.sh --tv <name>
   ```
   `deploy.sh` also grants `READ_TV_LISTINGS` (Continue watching) and usage access (Recent apps) with `pm grant` and `appops set`, since the
   app never reaches the TV's ADB itself; notification access (Now playing) stays off on purpose.
3. Push the TV's profile when the TV is set up or its profile changes, not after every install: it lives in the app's external files folder, which an install and a Play update keep. `deploy.sh` pushes it unless you pass `--no-profile` (a plain reinstall). `tools/theme.sh --tv <name>` pushes `tvs/<name>/config.json`
   (the keys `tmdb_api_key` and `omdb_api_key` live there). It replaces the TV's config, so
   `$T 'cat /sdcard/Android/data/com.mhc_works.tvhome/files/config.json' | python3 -c "import json,sys;print(sorted(json.load(sys.stdin)))"` first shows which keys would go (never print the file: it holds the API keys).
   A profile that turns `live_tv_banner` on, or key services enabled over ADB, never showed the viewer the consent that names the banner, and the service reads no banner until it is agreed: ask the viewer to press Home and answer the hint there with "Agree" (or open the key services once through Launcher settings > Permissions). Never set the consent over ADB; only the viewer's "Agree" may.
4. Verify:
   ```sh
   $T 'cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME'
   $T 'settings get secure enabled_accessibility_services'
   $T 'settings get secure enabled_notification_listeners'
   ```
5. Look at the screen: `$T --screenshot shots/a.png DPAD_RIGHT --width 960`, then read the file. `--width 960`
   costs a quarter of the tokens and still reads titles, but needs Pillow once:
   `tools/venv/bin/pip install -r tools/requirements-perf.txt` (without it the shot comes back full size, 1 to 2 MB).
   Keys go only together with `--screenshot` (`$T DPAD_DOWN` alone runs `DPAD_DOWN` as a shell command). Keep shots out of the repo (`shots/` is ignored; a
   0-byte file there fails `tests/test_image_files.py`, so delete empty ones).
   Launcher settings open without the gear: `$T 'am start -n com.mhc_works.tvhome/.MainActivity -a com.mhc_works.tvhome.action.LAUNCHER_SETTINGS'`.
   Screenshots cannot be uploaded to a PR from here: leave them in `shots/` and tell the owner to attach them.
6. Send a key sequence in ONE `tv.py` call (`$T --screenshot shots/a.png DPAD_UP DPAD_RIGHT DPAD_CENTER DPAD_DOWN`):
   separate calls were not reliable for reaching the Apps tab. Read the screenshot before the next sequence. After HOME the focus is the first card of
   the first row. DOWN changes the row; inside a row use LEFT and RIGHT only. UP from the top row lands in
   the tab bar, where RIGHT opens the TV tab and starts Live TV. A hero lookup (TVmaze, TMDB) takes 10 to
   25 s: wait before judging a backdrop.
7. The TV tab shows Eingänge (HDMI) on top and Sender below, four cards per row, in channel order. From the TV
   tab's first card, each DOWN moves one row, so the row with BR Süd, hr, MDR and NDR (channels 38 to 41) is
   six DOWN away; more DOWN than rows wraps the focus to the last card. Read the names off the screen, then
   adjust `SenderLogo` aliases; a Senderlogo miss is cached 7 days under the `logo2:` key, so after a rule change
   raise the digit in `SenderLogo.KEY_PREFIX` to make the TV ask again.
   Read titles from screenshots. `uiautomator dump` returns nothing here (once it coincided with the
   display going black) and `content query` on the TV provider is not allowed from the shell.
   Live TV, HDMI and Netflix screenshots come back empty: that is the TV, not the connection.
   `KEYCODE_MENU` on a focused card opens its hide menu (the remote's long OK); `DPAD_CENTER` picks the item.
8. Remote buttons and accessibility services need a human press (adb keys never reach them); ask the user. To see what a button sends, `$T 'timeout 15 getevent -lt'` while the user presses it (keycode and scancode), and `$T 'logcat -d | grep "TvHome.Key"'` for what the capture screen rejected or caught (`TvHome.KeyCapture`) and which mapped keys the services handled (`TvHome.Keys`). Start `getevent` with `run_in_background`, not `&`: the shell ends the process with the call.
9. A check that hides, changes or toggles something leaves the TV changed: undo it (Settings, Home lists hidden items) or tell the user what stays.
