#!/usr/bin/env bash
# The APK size gate: the release APK must stay under 640 KB (655,360 B), the launcher targets 1 GB TVs.
# Prints the size and exits 1 when the APK is at or over the limit. check.sh and the release workflow both call it.
# Usage: launcher/apk-size-gate.sh [apk]   (default: the release APK under launcher/app/build)
set -euo pipefail
MAX_APK_BYTES=655360
apk_file_path="${1:-$(dirname "$0")/app/build/outputs/apk/release/app-release.apk}"
apk_size_bytes=$(stat -c %s "$apk_file_path" 2>/dev/null || stat -f %z "$apk_file_path")
echo "launcher check: APK $apk_size_bytes B of $MAX_APK_BYTES"
if [ "$apk_size_bytes" -ge "$MAX_APK_BYTES" ]; then
    echo "launcher check: the APK is over the size gate" >&2
    exit 1
fi
