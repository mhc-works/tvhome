# MHC TV-Home

A small home screen for Android TV and Google TV. It shows what you started watching, what your apps
recommend and what you saved for later, on a clean, dark screen, and it is built to stay fast on TVs
with 1 GB of RAM.

The code is developed in [mhc-works/tvhome](https://github.com/mhc-works/tvhome). MHC TV-Home started
from [Clean Your TV](https://github.com/Gathin23/cleanyourtv) by Gathin and still contains parts of it;
see [Licence and origin](#licence-and-origin).

## What it does

| Part | What it is |
|---|---|
| **Home** | Rows under a hero card: Weiterschauen (titles you started in your apps), Merkliste (your own watchlist), Empfehlungen (what your apps suggest, never ranked by the home screen) and recently used apps. The order of the rows is yours to set. |
| **Apps** | All installed apps in a grid, with hidden apps and 4 to 7 tiles per row. |
| **TV tab** | Live TV and the TV's inputs. Inputs can be hidden. |
| **Scores and artwork** | Optional. Ratings and pictures for the card in focus, fetched only after you switch them on and give your own keys. |
| **Quick settings** | A panel of tiles for the TV's most used settings, opened with the remote's gear button. |
| **Launcher settings** | Rows, apps, remote buttons, appearance, permissions, backup and reset, and an About section. All on the TV, with the remote. |
| **Remote buttons** | Keeps the Input, gear and app buttons working after the stock launcher is gone, through an optional accessibility helper. |
| **Themes** | A `config.json` pushed over Wi-Fi sets colours, wallpaper and layout without a rebuild. |
| **Clock screensaver** | A drifting clock, so nothing burns in. |

The launcher is plain Java with AndroidX RecyclerView and DynamicAnimation, `minSdk` 26 (Android 8.0), an
APK under 640 KB, no blur, no video, no background services, no analytics. The only network use is
artwork and scores, for the card in focus.

<details>
<summary><b>Languages</b></summary>

English and German. The launcher follows the TV's language; a TV set to another language shows English.

</details>

## Build and install

You need JDK 17 and Android SDK platform 34 with build-tools 34.0.0, and debugging over ADB switched on
in the TV's developer options.

```bash
python3 -m venv tools/venv && tools/venv/bin/pip install -r tools/requirements.txt
TV_HOST=<tv ip> launcher/build-and-install.sh
```

The release is signed with your own key; [docs/release-signing.md](docs/release-signing.md) says how to make and back it up, and which four settings name it.

Every tool also takes the name of a TV instead of its address: `launcher/build-and-install.sh --tv ta5`, `tools/disable.sh --tv peaq <list>`, `TV=ta5 tools/tv.py --probe`. A TV's name, address, profile and channel favourites live in `tvs/<name>/config.json` ([tvs/README.md](tvs/README.md)); `TV_HOST` still works and, without `--tv`, wins.

The script builds the APK, installs it and makes it the home screen. `tools/tv.py` is the ADB client the
other tools use (commands, screenshots, key presses); `tools/restore.sh` undoes what `tools/disable.sh`
turned off. Each tool's usage is at the top of the file. If something goes wrong, see
[docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md).

To change which Home it uses later, open Launcher settings and choose the default home; the TV's own
launcher stays installed.

## Tools

| Tool | What it does |
|---|---|
| [`tools/tv.py`](tools/tv.py) | Pure-Python ADB client: shell, batch, push, pull, reboot, `--front` (what is in front), and screenshots, optionally pressing remote keys first and shrinking with `--width`. Works where the stock `adb` binary is blocked. |
| `tools/disable.sh`, `tools/restore.sh` | Turn off a TV's preloaded apps from a list with `pm disable-user`, and turn them back on. Nothing is uninstalled. |
| [`tools/setup-tv.py`](tools/setup-tv.py) | Guided first setup: explains developer options and ADB debugging, checks the connection and creates `tvs/<name>/config.json`. Run it with `tools/venv/bin/python`. |
| `tools/theme.sh` | Pushes a theme's `config.json` to the TV. |
| `tools/check.py`, `tools/adb-closed.py` | Check the TV's state, and that the ADB port is closed again. |
| `tools/privacy.py` | Audits the connected TV for voice, ACR and telemetry packages. It does not scan this repository for private data. |
| `tools/bench.py`, `tools/trace.py`, `tools/screendiff.py` | Measure the launcher on a TV. |
| [`tools/channels.py`](tools/channels.md) | Checks and restores the Live TV channel order of the PEAQ from the `channels` of its file in `tvs/`. |

## Settings and the default home

<details>
<summary><b>Launcher settings and the default home</b></summary>

- The gear in the header opens a short menu: **Launcher settings**, plus **Module cards** with `module_cards`
  and **App library** with the App library switch on. **All settings** for the TV's own settings is the gear at
  the top of the Schnelleinstellungen. The launcher's own page has these rows, top to bottom:
  - **Home screen**: each row on or off, the Apps that feed Weiterschauen and Empfehlung, how old a
    Weiterschauen title may be, and the **Hidden titles** of each row, where OK brings one back.
  - **Apps**: **Apps per row** 4, 5, 6 or 7, and the **Hidden apps**.
  - **TV**: **Station logos** on or off, and with `open_on_start_choice` **Open on start**: Off or an app
    that opens instead of Home the first time Home comes up after the TV starts. Once per boot, so Home and
    Back still reach the launcher.
  - **Remote buttons**, **Appearance** (animations and advanced effects, then a switch per source that sends a title out:
    **Online artwork**, **Scores**, and the TMDB and OMDb keys, typed with the TV's keyboard or
    pasted from the Android TV remote app; a key entered here wins over the theme's and is never in the
    backup), **Permissions**, and **Back up and reset** as the last page.
  - **Choose default home** opens Android's home picker.
- **Change the default home:** Launcher settings and the optional Default-home tile
  (`show_home_settings_shortcut`) open Android's home picker. Choose the original launcher to stop using
  MHC TV-Home as Home, or MHC TV-Home to return. The original launcher must be enabled; if the install
  script disabled it, run the restore script below first. Some TVs provide no home picker.

</details>

## How the scripts protect Home

<details>
<summary><b>How the scripts protect Home</b></summary>

The install scripts ask the TV which launcher owns Home and only disable one they recognise, the four
in `KNOWN_STOCK_LAUNCHERS`: `com.google.android.tvlauncher`, `com.google.android.apps.tv.launcherx`,
`com.google.android.leanbacklauncher` and Xiaomi's `com.mitv.tvhome` (PatchWall). Pass
`STOCK_LAUNCHER=<package>` (`-StockLauncher`) to override, or `none` to leave it alone.

`tools/disable.sh` (`disable.ps1`) applies the same rule before it disables anything: if the list
contains the app that owns Home and no other app on the TV answers HOME, it skips that entry, says
why, and disables the rest of the list. The setup wizard, the settings apps, a vendor `FallbackHome`
and factory-test apps (Xiaomi's `com.duokan.factorytest`) answer HOME too and don't count. So a list applied before the launcher handover cannot leave
the TV with nothing to start. Run the same list again once `launcher/build-and-install.sh` has made
the new launcher Home and the entry is applied; `FORCE_HOME=1` (`$env:FORCE_HOME`) disables it anyway.

</details>

## Develop

`launcher/check.sh` is the gate before every push: launcher tests, lint, release build, the APK size
gate, then the Python tests. Terms are defined in [GLOSSARY.md](GLOSSARY.md), decisions are in
[docs/adr/](docs/adr/), and the rules for agents and people are in [AGENTS.md](AGENTS.md) and
[CONTRIBUTING.md](CONTRIBUTING.md).

## Licence and origin

MHC TV-Home is free software under the [GNU Affero General Public License](LICENSE), version 3 or any
later version (AGPL-3.0-or-later). [NOTICE](NOTICE) adds one term under section 7(b): the author
attribution stays in the About section of Launcher settings and in that file.

It started from [Clean Your TV](https://github.com/Gathin23/cleanyourtv) by Gathin, which is licensed
under the MIT License. Its text and copyright line are kept unchanged in [NOTICE](NOTICE).

## Security and conduct

Report vulnerabilities privately, as [SECURITY.md](SECURITY.md) describes. This project follows the
[code of conduct](CODE_OF_CONDUCT.md).
