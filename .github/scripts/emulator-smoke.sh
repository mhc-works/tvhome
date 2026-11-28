#!/usr/bin/env bash
# Runs inside the emulator: install the release APK, start Home, press the D-pad from every edge, keep screenshots,
# fail on a crash or an ANR of the launcher. Usage: emulator-smoke.sh <apk> <screenshot directory>
set -euo pipefail
apkFilePath="$1"
screenshotDirectory="$2"
packageName=com.mhc_works.tvhome
# values/strings.xml online_consent_title; the emulator runs in English.
consentTitle="Before anything leaves this TV"
mkdir -p "$screenshotDirectory"

# adb can lose the emulator for a few seconds after a snapshot boot ("device not found"); wait for it before each call.
on_emulator() {
    timeout 60 adb wait-for-device
    adb "$@"
}

on_emulator install -r "$apkFilePath"
# Our launcher owns Home, as on the TVs; otherwise its first start asks to choose the default home (Grants.homeChosen).
on_emulator shell cmd package set-home-activity "$packageName/.MainActivity"
on_emulator logcat -b all -c
on_emulator shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$packageName/.MainActivity"
sleep 5
on_emulator exec-out screencap -p > "$screenshotDirectory/consent.png"

# A fresh install opens the online consent first, Agree focused, Decline to its right (KeyConsent.ask). Decline sends
# nothing, and with the dialog gone the D-pad below moves through the home screen instead of two buttons.
on_emulator shell input keyevent KEYCODE_DPAD_RIGHT
on_emulator shell input keyevent KEYCODE_DPAD_CENTER
sleep 2
if on_emulator exec-out uiautomator dump /dev/tty | grep -q "$consentTitle"; then
    on_emulator logcat -d -v threadtime > "$screenshotDirectory/logcat.txt"
    echo "The online consent is still open after Decline; see consent.png and logcat.txt in the artifact." >&2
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
