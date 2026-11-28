#!/usr/bin/env python3
"""Guided first setup of a TV: from nothing to the first ADB connection and tvs/<name>/config.json.

Usage: tools/venv/bin/python tools/setup-tv.py     (the venv: README, "Install")

It asks for a name, explains how to switch on developer options and ADB debugging on an Android TV or
Google TV, takes the TV's address, waits for the "Allow USB debugging?" prompt on the TV, checks the
connection with tools/tv.py and writes tvs/<name>/config.json from tvs/template.json. It names the model,
Android version and build, so you know which device profile applies.

Started again with a name that already has a file, it changes nothing and says so. It never prints the
address, the ADB key or the serial number, and it makes no change on the TV.
"""
import ipaddress
import json
import os
import re
import socket
import subprocess
import sys

TOOLS = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, TOOLS)   # -I leaves the script's folder off the path
import tvtarget  # noqa: E402  the one name rule and the one tvs/ folder

REACH_TIMEOUT_S = 5
PROBE_TIMEOUT_S = 150   # tv.py waits up to 120 s for the answer to the prompt on the TV
PORT = 5555
SHOWN = (("Model", "ro.product.model"), ("Android", "ro.build.version.release"), ("Build", "ro.build.display.id"))

STEPS = """\
Switch on ADB debugging on the TV (Android TV / Google TV):
  1. Settings > System > About > Android TV OS build (on some sets: Build). Press OK on it 7 times
     until it says you are a developer.
  2. Back to Settings > System > Developer options. Turn on USB debugging. If a Network debugging or
     Wireless debugging switch is listed, turn that on too.
  3. Settings > Network & Internet > your network: the TV's IP address is shown there. The TV and this
     computer must be on the same network.
"""

NO_ANSWER = ("Nothing answered at that address. On the TV, open Settings > Network & Internet > your network and "
             "compare the IP address shown there with what you typed. Check that the TV is on and on the same "
             "network as this computer. Some TVs also stay silent while ADB is off: check that USB debugging is on "
             "under Settings > System > Developer options. Then run this again.")
REFUSED = ("The TV is there but ADB is switched off. On the TV, open Settings > System > Developer options and "
           "turn on USB debugging (and Network debugging or Wireless debugging if listed), then run this again.")
NOT_CONFIRMED = ("The TV did not confirm the connection. Watch the TV screen for \"Allow USB debugging?\", tick "
                 "Always allow and choose Allow. If you chose Don't allow before, open Settings > System > "
                 "Developer options > Revoke USB debugging authorizations, then run this again. If it still "
                 "fails, `TV_HOST=<the address> tools/venv/bin/python tools/tv.py --probe` shows the error itself.")


NO_VENV = ("adb_shell is missing: python3 -m venv tools/venv && tools/venv/bin/pip install -r "
           "tools/requirements.txt, then start this with tools/venv/bin/python")


class NotConfirmed(Exception):
    """The port is open but the TV did not accept this computer."""


def reach(host, port):
    """Open and close a TCP connection. Raises ConnectionRefusedError (port closed) or another OSError (no answer)."""
    socket.create_connection((host, port), timeout=REACH_TIMEOUT_S).close()


def probe(host):
    """The getprop lines of tv.py --probe as a dict. Raises NotConfirmed when it fails.
    The address goes by environment, not by argument, so no process list shows it."""
    try:
        done = subprocess.run([sys.executable, "-I", os.path.join(TOOLS, "tv.py"), "--probe"],
                              env=dict(os.environ, TV_HOST=host), capture_output=True, text=True,
                              timeout=PROBE_TIMEOUT_S)
    except subprocess.TimeoutExpired:
        raise NotConfirmed from None
    if done.returncode != 0:
        raise NotConfirmed
    return dict(line.split(" = ", 1) for line in done.stdout.splitlines() if " = " in line)


def split_address(text):
    """(host, port) from an IPv4 address with an optional :port, or None.  shortcut: IPv4 only, add IPv6 when a TV needs it."""
    host, _, port = text.strip().partition(":")
    try:
        ipaddress.IPv4Address(host)
        number = int(port) if port else PORT
    except ValueError:
        return None
    return (host, number) if 1 <= number <= 65535 else None


def run(ask, say, reach, probe, tvs_dir):
    """The whole dialogue. Returns the exit code: 0 done, 1 the connection failed, 2 an answer was not usable."""
    try:
        with open(os.path.join(tvs_dir, "template.json"), encoding="utf-8") as f:
            profile = json.load(f)
    except (OSError, ValueError):
        say("tvs/template.json is missing or not valid JSON; restore it with: git checkout tvs/template.json")
        return 2
    name = ask("Name for this TV (letters, digits, - and _), e.g. living-room: ").strip()
    if not tvtarget.NAME.fullmatch(name):
        say("That is not a usable name: use letters, digits, - and _, starting with a letter or digit.")
        return 2
    config = os.path.join(tvs_dir, name, "config.json")
    if os.path.exists(config):
        say(f"tvs/{name}/config.json exists already, so nothing was changed. Use TV={name} with any tool.")
        return 0
    say(STEPS)
    ask("Press Enter when USB debugging is on. ")
    target = split_address(ask("The TV's IP address: "))
    if target is None:
        say("That is not an IPv4 address such as 192.168.1.50 (optionally with :port). Run this again.")
        return 2
    host, port = target
    try:
        reach(host, port)
    except ConnectionRefusedError:
        say(REFUSED)
        return 1
    except OSError:
        say(NO_ANSWER)
        return 1
    say("Now look at the TV: it asks \"Allow USB debugging?\". Tick Always allow and choose Allow. Waiting...")
    try:
        props = probe(host if port == PORT else f"{host}:{port}")
    except NotConfirmed:
        say(NOT_CONFIRMED)
        return 1
    for label, key in SHOWN:
        say(f"{label}: {props.get(key, 'unknown')}")
    profile["tv_host"] = host if port == PORT else f"{host}:{port}"
    os.makedirs(os.path.dirname(config), exist_ok=True)
    text = json.dumps(profile, indent=2, ensure_ascii=False) + "\n"
    try:
        with open(config, "x", encoding="utf-8") as f:   # "x": never overwrite
            f.write(text)
    except FileExistsError:   # it appeared while the TV was asked
        say(f"tvs/{name}/config.json exists already, so nothing was changed. Use TV={name} with any tool.")
        return 0
    say(f"Connected. Wrote tvs/{name}/config.json; use TV={name} with any tool. "
        "Fill in its other keys: tvs/README.md. Turn ADB debugging off when you are done (tools/adb-closed.py checks).")
    return 0


if __name__ == "__main__":
    import importlib.util
    if importlib.util.find_spec("adb_shell") is None:   # say so before the first question, not after the last
        sys.exit(NO_VENV)
    try:
        sys.exit(run(input, print, reach, probe, tvtarget.TVS_DIR))
    except (EOFError, KeyboardInterrupt):
        sys.exit("stopped; nothing was changed on the TV")
