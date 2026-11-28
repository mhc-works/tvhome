#!/usr/bin/env python3
"""Release helper for the launcher: computes what a release needs, from git and the date.

    release.py next-version [--date YYYY-MM-DD]

next-version prints "<version name> <version code>", for example "2026.11.28.1 26112801": the name is
YYYY.MM.DD.N (Europe/Berlin date, N the day's running number from the existing v* tags), the code YYMMDDNN.
Exits 1 when N would pass 99. Run it inside the git repository.
"""
import argparse
import datetime
import subprocess
import sys
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

# The owner's TVs are in Germany: the release date rolls over at Berlin midnight.
RELEASE_TIME_ZONE = "Europe/Berlin"

MAX_RELEASES_PER_DAY = 99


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
    arguments = parser.parse_args()
    if arguments.command == "next-version":
        print(*next_version(arguments.date or berlin_today()))


if __name__ == "__main__":
    main()
