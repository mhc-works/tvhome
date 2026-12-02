#!/usr/bin/env python3
"""Release helper for the launcher: computes what a release needs, from git and the date.

    release.py next-version [--date YYYY-MM-DD] [--release | --local]
    release.py notes [--until ISO_TIME]
    release.py needs-tv < changed-paths

next-version prints "<version name> <version code>", for example "2026.11.28.1 26112801": the name is
YYYY.MM.DD.N (Europe/Berlin date, N the day's running number from the existing v* tags), the code YYMMDDNN.
Exits 1 when N would pass 99. Run it inside the git repository. With --release (the release workflow) it also exits 1
when the newest v* tag is not in HEAD's history: a rerun of an older release after a newer one would ship older code
under a higher version code. A rerun on the commit that was already tagged is allowed. With --local (a build for ADB)
the name ends in "-local" and the code is the newest release's, so the next Play release still updates that TV.

notes prints the "what's new" text: the titles of the PRs merged into main since the last v* tag (read through
`gh`, so it needs GH_TOKEN or a login), oldest first (with --until, only those merged at or before that time), one per line, cut at a line end to 500 characters (Play's limit).
No PR since the tag: one default line.

needs-tv reads changed paths, one per line, and prints "yes" when one is device code (key handling and the
accessibility key services, device config, Live TV and channels, the launcher manifest), else "no".
"""
import argparse
import datetime
import json
import re
import subprocess
import sys
import time
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

# The owner's TVs are in Germany: the release date rolls over at Berlin midnight.
RELEASE_TIME_ZONE = "Europe/Berlin"

MAX_RELEASES_PER_DAY = 99
MAX_NOTES_CHARACTERS = 500
DEFAULT_NOTE = "Improvements and fixes."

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
    return f"{day:%Y.%m.%d}.{number}", f"{day:%y%m%d}{number:02d}"


RELEASE_TAG = re.compile(r"v(\d{2})(\d{2})\.(\d{2})\.(\d{2})\.(\d+)")


def newest_release_code():
    """The version code of the newest v* release tag, or None before the first release."""
    for tag in subprocess.run(["git", "tag", "--list", "v*", "--sort=-v:refname"], capture_output=True, text=True,
                              check=True, timeout=30).stdout.split():
        match = RELEASE_TAG.fullmatch(tag)
        if match:
            _, year, month, day, number = match.groups()
            return f"{year}{month}{day}{int(number):02d}"
    return None


def newest_release_tag_is_in_head():
    """True when there is no v* tag yet, or the newest one (by version) is HEAD or one of its ancestors."""
    release_tags_newest_first = subprocess.run(["git", "tag", "--list", "v*", "--sort=-v:refname"], capture_output=True,
                                               text=True, check=True, timeout=30).stdout.split()
    if not release_tags_newest_first:
        return True
    return subprocess.run(["git", "merge-base", "--is-ancestor", release_tags_newest_first[0], "HEAD"],
                          timeout=30).returncode == 0


GH_READ_ATTEMPTS = 3


def utc_text(iso_time):
    """An ISO time as UTC in the one format GitHub prints, so two of them compare as text."""
    return datetime.datetime.fromisoformat(iso_time).astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def merged_pull_requests(gh_search_arguments):
    """The merged PRs into main as gh lists them; a failed read is tried again, after 1 s and then 2 s."""
    command = ["gh", "pr", "list", "--state", "merged", "--base", "main", "--limit", "100", "--json", "title,mergedAt,mergeCommit",
               *gh_search_arguments]
    for attempt in range(GH_READ_ATTEMPTS):
        try:
            return json.loads(subprocess.run(command, capture_output=True, text=True, check=True, timeout=60).stdout)
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            if attempt == GH_READ_ATTEMPTS - 1:
                raise
            time.sleep(2 ** attempt)


def notes(until=None):
    described = subprocess.run(["git", "describe", "--tags", "--abbrev=0", "--match", "v*"], capture_output=True,
                               text=True, timeout=30)
    last_tag = described.stdout.strip()
    # describe also fails when there is no v* tag yet; any other failure must not list every PR ever merged.
    if described.returncode != 0 and subprocess.run(["git", "tag", "--list", "v*"], capture_output=True, text=True,
                                                    check=True, timeout=30).stdout.strip():
        sys.exit(f"release.py: git describe failed: {described.stderr.strip()}")
    gh_search_arguments = []
    since = ""
    tag_commit = ""
    if last_tag:
        tag_commit = subprocess.run(["git", "rev-list", "-n", "1", last_tag], capture_output=True, text=True,
                                    check=True, timeout=30).stdout.strip()
        tag_time = subprocess.run(["git", "log", "-1", "--format=%cI", last_tag], capture_output=True, text=True,
                                 check=True, timeout=30).stdout.strip()
        since = utc_text(tag_time)
        gh_search_arguments = ["--search", f"merged:>={since}"]
    # shortcut: a rerun after a failed upload finds the tag the failed run pushed, so its notes fall back to the
    # default line; upgrade to skipping a tag on the checked-out commit if reruns become common.
    # shortcut: --limit 100 drops the oldest PRs when more were merged since the last tag; the 500-character cut
    # keeps far fewer anyway. Upgrade to paging if a release ever spans more than 100 PRs.
    pull_requests = merged_pull_requests(gh_search_arguments)
    # ISO timestamps in one format compare as text. The tag sits on its release PR's merge commit, but GitHub records
    # that PR as merged a second or two after the commit's time, so it is dropped by its merge commit, not by time.
    # `until` (the release PR's merge time) keeps out a PR merged after it: a later PR belongs to the next release.
    until_utc = until and utc_text(until)
    titles = [pr["title"] for pr in sorted(pull_requests, key=lambda pr: pr["mergedAt"])
              if pr["mergedAt"] > since and (not until_utc or pr["mergedAt"] <= until_utc)
              and (pr.get("mergeCommit") or {}).get("oid") != tag_commit]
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
    version_mode = version_command.add_mutually_exclusive_group()
    version_mode.add_argument("--release", action="store_true",
                              help="refuse when the newest v* tag is not in HEAD's history (stale rerun)")
    version_mode.add_argument("--local", action="store_true",
                              help="for an ADB build: name ends in -local, code is the newest release's")
    notes_command = commands.add_parser("notes", help="print the what's new text from the PRs merged since the last tag")
    notes_command.add_argument("--until", help="ISO time: leave out PRs merged after it (the release's merge commit time)")
    commands.add_parser("needs-tv", help="read changed paths on stdin, print yes or no")
    arguments = parser.parse_args()
    if arguments.command == "next-version":
        if arguments.release and not newest_release_tag_is_in_head():
            sys.exit("release.py: a newer release is already tagged after this commit; merge again instead of rerunning")
        name, code = next_version(arguments.date or berlin_today())
        if arguments.local:
            name, code = name + "-local", newest_release_code() or code
        print(name, code)
    elif arguments.command == "notes":
        print(notes(arguments.until), end="")
    elif arguments.command == "needs-tv":
        print("yes" if needs_tv(sys.stdin.read().split("\n")) else "no")


if __name__ == "__main__":
    main()
