# Repo map

Paths move: when this table and the tree disagree, the tree is right, and the table gets fixed in the same change.

| Path | What it is |
|---|---|
| `launcher/` | The launcher: plain Java, AndroidX RecyclerView and DynamicAnimation. `app/src/main/java/com/mhc_works/tvhome/` is the code (`SettingsActivity` the Settings hub), `app/src/main/res/values/config.xml` the built-in configuration, `check.sh` the gate, `apk-size-gate.sh` its size check, `build-and-install.sh` the install on a TV (needs the two `TVHOME_APP_SIGNING_KEYSTORE_*` signing settings, `docs/release-signing.md`), `throwaway-key.sh` the gate's own size-only key for each pair not configured, `local.properties.example` the template of the git-ignored `local.properties`. `.claude/skills/tv-deploy/deploy.sh --tv <name>` is the one command for a test build: install, grants, profile (skipped with `--no-profile`), check. |
| `tools/` | The ADB client `tv.py`, `tvtarget.py` (a TV's name to its address) and `tvname.sh` (the same for shell scripts), and the scripts: `disable.sh` and `restore.sh` (with `.ps1` twins), `theme.sh`, `check.py`, `recovery.py`, `adb-closed.py`, `privacy.py`, `export_public_tree.py` (writes what `main` tracks into an empty folder, checks it in a scratch copy and prints its checksum: the first commit of the public repo), `scan_tree.py` (searches the tracked files for addresses, mail addresses, keys, home paths and keystore files by name, except the one contact address in `PRIVACY.md`; `launcher/check.sh` and CI run it), `setup-tv.py` (guided first setup of a TV), `b64push.py`, `channels.py` (the PEAQ's Live TV channel order), and the measuring tools `bench.py`, `trace.py`, `flamechart.py`, `screendiff.py`, `relay.py`, `race_calendar.py`, and `release.py` (`next-version --local`: the version of a local build, from the date and the `v*` tags; `needs-tv`: whether changed paths touch device code). Usage is in each script's first lines; the larger ones have a guide beside them (`tools/*.md`): read it before running the script. |
| `examples/peaq-ai-pont-de/` | The PEAQ's debloat list and a channel-order template (`channels.txt`, example lines only). |
| `examples/philips-ta5/` | The Philips TA5's debloat list, rebuilt from the recovery records. |
| `themes/` | `default/` and the theme guide; the keys are in `themes/README.md`. |
| `tvs/` | One folder per TV (`tvs/<name>/config.json`: address and profile). Only `template.json` and the README are tracked; the rest is git-ignored. |
| `tests/` | Python `unittest` suite: the tools against fake TVs, resources, locales, switches, docs. |
| `docs/` | `release-signing.md` (the upload key and the app signing key; `play-store/` holds the store listing its Play checklist fills in: German texts, icon, feature graphic, banner, screenshots), `TROUBLESHOOTING.md`, `REMOTE.md`, `modules.md` and `specs/` (module cards), `switches.md`, `settings-layout-spec.md`, feature notes (`sky.md`, `app-library.md`, `watch-next.md`), `adr/`, `workflows/`, `agents/`. |
| `GLOSSARY.md`, `CODING_STANDARDS.md` | The project's words, to use in names; the judgement calls a reviewer applies to a launcher change (`code-review` skill). |
| `.claude/skills/tv-deploy/` | Build, install and verify on a TV. |
| `.github/CODEOWNERS` | Names the owner whose approval a ruleset on `main` can require for every PR. |
| `.github/workflows/ci.yml` | Python tests, launcher build, APK size gate. |
| `.github/workflows/emulator-smoke.yml`, `.github/scripts/emulator-smoke.sh` | On a PR labelled `release`: boots an Android TV emulator, presses the D-pad from every edge, fails on a crash or ANR of the launcher. |
| `.github/workflows/needs-tv.yml` | On every same-repo PR: adds the `needs-tv` label when `tools/release.py needs-tv` finds device code in the changed paths, removes it otherwise. |
| `.github/workflows/review-fix-push.yml` | On every PR: fails while it changes source code and `/review-fix-push` has not reviewed its newest commit. |
| `.github/workflows/release.yml` | A merged PR labelled `release`: calls the shared workflow of `mhc-works/android-release`, which runs `launcher/check.sh --force-build`, sets the version, signs the bundle, tags and uploads to Play's internal track. |
| `.githooks/pre-push` | Runs `launcher/check.sh`. |
| `README.md`, `LICENSE`, `SECURITY.md`, `CODE_OF_CONDUCT.md`, `PRIVACY.md` | For people. `PRIVACY.md` is the privacy policy and the Data safety draft; a test checks it names every host in the code. |
