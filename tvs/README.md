# tvs/

One folder per TV, named as you like (letters, digits, `-`, `_`; a letter or digit first): `tvs/living-room/config.json`. The file holds
everything that belongs to that TV. Only this README and `template.json` are in git; everything else in `tvs/`
is ignored, because it holds your TV's address and your keys.

New to this? `tools/venv/bin/python tools/setup-tv.py` explains how to switch on ADB debugging, checks the
connection and creates the file for you. Or start from the template by hand:

```
mkdir tvs/living-room
cp tvs/template.json tvs/living-room/config.json
```

Then address the TV by name instead of by IP:

```
launcher/build-and-install.sh --tv living-room   # install a build on that TV
.claude/skills/tv-deploy/deploy.sh --tv living-room   # the same plus grants, the profile below (not with --no-profile) and a check
tools/theme.sh --tv living-room                # push the file to that TV
tools/theme.sh --tv living-room --reset        # take the profile off that TV again
tools/disable.sh --tv living-room examples/<tv>/debloat.txt   # restore.sh, check.py, privacy.py, channels.py,
                                               # bench.py, trace.py, adb-closed.py, relay.py, tv.py: the same switch
TV=living-room tools/tv.py --probe             # or the name in the environment
```

The PowerShell twins take `-TvName living-room`. Every tool takes the same name; none keeps its own address file.
`TV_HOST=192.168.1.50` still works. A `--tv <name>` on the command line wins over a `TV_HOST` left in the shell.
With `TV=<name>` and `TV_HOST` both in the environment and naming different TVs, the call stops and says so,
since a stale address would otherwise send it to the other TV.
A name that has no folder, a folder without `config.json` and a file without `tv_host` each stop with a message,
before any connection; no other TV's address is ever used.

## Keys

The file is a launcher profile (a theme `config.json`) with two extra keys that only the tools read. The
launcher ignores keys it does not know, so the whole file can be pushed. Every key of the profile is in the
[Keys table](../themes/README.md#keys).

| Key | Meaning |
|---|---|
| `tv_host` | Tools only. The TV's IP address, or `IP:port`. Required for addressing by name. |
| `channels` | Tools only. Your favourite channels, in order, as the TV's Live TV app names them. `tools/channels.py --tv <name> check` reads it; `examples/peaq-ai-pont-de/channels.txt` shows the form of a template file. |
| `tmdb_api_key` | Launcher. Your own TMDB key for artwork; empty keeps the lookups off. |
| `dock_apps` | Launcher. Package names of the dock row, in order. |
