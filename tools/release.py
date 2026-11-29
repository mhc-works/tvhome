#!/usr/bin/env python3
"""Release helper for the launcher: computes what a release needs, from git and the date.

    release.py next-version [--date YYYY-MM-DD]
    release.py needs-tv < changed-paths

next-version prints "<version name> <version code>", for example "2026.11.28.1 26112801": the name is
YYYY.MM.DD.N (Europe/Berlin date, N the day's running number from the existing v* tags), the code YYMMDDNN.
Exits 1 when N would pass 99. Run it inside the git repository.

needs-tv reads changed paths, one per line, and prints "yes" when one is device code (key handling and the
accessibility key services, device config, Live TV and channels, the launcher manifest), else "no".
"""
import argparse
import datetime
import re
import subprocess
import sys
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

# The owner's TVs are in Germany: the release date rolls over at Berlin midnight.
RELEASE_TIME_ZONE = "Europe/Berlin"

MAX_RELEASES_PER_DAY = 99

# The one list of device code: a change here is checked on a real TV before merge.
LAUNCHER_JAVA = "launcher/app/src/main/java/com/mhc_works/tvhome/"
LAUNCHER_RES = "launcher/app/src/main/res/"
DEVICE_PATH_PATTERNS = [re.compile(pattern) for pattern in (
    re.escape(LAUNCHER_JAVA) + r"\w*Key\w*\.java",  # key handling and key services (InternetKeys, VolumeKeys, RemoteKeys too)
    re.escape(LAUNCHER_JAVA) + r"(GamepadPassthrough|InputsRequestActivity)\.java",  # key filtering, the Input button
    re.escape(LAUNCHER_RES) + r"xml/\w*_key_service\.xml",  # accessibility service declarations
    re.escape(LAUNCHER_JAVA) + r"Config\.java",  # device profile
    re.escape(LAUNCHER_RES) + r"values/config\.xml",
    re.escape(LAUNCHER_JAVA) + r"(TvChannels|TvInputs|LiveTvBanner|InputNames|CoocaaSources|WatchNext)\.java",  # Live TV, channels, vendor sources
    re.escape(LAUNCHER_JAVA) + r"(Grants|BootReceiver)\.java",  # what the TV has granted, the Home choice after an update
    r"themes/[^/]+/config\.json|tvs/template\.json",  # device profiles that tools/theme.sh pushes
    r"examples/[^/]+/config\.json",  # a TV's example profile: remote scancodes, the Live TV banner
    r"launcher/app/src/main/AndroidManifest\.xml",
)]


# shortcut: `gh pr diff --name-only` lists only the new path of a rename, so moving a file out of a device path is not
# flagged; upgrade to `gh api repos/.../pulls/N/files` and its previous_filename if that bites.
def needs_tv(paths):
    return any(pattern.fullmatch(path) for path in paths for pattern in DEVICE_PATH_PATTERNS)


def next_version(day):
    tags = subprocess.run(["git", "tag", "--list", f"v{day:%Y.%m.%d}.*"], capture_output=True, text=True,
                          check=True, timeout=30).stdout.split()
    taken = [int(tag.rsplit(".", 1)[1]) for tag in tags if tag.rsplit(".", 1)[1].isdigit()]
    number = max(taken, default=0) + 1
    if number > MAX_RELEASES_PER_DAY:
        sys.exit(f"release.py: {day:%Y-%m-%d} already has {MAX_RELEASES_PER_DAY} releases; wait for tomorrow")
    return f"{day:%Y.%m.%d}.{number}", f"{day:%y%m%d}{number:02d}"


def berlin_today():
    try:
        return datetime.datetime.now(ZoneInfo(RELEASE_TIME_ZONE)).date()
    except ZoneInfoNotFoundError:
        # shortcut: Windows Python without tzdata has no Europe/Berlin; the local date is Berlin's on the owner's
        # PC in Germany. Upgrade to the tzdata package (needs a ticket) if a build runs elsewhere without tzdata.
        return datetime.date.today()


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    version_command = commands.add_parser("next-version", help="print the next version name and code")
    version_command.add_argument("--date", type=datetime.date.fromisoformat,
                                 help="the day to number (default: today in Europe/Berlin; for tests)")
    commands.add_parser("needs-tv", help="read changed paths on stdin, print yes or no")
    arguments = parser.parse_args()
    if arguments.command == "next-version":
        print(*next_version(arguments.date or berlin_today()))
    elif arguments.command == "needs-tv":
        print("yes" if needs_tv(sys.stdin.read().split("\n")) else "no")


if __name__ == "__main__":
    main()
