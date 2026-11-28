#!/usr/bin/env bash
# The repo's gate, the same checks CI runs: the launcher's unit tests, lint, release build and APK size gate, then
# the Python tests (list format, README tables, switches, translations).
# Exits non-zero on the first failure, so a caller (an agent, the pre-push hook) never needs to read the output.
#
# The launcher build is skipped when nothing under launcher/ differs from origin/main: a docs or tools change
# cannot move the APK. CI builds every time.
#
# Usage: launcher/check.sh        JAVA_HOME (JDK 17) and ANDROID_HOME default to the Linux paths below.
set -euo pipefail
cd "$(dirname "$0")"
# Run from the pre-push hook, GIT_DIR and its friends name this repository: a test that calls `git init` in a
# temp folder would then reconfigure this one. Without them git looks at the folder it is run in.
unset $(git rev-parse --local-env-vars)
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
MAX_APK_BYTES=655360
ROOT=$(cd .. && pwd)

# A Java line over 120 characters, added since origin/main (the working tree counts too).
if git -C "$ROOT" rev-parse -q --verify origin/main >/dev/null; then
    long=$(git -C "$ROOT" diff -U0 origin/main -- '*.java' | awk '
        /^\+\+\+ /   { file = substr($0, 7); next }
        /^@@/        { split($3, at, ","); line = substr(at[1], 2) - 1; next }
        /^\+/        { line++; if (length($0) > 121) print file ":" line ": " substr($0, 2) }' || true)
    if [ -n "$long" ]; then
        echo "launcher check: Java lines over 120 characters:" >&2
        echo "$long" >&2
        exit 1
    fi
fi

# No private value (address, mail, key, home path) in any tracked file; a finding names file and line, not the value.
if ! python3 "$ROOT/tools/scan_tree.py" "$ROOT" >&2; then
    echo "launcher check: FAILED in the tree scan (tools/scan_tree.py)" >&2
    exit 1
fi

# Tracked and untracked files under launcher/, against origin/main; no origin/main means build.
if git -C "$ROOT" rev-parse -q --verify origin/main >/dev/null \
        && git -C "$ROOT" diff --quiet origin/main -- launcher \
        && [ -z "$(git -C "$ROOT" status --porcelain -- launcher)" ]; then
    echo "launcher check: launcher/ is as on origin/main; build skipped"
else
    # A release build needs a signing key. A machine without the owner's key has none, so the gate makes a
    # throwaway one (throwaway-key.sh); a configured key is left alone.
    . ./throwaway-key.sh
    log=$(mktemp)
    if ! ./gradlew --no-daemon -q testReleaseUnitTest lintRelease assembleRelease bundleRelease >"$log" 2>&1; then
        echo "launcher check: FAILED in the launcher build; the last lines, the full log is $log" >&2
        tail -n 40 "$log" >&2
        exit 1
    fi
    rm -f "$log"

    apk=app/build/outputs/apk/release/app-release.apk
    size=$(stat -c %s "$apk" 2>/dev/null || stat -f %z "$apk")
    echo "launcher check: tests, lint and build passed; APK $size B of $MAX_APK_BYTES"
    if [ "$size" -ge "$MAX_APK_BYTES" ]; then
        echo "launcher check: the APK is over the size gate" >&2
        exit 1
    fi
fi

echo "launcher check: running the Python tests"
log=$(mktemp)
if ! (cd "$ROOT" && python3 -m unittest discover -s tests -q) >"$log" 2>&1; then
    echo "launcher check: FAILED in the Python tests; the failures, the full log is $log" >&2
    grep -E "^(FAIL|ERROR):" "$log" >&2 || true
    tail -n 25 "$log" >&2
    exit 1
fi
tail -n 3 "$log"
rm -f "$log"
echo "launcher check: all passed"
