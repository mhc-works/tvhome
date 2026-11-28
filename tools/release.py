#!/usr/bin/env python3
"""Release helper for the launcher: computes what a release needs, from git and the date.

    release.py next-version [--date YYYY-MM-DD]
    release.py notes [--until ISO_TIME]

next-version prints "<version name> <version code>", for example "2026.11.28.1 26112801": the name is
YYYY.MM.DD.N (Europe/Berlin date, N the day's running number from the existing v* tags), the code YYMMDDNN.
Exits 1 when N would pass 99. Run it inside the git repository.

notes prints the "what's new" text: the titles of the PRs merged into main since the last v* tag (read through
`gh`, so it needs GH_TOKEN or a login), oldest first (with --until, only those merged at or before that time), one per line, cut at a line end to 500 characters (Play's limit).
No PR since the tag: one default line.
"""
import argparse
import datetime
import json
import subprocess
import sys
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

# The owner's TVs are in Germany: the release date rolls over at Berlin midnight.
RELEASE_TIME_ZONE = "Europe/Berlin"

MAX_RELEASES_PER_DAY = 99
MAX_NOTES_CHARACTERS = 500
DEFAULT_NOTE = "Improvements and fixes."


def next_version(day):
    tags = subprocess.run(["git", "tag", "--list", f"v{day:%Y.%m.%d}.*"], capture_output=True, text=True,
                          check=True, timeout=30).stdout.split()
    taken = [int(tag.rsplit(".", 1)[1]) for tag in tags if tag.rsplit(".", 1)[1].isdigit()]
    number = max(taken, default=0) + 1
    if number > MAX_RELEASES_PER_DAY:
        sys.exit(f"release.py: {day:%Y-%m-%d} already has {MAX_RELEASES_PER_DAY} releases; wait for tomorrow")
    return f"{day:%Y.%m.%d}.{number}", f"{day:%y%m%d}{number:02d}"


def notes(until=None):
    last_tag = subprocess.run(["git", "describe", "--tags", "--abbrev=0", "--match", "v*"], capture_output=True,
                             text=True, timeout=30).stdout.strip()
    search = []
    since = ""
    if last_tag:
        tag_time = subprocess.run(["git", "log", "-1", "--format=%cI", last_tag], capture_output=True, text=True,
                                 check=True, timeout=30).stdout.strip()
        since = datetime.datetime.fromisoformat(tag_time).astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        search = ["--search", f"merged:>={since}"]
    pull_requests = json.loads(subprocess.run(
        ["gh", "pr", "list", "--state", "merged", "--base", "main", "--limit", "100", "--json", "title,mergedAt",
         *search], capture_output=True, text=True, check=True, timeout=60).stdout)
    # ISO timestamps in one format compare as text; the tag's own PR merged at or before the tag, so ">" drops it.
    # `until` (the release's merge commit time) keeps out a PR merged after it: a later PR belongs to the next release.
    until_utc = until and datetime.datetime.fromisoformat(until).astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    titles = [pr["title"] for pr in sorted(pull_requests, key=lambda pr: pr["mergedAt"])
              if pr["mergedAt"] > since and (not until_utc or pr["mergedAt"] <= until_utc)]
    text = ""
    for title in titles or [DEFAULT_NOTE]:
        if len(text) + len(title) + 1 > MAX_NOTES_CHARACTERS:
            break
        text += title + "\n"
    return text or (titles[0][:MAX_NOTES_CHARACTERS - 1] + "\n")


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
    notes_command = commands.add_parser("notes", help="print the what's new text from the PRs merged since the last tag")
    notes_command.add_argument("--until", help="ISO time: leave out PRs merged after it (the release's merge commit time)")
    arguments = parser.parse_args()
    if arguments.command == "next-version":
        print(*next_version(arguments.date or berlin_today()))
    else:
        print(notes(arguments.until), end="")


if __name__ == "__main__":
    main()
