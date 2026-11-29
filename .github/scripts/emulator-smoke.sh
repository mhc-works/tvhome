#!/usr/bin/env bash
# Runs inside the emulator: install the release APK, start Home, press the D-pad from every edge, keep screenshots,
# fail on a crash or an ANR of the launcher. Usage: emulator-smoke.sh <apk> <screenshot directory>
set -euo pipefail
apkFilePath="$1"
screenshotDirectory="$2"
packageName=com.mhc_works.tvhome
# The first start's dialogs, answered as a viewer who wants nothing sent and no hints: the online consent's Decline
# (key_consent_decline) and each access hint's "Don't ask again" (start_hint_never), in any letter case, since a
# button may report its all-caps text. The emulator runs in English.
dialogButtons="Decline|Don[^ ]*t ask again"
mkdir -p "$screenshotDirectory"

# adb can lose the emulator for a few seconds after a snapshot boot ("device not found"); wait for it before each call.
on_emulator() {
    timeout 60 adb wait-for-device
    adb "$@"
}

on_emulator install -r "$apkFilePath"
on_emulator logcat -b all -c
# shortcut: fixed sleeps (5 s after the start, 2 s after each dialog tap, 1 s per direction) wait for the screen to
# settle; upgrade to polling uiautomator for the expected view if a slow runner makes the screenshots or taps flaky.
on_emulator shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$packageName/.MainActivity"
sleep 5
on_emulator exec-out screencap -p > "$screenshotDirectory/consent.png"

# Taps the first of the dialog buttons on screen; returns 1 when none is shown. Each UI dump is kept in the artifact
# (ui-<n>.xml); a dump that fails or comes back empty stops the test, so a broken dump never reads as "no dialog".
dumpNumber=0
tap_dialog_button() {
    local dumpFilePath button bounds
    dumpNumber=$((dumpNumber + 1))
    dumpFilePath="$screenshotDirectory/ui-$dumpNumber.xml"
    if ! on_emulator shell uiautomator dump /sdcard/window.xml > /dev/null \
            || ! on_emulator exec-out cat /sdcard/window.xml > "$dumpFilePath" || ! grep -q "<hierarchy" "$dumpFilePath"; then
        on_emulator logcat -d -v threadtime > "$screenshotDirectory/logcat.txt"
        echo "The UI dump failed; see $dumpFilePath and logcat.txt in the artifact." >&2
        exit 1
    fi
    button=$(grep -oiE "text=\"($dialogButtons)\"[^>]*bounds=\"[^\"]*\"" "$dumpFilePath" | head -1) || true
    [ -n "$button" ] || return 1
    bounds=$(grep -oE 'bounds="[^"]*"' <<<"$button" | grep -oE '[0-9]+' | tr '\n' ' ')
    read -r left top right bottom <<<"$bounds"
    on_emulator shell input tap $(( (left + right) / 2 )) $(( (top + bottom) / 2 ))
    sleep 2
}

# With the dialogs gone the D-pad below moves through the home screen instead of dialog buttons.
for _ in 1 2 3 4 5 6 7 8; do
    tap_dialog_button || break
done
if tap_dialog_button; then
    on_emulator logcat -d -v threadtime > "$screenshotDirectory/logcat.txt"
    echo "A first-start dialog is still open after eight answers; see consent.png and logcat.txt in the artifact." >&2
    exit 1
fi
on_emulator exec-out screencap -p > "$screenshotDirectory/home.png"

# Eight presses reach the edge in that direction and then press against it, which is where focus bugs show.
for direction in UP DOWN LEFT RIGHT; do
    for _ in 1 2 3 4 5 6 7 8; do
        on_emulator shell input keyevent "KEYCODE_DPAD_$direction"
    done
    sleep 1
    on_emulator exec-out screencap -p > "$screenshotDirectory/dpad-$direction.png"
done

# The full log stays for diagnosis; only a crash of our process counts, not one of another emulator app.
# A Java crash logs "AndroidRuntime: Process: <package>, PID: ..." right after "FATAL EXCEPTION";
# a native crash logs "Fatal signal 11 (SIGSEGV), ... pid 500 (<package>)".
on_emulator logcat -d -v threadtime > "$screenshotDirectory/logcat.txt"
if grep -E "AndroidRuntime: Process: $packageName,|ANR in $packageName|Fatal signal .*\($packageName\)" "$screenshotDirectory/logcat.txt"; then
    echo "The launcher crashed or hung; see logcat.txt in the artifact." >&2
    exit 1
fi
# No crash is not enough: the launcher must still be the activity in front after all the presses.
if ! on_emulator shell dumpsys activity activities | grep -q "ResumedActivity.*$packageName/"; then
    echo "The launcher is not in front at the end; see the screenshots and logcat.txt in the artifact." >&2
    exit 1
fi
echo "No crash, no ANR, the launcher is in front."
