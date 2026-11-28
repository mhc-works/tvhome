#!/usr/bin/env bash
# Runs inside the emulator: install the release APK, start Home, press the D-pad from every edge, keep screenshots,
# fail on a crash or an ANR of the launcher. Usage: emulator-smoke.sh <apk> <screenshot directory>
set -euo pipefail
apkFilePath="$1"
screenshotDirectory="$2"
packageName=com.mhc_works.tvhome
mkdir -p "$screenshotDirectory"

adb install -r "$apkFilePath"
adb logcat -c
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$packageName/.MainActivity"
sleep 5
adb exec-out screencap -p > "$screenshotDirectory/home.png"

# Eight presses reach the edge in that direction and then press against it, which is where focus bugs show.
for direction in UP DOWN LEFT RIGHT; do
    for _ in 1 2 3 4 5 6 7 8; do
        adb shell input keyevent "KEYCODE_DPAD_$direction"
    done
    sleep 1
    adb exec-out screencap -p > "$screenshotDirectory/dpad-$direction.png"
done

adb logcat -d > "$screenshotDirectory/logcat.txt"
if grep -E "FATAL EXCEPTION|ANR in com.mhc_works.tvhome" "$screenshotDirectory/logcat.txt"; then
    echo "The launcher crashed or hung; see logcat.txt in the artifact." >&2
    exit 1
fi
echo "No crash, no ANR."
