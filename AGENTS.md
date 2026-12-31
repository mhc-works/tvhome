# AGENTS.md

Rules for coding agents working on MHC TV-Home, a launcher for Android TV (package `com.mhc_works.tvhome`). It started from Clean Your TV (Gathin23/cleanyourtv) and now stands alone (`docs/adr/0005-mhc-tv-home-stands-alone.md`). Two TVs run it: a Philips TA5 and a PEAQ "AI PONT DE".

## Basic principle: ponytail, level full

Code by the `ponytail` skill at level `full`: the smallest change that solves the whole task. On top of it, in this repo:

- A new dependency needs a ticket first.
- New logic with a branch, a loop or a parser gets one small test.
- A shortcut with a known limit gets a comment `shortcut: <the limit>, <when to upgrade>`.
- Never shortened: accessibility and the calibration real hardware needs.
- End every reply with one or two lines on what you skipped or did not check, and any risk the owner must know.

## Repo map

The launcher is in `launcher/` (`check.sh` is the gate), the ADB tools in `tools/`, the tests in `tests/`, the docs in `docs/`. The table of every path: `docs/agents/repo-map.md`.

`tvs/<name>/` (one TV's address, keys and favourite channels; only `tvs/template.json` and `tvs/README.md` are tracked), `backup/`, `shots/` and `traces/` are git-ignored: they hold addresses, keys and device dumps, and stay out of the tree. The older `work/` and `themes-local/` are git-ignored too.

## Technical limits

- **APK under 640 KB** (655,360 B): `launcher/app/build/outputs/apk/release/app-release.apk`. `launcher/check.sh` and CI enforce it.
- **`minSdk` 26**, and no permission added to the launcher.
- **No new dependency** without a ticket.
- **Network only for pictures and ratings**: `Artwork` (TVmaze, TMDB), `Scores` (OMDb) and `ImageCache` are the only classes that open a connection, each for the card in focus only. A new host needs an ADR in `docs/adr/` and a line in the Settings hint. No analytics, telemetry, background service or polling, no blur, no video: the TVs have 1 GB of RAM.
- **No uninstalling.** A debloat list disables; `pm hide` or `pm block` only with the matching undo in the list header. A firmware updater stays enabled.
- **Defaults may change.** One owner, two TVs: a better default simply becomes the default, and the PR says what it changes on which TV.
- **The safety checks stay**: the Home guard in `tools/disable.sh`, `tools/check.py`, `launcher/build-and-install.sh`, and the list of packages the TV needs.

## No identifiers or addresses in the tree

This repo is public. Commits, lists, docs, tests, screenshots and PRs hold no IP address, hostname, Wi-Fi name, account email, serial number, Android ID, MAC address, ADB key or API key, and no private person's name. Per-TV values live in `tvs/<name>/config.json`; refer to them by key name. Write `<tv ip>` or `192.168.1.50`. From `tools/tv.py --probe`, `getprop` and backups, quote only the model, Android version and firmware build. The one exception is the contact address in `PRIVACY.md` (an address made only for this app; a test allows exactly one). Security problems go to the owner privately (`SECURITY.md`), never into an issue.

## Setting up a TV

Read `docs/TROUBLESHOOTING.md` first, and follow `.claude/skills/tv-deploy/SKILL.md` for the install, the profile push and the checks.

1. Before any key press or app start, `tools/tv.py --front` must name our launcher, or the call carries `--guard`. Another app in front means someone is watching: stop and ask.
2. Run `tools/disable.sh <list>` only on a list whose Home guard passes; undo with `tools/restore.sh`. The stock launcher goes only after ours is the Home owner.
3. A button handled by an accessibility helper needs a press on the real remote, and a force-stop of the launcher switches the helpers off.
4. Leave the TV as found: undo what a check hid or toggled, and close ADB port 5555 when the work is done (`tools/adb-closed.py` checks it).

## Before a change is done

| Check | How |
|---|---|
| The gate | Run `launcher/check.sh` and read its exit code (never pipe it): launcher tests, lint with zero errors, release build, APK size gate, then the Python tests. It skips the build when nothing under `launcher/` differs from `origin/main`; `--force-build` builds anyway. |
| A real TV | Only a PR labelled `needs-tv` (it touches device code) is tried on a real TV before merge, not only the emulator; releases reach the TVs through Play (`docs/adr/0012-releases-reach-the-tvs-through-plays-internal-test-track.md`), and a TV's profile is pushed on setup or when it changes, not after every install. The check: `tools/tv.py --screenshot shots/after.png DPAD_DOWN`, the D-pad from every edge (Up, Down, Left, Right). The PR names the TV, Android version and firmware. |
| Screenshots | A visual change has one from the TV; keep it in `shots/` and tell the owner to attach it, since an agent cannot upload it. Blur Wi-Fi names, people's names and cities. |
| Performance | A performance claim shows `tools/bench.py` before and after (`docs/workflows/perf-ab.md`). |
| Stray files | Nothing that nothing links to. |

## Branches and pull requests

Every change reaches `main` through a pull request, one branch per ticket from `origin/main`. Never push to `main`. Enable the pre-push gate once per clone: `git config core.hooksPath .githooks`. The PR body follows the `pr` skill; issues and labels are in `docs/agents/`.

Before pushing to a branch that already has a PR, run `gh pr view <number> --json state`: a merged PR takes no more commits (open a new branch from `origin/main`). A PR that changes source code needs `/review-fix-push` (it contains `/code-review`) on its newest commit before you ask the owner to merge; the check `review-fix-push` enforces it. Close an issue only once its PR is merged. The owner merges unless they say otherwise.

## Agent skills

- Issue tracker: GitHub Issues of this repo, via the `gh` CLI. See `docs/agents/issue-tracker.md`.
- Triage labels: the five default labels. See `docs/agents/triage-labels.md`.
- Domain docs: single-context, `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.

## Workflows

Read the one that fits before you start; each ends with its check.

- `docs/workflows/launcher-switch.md`: a launcher key that changes nothing until a theme or `config.xml` turns it on.
- `docs/workflows/remove-setting.md`: take a row out of Launcher settings and leave nothing behind.
- `docs/workflows/translation.md`: add a launcher language, or fill missing strings.
- `docs/workflows/perf-ab.md`: check a launcher change for performance regressions, and measure an improvement.
