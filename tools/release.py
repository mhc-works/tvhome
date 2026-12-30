#!/usr/bin/env python3
"""Helper for the launcher's version and its PRs. The releases themselves are numbered by the shared release workflow
(mhc-works/android-release).

    release.py next-version --local [--date YYYY-MM-DD]
    release.py needs-tv < changed-paths

next-version --local prints "<version name> <version code>" for a local build over ADB, for example
"2026.11.28.2-local 26112801". The name is the next release's, YYYY.MM.DD.N (Europe/Berlin date, N the day's running
number from the existing v* tags), with "-local" at the end. The code, YYMMDDNN, is the newest release's, so the next
Play release still updates that TV. Exits 1 when N would pass 99. Run it inside the git repository.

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
RELEASE_TAG = re.compile(r"v(\d{4}\.\d{2}\.\d{2})\.(\d+)")  # v2026.11.28.1: the day and its number

# The one list of device code: a change here is checked on a real TV before merge.
LAUNCHER_JAVA = "launcher/app/src/main/java/com/mhc_works/tvhome/"
LAUNCHER_RES = "launcher/app/src/main/res/"
DEVICE_PATH_PATTERNS = [re.compile(pattern) for pattern in (
    re.escape(LAUNCHER_JAVA) + r"\w*Key\w*\.java",  # key handling and key services (InternetKeys, VolumeKeys, RemoteKeys too)
    re.escape(LAUNCHER_JAVA) + r"(GamepadPassthrough|InputsRequestActivity)\.java",  # key filtering, the Input button
    re.escape(LAUNCHER_RES) + r"xml/\w*_key_service\.xml",  # accessibility service declarations
    re.escape(LAUNCHER_JAVA) + r"Config(Keys)?\.java",  # device profile and the settings table
    re.escape(LAUNCHER_RES) + r"values/config\.xml",
    re.escape(LAUNCHER_JAVA) + r"(TvChannels|TvInputs|LiveTvBanner|InputNames|CoocaaSources|WatchNext)\.java",  # Live TV, channels, vendor sources
    re.escape(LAUNCHER_JAVA) + r"(Grants|BootReceiver)\.java",  # what the TV has granted, the Home choice after an update
    r"themes/[^/]+/config\.json|tvs/template\.json",  # device profiles that tools/theme.sh pushes
    r"launcher/app/src/main/assets/profiles/[^/]+\.json",  # the device profiles shipped in the app, chosen by model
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
    return f"{day:%Y.%m.%d}.{number}", version_code(day, number)


def version_code(day, number):
    return f"{day:%y%m%d}{number:02d}"


def release_tags_newest_first():
    return subprocess.run(["git", "tag", "--list", "v*", "--sort=-v:refname"], capture_output=True, text=True,
                          check=True, timeout=30).stdout.split()


def newest_release_code():
    """The version code of the newest v* release tag, or None before the first release."""
    for tag in release_tags_newest_first():
        match = RELEASE_TAG.fullmatch(tag)
        if match:
            return version_code(datetime.datetime.strptime(match[1], "%Y.%m.%d"), int(match[2]))
    return None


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
    version_command = commands.add_parser("next-version", help="print the version name and code of a local build")
    version_command.add_argument("--date", type=datetime.date.fromisoformat,
                                 help="the day to number (default: today in Europe/Berlin; for tests)")
    version_command.add_argument("--local", action="store_true", required=True,
                                 help="for an ADB build: name ends in -local, code is the newest release's")
    commands.add_parser("needs-tv", help="read changed paths on stdin, print yes or no")
    arguments = parser.parse_args()
    if arguments.command == "next-version":
        name, code = next_version(arguments.date or berlin_today())
        print(name + "-local", newest_release_code() or code)
    elif arguments.command == "needs-tv":
        print("yes" if needs_tv(sys.stdin.read().split("\n")) else "no")


if __name__ == "__main__":
    main()
