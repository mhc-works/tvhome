#!/usr/bin/env bash
# Builds a test build of the launcher, installs it on a known TV, grants what it needs there, pushes that TV's
# profile (tvs/<name>/config.json, see tvs/README.md) and prints one verification line.
# Stops with exit 3 and installs nothing when another app is in front, unless FORCE=1 (the owner said the TV is free).
# Usage (from anywhere): .claude/skills/tv-deploy/deploy.sh --tv <name>      (or TV=<name>; TV_HOST alone is not enough,
#                        the profile comes from the TV's file)
#   Add --no-profile for a plain reinstall: the profile in the app's external files folder survives an install.
# HOME_KEY_SERVICE=1 (default): the remote's gear opens the quick settings and the app-list button opens the Apps tab,
# in any app. On the Philips TA5 any key helper costs held volume keys their repeat (one step per press); to give the
# gear and app-list button up, run this with HOME_KEY_SERVICE=0 and switch the helper off:
#   tools/tv.py 'settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0'
# READ_TV_LISTINGS (Continue watching) and usage access (Recent apps) are granted here, since this build never
# reaches the TV's ADB itself. Notification access (Now playing) stays off on purpose.
set -euo pipefail
# Install and profile must reach the same TV, and the profile goes by name: a TV_HOST left in the shell does not count.
[ -z "${TV:-}" ] || unset TV_HOST
push_profile=1
remaining_arguments=()
for argument in "$@"; do
    if [ "$argument" = --no-profile ]; then push_profile=0; else remaining_arguments+=("$argument"); fi
done
set -- ${remaining_arguments[@]+"${remaining_arguments[@]}"}
. "$(dirname "$0")/../../../tools/tvname.sh"   # --tv <name> or TV=<name>
cd "$(dirname "$0")/../../.."
[ -n "${TV:-}" ] || { echo "deploy: name the TV: --tv <name> (a folder in tvs/, see tvs/README.md)" >&2; exit 2; }
T="tools/venv/bin/python tools/tv.py"
ask() { $T "$@" || { echo "deploy: the TV did not answer: $1" >&2; return 1; }; }
if ! front=$($T --front) && [ "${FORCE:-0}" != 1 ]; then
    echo "deploy: $front is in front; nothing installed (FORCE=1 to go ahead)" >&2
    exit 3
fi
JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64} ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk} \
    INPUT_KEY_SERVICE=1 HOME_KEY_SERVICE="${HOME_KEY_SERVICE:-1}" bash launcher/build-and-install.sh >/dev/null
perms=$(ask 'pm grant com.mhc_works.tvhome android.permission.READ_TV_LISTINGS 2>&1; appops set com.mhc_works.tvhome GET_USAGE_STATS allow 2>&1')
# tv.py exits 0 whatever the TV's command did, so success is no output at all.
[ -z "$perms" ] || echo "deploy: permissions on $TV: $perms" >&2
[ "$push_profile" = 0 ] || tools/theme.sh --tv "$TV" >/dev/null
# Asked first, filtered after: inside a pipe a TV that did not answer would pass as "unknown".
home=$(ask 'cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME')
home=$(printf '%s\n' "$home" | grep -m1 -o 'name=[^ ]*' || echo 'name=unknown')
a11y=$(ask 'settings get secure enabled_accessibility_services')
listeners=$(ask 'settings get secure enabled_notification_listeners')
echo "deploy: $home | accessibility: $a11y | listeners: $listeners | $([ "$push_profile" = 1 ] && echo "profile $TV uploaded" || echo "profile not pushed")"
