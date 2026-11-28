#!/usr/bin/env python3
"""Which TV a tool talks to: the address in TV_HOST, or the TV named in TV (tvs/<name>/config.json, key tv_host).

Usage: TV=<name> tvtarget.py     print the address, or say why there is none (no connection is made)

Every tool takes the same switch, `--tv <name>` (take_flag below): it wins over a TV_HOST left in the shell.
When TV and TV_HOST in the environment are both set and disagree, the call stops. A name never falls back to
another TV's address: a missing folder, file or tv_host stops with a message.
"""
import json
import os
import re
import sys

TVS_DIR = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "tvs")
NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9_-]*")   # one folder name: no path, no ".."


def raw_host(environ):
    """host or host:port from TV_HOST, else from the file of the TV named in TV. Exits with a message otherwise."""
    name, given = environ.get("TV"), environ.get("TV_HOST")
    if given and name and host_of(name) != given:
        # Two TVs in one shell: a TV_HOST left over from the other one must not get the call meant for this one.
        sys.exit(f"TV={name} and TV_HOST name different TVs: unset the one you do not mean")
    if given:
        return given
    if not name:
        sys.exit("Set TV_HOST to your TV's IP address, e.g.  TV_HOST=192.168.1.50 tools/tv.py --probe\n"
                 "(find it under Settings → Network, or look for the TV in `arp -a`),\n"
                 "or set TV to the name of a TV in tvs/ (see tvs/README.md)")
    return host_of(name)


def host_of(name):
    """host or host:port of the TV `name`, from tvs/<name>/config.json. Exits with a message when there is none."""
    if not NAME.fullmatch(name):
        sys.exit(f"not a TV name: {name!r} (letters, digits, '-' and '_')")
    path = os.path.join(TVS_DIR, name, "config.json")
    try:
        with open(path, encoding="utf-8-sig") as f:
            host = json.load(f).get("tv_host")
    except FileNotFoundError:
        known = sorted(d for d in os.listdir(TVS_DIR) if os.path.isfile(os.path.join(TVS_DIR, d, "config.json"))) \
            if os.path.isdir(TVS_DIR) else []
        sys.exit(f"no TV named {name!r}: tvs/{name}/config.json is missing (known: {', '.join(known) or 'none'})")
    except OSError as e:
        sys.exit(f"cannot read tvs/{name}/config.json: {e.strerror}")
    except (ValueError, AttributeError):
        sys.exit(f"tvs/{name}/config.json is not a JSON object")
    if not isinstance(host, str) or not host.strip():
        sys.exit(f"tvs/{name}/config.json has no tv_host: add the TV's IP address under that key")
    return host.strip()


def take_flag(argv, environ=os.environ, anywhere=False):
    """Consume `--tv <name>` (only in first place unless `anywhere`) and return the rest of argv.

    The name wins: TV_HOST is replaced by that TV's address, so a stale one cannot send the call to another
    TV. Without the switch, a TV in the environment is turned into TV_HOST for tools that read that alone,
    and a TV_HOST beside it that names another TV stops the call.
    """
    # shortcut: with `anywhere`, an argument whose value is literally "--tv" is read as the switch; parse with
    # the tool's own argparse when a tool ever takes such a value.
    rest = list(argv)
    at = next((i for i, a in enumerate(rest) if a == "--tv"), None) if anywhere else (0 if rest[:1] == ["--tv"] else None)
    if at is not None:
        if at + 1 >= len(rest):
            sys.exit("--tv needs the name of a TV in tvs/ (see tvs/README.md)")
        environ["TV"] = rest[at + 1]
        environ["TV_HOST"] = host_of(rest[at + 1])
        del rest[at:at + 2]
    elif environ.get("TV"):   # also stops when a TV_HOST beside it names another TV
        environ["TV_HOST"] = raw_host(environ)
    return rest


if __name__ == "__main__":
    print(raw_host(os.environ))
