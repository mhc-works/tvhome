#!/usr/bin/env python3
"""Keep the Live TV channel list of the PEAQ in the order of your favourites.

    channels.py --tv <name> check        read the channel list the TV shows and compare it with the favourites
    channels.py --tv <name> sort [--pick NAME=N ...]
                                         move the favourites to the top of "Alle Sender", in order
    channels.py --tv <name> favourites   add channels 1..n of "Alle Sender" to Favoriten1, in order

The favourites are the key `channels` in tvs/<name>/config.json (tvs/README.md): one name per entry, spelled as
the TV shows it. A template file can stand in for it: put its path after the command (one name per line, `#`
starts a comment; examples/peaq-ai-pont-de/channels.txt shows the form), and set TV_HOST or TV as for
tools/tv.py. Live TV must show the picture with no menu open, and nobody may be
watching: every command presses keys in Live TV, and `check` and `favourites` tune channel 1. Read
tools/channels.md before `sort` or `favourites`.

Exit status: 0 done or identical, 1 `check` found a difference, 2 stopped or could not start (the
message says why; the TV may still show a menu), 3 Live TV is not in front.
"""
import html
import json
import os
import re
import sys
import time

LIVE_TV = "com.mediatek.wwtv.tvcenter"
# Android key codes: digit 0 is 7, D-pad down 20, OK 23, Back 4.
DOWN, OK, BACK = 20, 23, 4
DUMP = "uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; cat /data/local/tmp/ui.xml; rm -f /data/local/tmp/ui.xml"
NODE = re.compile(r"<node [^>]*>")


class Stop(Exception):
    """The TV shows something this script did not expect; nothing more is pressed."""


def read_template(text):
    """The channel names of a template, in order."""
    names = [line.strip() for line in text.splitlines()]
    names = [name for name in names if name and not name.startswith("#")]
    twice = sorted({name for name in names if names.count(name) > 1})
    if twice:
        raise Stop(f"the template lists a channel twice: {', '.join(twice)}")
    return names


def names_of_tv(name):
    """The `channels` of the TV named `name` (tvs/<name>/config.json), checked like a template file."""
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import tvtarget
    if not tvtarget.NAME.fullmatch(name):
        raise Stop(f"not a TV name: {name!r}")
    try:
        with open(os.path.join(tvtarget.TVS_DIR, name, "config.json"), encoding="utf-8-sig") as f:
            names = json.load(f).get("channels")
    except (OSError, ValueError, AttributeError) as e:   # exit 1 means "check found a difference", so no traceback
        raise Stop(f"cannot read the channels of tvs/{name}/config.json: {e}")
    if not isinstance(names, list) or not names or not all(isinstance(n, str) and n.strip() for n in names):
        raise Stop(f"tvs/{name}/config.json has no `channels`: a list of channel names, spelled as the TV shows them")
    return read_template("\n".join(n.strip() for n in names))


def nodes(xml):
    """(resource id without the package, text, raw node) for each node of a uiautomator dump."""
    for match in NODE.finditer(xml):
        node = match.group(0)
        ident = re.search(r'resource-id="([^"]*)"', node)
        text = re.search(r' text="([^"]*)"', node)
        yield (ident.group(1).split("/")[-1] if ident else "",
               html.unescape(text.group(1)) if text else "", node)


def rows(xml, number_id, name_id):
    """[number, name, selected] for each channel row on the screen."""
    out = []
    for ident, text, node in nodes(xml):
        if ident == number_id and text.isdigit():
            out.append([int(text), None, False])
        elif ident == name_id and out:
            out[-1][1] = text
            out[-1][2] = 'selected="true"' in node
    return out


def text_of(xml, wanted):
    return next((text for ident, text, _ in nodes(xml) if ident == wanted), None)


def focused_text(xml):
    """The first text at or after the focused node: the card or menu entry the cursor is on."""
    after = False
    for _, text, node in nodes(xml):
        after = after or 'focused="true"' in node
        if after and text:
            return text
    return None


# Ids Live TV shows only with a menu, a settings page or the channel list open.
NOT_THE_PICTURE = {"decor_title", "action_card_label", "nav_channel_list_title", "channel_info_no"}


def require_picture(tv):
    if any(ident in NOT_THE_PICTURE for ident, _, _ in nodes(tv.dump())):
        raise Stop("Live TV shows a menu or a list; close it with Back and start again")


def compare(template, shown):
    """The lines `check` prints: where the TV's list (number, name pairs) leaves the template."""
    out = []
    names = [name for _, name in shown]
    for position, name in enumerate(template, 1):
        have = shown[position - 1] if position <= len(shown) else None
        if have and list(have) == [position, name]:
            continue
        if name not in names:
            out.append(f"{position} {name}: missing")
        else:
            number = shown[names.index(name)][0]
            # The first entry of that name; the template has no name twice.
            out.append(f"{position} {name}: is entry {names.index(name) + 1} with channel number {number}")
    out += [f"not in the template: {name}" for name in names if name not in template]
    # A template channel that shows up a second time, after the template's last line.
    out += [f"entry {entry}: {name} is in the list a second time"
            for entry, name in enumerate(names[len(template):], len(template) + 1) if name in template]
    return out


def candidates(model, name, position):
    """The channel numbers at or after `position` that carry `name`."""
    return [i + 1 for i in range(position - 1, len(model)) if model[i] == name]


def parse_picks(args):
    picks = {}
    while args[:1] == ["--pick"] and len(args) > 1 and "=" in args[1]:
        name, _, nth = args[1].rpartition("=")
        if not nth.isdigit() or int(nth) < 1:
            raise Stop(f"--pick wants NAME=N with N from 1, got {args[1]!r}")
        picks[name] = int(nth)
        args = args[2:]
    if args:
        raise Stop(f"unknown argument: {args[0]!r}")
    return picks


class Tv:
    def __init__(self, dev=None):
        if dev:  # a test's fake TV
            self.dev = dev
            return
        # Imported here so the module can be imported (tests, --help) without adb_shell installed.
        # tv.py exits at import when TV_HOST is missing; that and a failed connection stop with 2,
        # because 1 means "check found a difference".
        sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
        try:
            import tv
            self.dev = tv.connect()
            front = tv.front_package(self.dev.shell(
                "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'"))
        except ImportError as e:
            raise Stop(f"cannot load tools/tv.py ({e}); run: python3 -m venv tools/venv && "
                       "tools/venv/bin/pip install -r tools/requirements.txt")
        except SystemExit as e:
            raise Stop(str(e.code))
        except Exception as e:
            raise Stop(f"cannot reach the TV: {e} (tools/tv.py --probe)")
        if front != LIVE_TV:
            sys.stderr.write(f"not running: {front or 'unknown'} is in front, not Live TV\n")
            sys.exit(3)

    def keys(self, *steps):
        """Press keys; a number in between is a pause in seconds."""
        command = "".join(f"sleep {s}; " if isinstance(s, float) else f"input keyevent {s}; sleep 0.5; "
                          for s in steps)
        self.dev.shell(command, read_timeout_s=120.0)

    def dump(self):
        # The dump fails while the screen is still moving, so ask a few times.
        for _ in range(8):
            xml = self.dev.shell(DUMP, read_timeout_s=60.0) or ""
            if "<node" in xml:
                return xml
            time.sleep(2)
        raise Stop("the TV returned no screen content")


# --- the channel list in the picture (OK) -------------------------------------------------------

def list_rows(xml):
    return rows(xml, "nav_channel_list_item_NumberTV", "nav_channel_list_item_NameTV")


def open_list(tv):
    require_picture(tv)
    # Tune channel 1 first (digit 1, Enter): the list opens on the page of the channel being watched.
    tv.keys(8, 66, 4.0, "DPAD_CENTER", 1.0)
    xml = tv.dump()
    title = text_of(xml, "nav_channel_list_title")
    if not title:
        raise Stop("the channel list did not open: Live TV must show the picture with no menu open")
    return title.split(" - ")[-1], xml


def check(tv, template):
    kind, xml = open_list(tv)
    shown, seen = [], set()
    try:
        # Ten presses down turn the page, and the last page wraps to the first. Stop a little after
        # the template's length: "Alle Sender" has a thousand rows.
        while len(shown) < len(template) + 10:
            new = [row for row in list_rows(xml) if row[0] not in seen]
            if not new:
                break
            for number, name, _ in new:
                seen.add(number)
                shown.append((number, name))
            tv.keys(*[DOWN] * 10, 0.7)
            xml = tv.dump()
    finally:
        tv.keys(BACK)
    if kind != "Favoriten1":
        shown = shown[:len(template)]
    lines = compare(template, shown)
    if kind != "Favoriten1":
        lines.insert(0, f"the list in front is \"{kind}\", not Favoriten1")
    print("\n".join(lines) if lines else f"identical: {len(template)} channels, list Favoriten1")
    return 1 if lines else 0


def favourites(tv, template):
    # shortcut: Favoriten1 is not read first, so a channel already in it is toggled out; read it
    # through the type picker once the picker's key sequence is tried on the TV.
    kind, xml = open_list(tv)
    if kind != "Alle Sender":
        tv.keys(BACK)
        raise Stop(f"the list in front is \"{kind}\"; choose \"Alle Sender\" with the yellow button first")
    for position, name in enumerate(template, 1):
        selected = [row[:2] for row in list_rows(xml) if row[2]]
        if selected != [[position, name]]:
            raise Stop(f"wanted the cursor on {position} {name}, the TV shows {selected}; "
                       "nothing was added from here on. Is the list sorted, and the TV on channel 1?")
        # Blue opens "Favoritenliste auswählen" with the cursor on Favoriten1; OK toggles the channel,
        # Back closes it.
        tv.keys("PROG_BLUE", 0.5)
        if focused_text(tv.dump()) != "Favoriten1":
            tv.keys(BACK)
            raise Stop(f"{position} {name}: the cursor of \"Favoritenliste auswählen\" is not on "
                       "Favoriten1; nothing was added from here on")
        tv.keys(OK, 0.5, BACK, 0.5, DOWN, 0.5)
        print(position, name, flush=True)
        xml = tv.dump()
    tv.keys(BACK)
    return 0


# --- the dialog "Sender verschieben" ------------------------------------------------------------

def move_rows(xml):
    return rows(xml, "channel_info_no", "channel_info_name")


def ticked(xml):
    """The channel numbers on the screen whose box is ticked."""
    out, number = [], None
    for ident, text, node in nodes(xml):
        if ident == "channel_info_no" and text.isdigit():
            number = int(text)
        elif ident == "channel_info_check" and 'checked="true"' in node:
            out.append(number)
    return out


def goto(number):
    """Yellow ("Zum Kanal") opens a number field; type, go down to its OK button, press it."""
    return ["PROG_YELLOW", 0.3, *[7 + int(c) for c in str(number)], DOWN, OK, 0.5]


def open_move_dialog(tv):
    # shortcut: the way through the menu is this firmware's order of cards and entries, not read from
    # the screen; read the titles when a second TV or firmware needs this.
    # MENU opens on the row "TV-Optionen"; "Kanäle" is above it, "Kanalverwaltung" its fifth card and
    # "Sender verschieben" the third entry there.
    require_picture(tv)
    for presses, wanted in ((["MENU", 1.0, "DPAD_UP", *["DPAD_RIGHT"] * 4], "Kanalverwaltung"),
                            ([OK, 1.0, DOWN, DOWN], "Sender verschieben")):
        tv.keys(*presses, 1.0)
        found = focused_text(tv.dump())
        if found != wanted:
            raise Stop(f"wanted the cursor on \"{wanted}\", it is on {found!r}; the last OK was not pressed. "
                       "Close the menus on the TV and start again")
    tv.keys(OK, 2.0)
    if not move_rows(tv.dump()):
        raise Stop("\"Sender verschieben\" did not open; close the menus on the TV and start again")


def read_all(tv):
    """Every channel name of the open dialog, in order. About six minutes for a thousand channels."""
    tv.keys(*goto(1), 1.0)
    found, last = {}, 0
    for _ in range(300):
        xml = tv.dump()
        page = move_rows(xml)
        if ticked(xml):
            # Blue moves every ticked channel, also one left ticked on a page not on the screen.
            raise Stop(f"channels {ticked(xml)} are ticked; untick them on the TV, then start again")
        for number, name, _ in page:
            found[number] = name
        if page and page[-1][0] <= last:
            break
        if page:
            last = page[-1][0]
            tv.keys("PROG_GREEN", 0.5)
    if not found:
        raise Stop("\"Sender verschieben\" shows no channels")
    model = [found.get(n) for n in range(1, max(found) + 1)]
    if None in model:
        raise Stop(f"could not read channel {model.index(None) + 1}")
    return model


def resync(model, page, what):
    """Take a page as the truth when it holds the channels the model expects there, in another order."""
    if not page:
        raise Stop(f"{what}: the TV shows no channels")
    low, high = page[0][0] - 1, page[-1][0]
    names = [row[1] for row in page]
    if sorted(model[low:high]) != sorted(names):
        raise Stop(f"{what}: the TV shows {[row[:2] for row in page]}")
    model[low:high] = names


def sort(tv, template, picks):
    open_move_dialog(tv)
    print("reading the whole list ...", flush=True)
    model = read_all(tv)
    if len(model) < len(template):
        raise Stop(f"the TV has {len(model)} channels, the template {len(template)}")
    for position, name in enumerate(template, 1):
        for _ in range(3):
            if model[position - 1] == name:
                break
            found = candidates(model, name, position)
            if not found:
                raise Stop(f"{name}: not in the TV's list from channel {position} on")
            if len(found) > 1 and name not in picks:
                raise Stop(f"{name}: channels {found} carry this name. Find the wanted one "
                           f"(tools/channels.md) and pass --pick '{name}=N', N counting from 1")
            if picks.get(name, 1) > len(found):
                raise Stop(f"{name}: --pick {picks[name]}, but only channels {found} carry this name")
            source = found[picks.get(name, 1) - 1]
            tv.keys(*goto(source), 1.0)
            xml = tv.dump()
            cursor = [row[:2] for row in move_rows(xml) if row[2]]
            # A tick left by a run that stopped is fine on this channel only: Blue moves every ticked one.
            if cursor != [[source, name]] or ticked(xml) not in ([], [source]):
                raise Stop(f"wanted the cursor on {source} {name} and no other channel ticked, "
                           f"got cursor {cursor}, ticked {ticked(xml)}; untick on the TV, then start again")
            if not ticked(xml):
                tv.keys(OK, 0.5)
                if ticked(tv.dump()) != [source]:
                    raise Stop(f"{source} {name}: OK did not tick it")
            tv.keys(*goto(position), 1.0)
            xml = tv.dump()
            cursor = [row[0] for row in move_rows(xml) if row[2]]
            # The ticked channel is on this page only when it was close by.
            if cursor != [position] or ticked(xml) not in ([], [source]):
                raise Stop(f"before moving {name}: cursor on {cursor}, wanted {position}, "
                           f"ticked on this page {ticked(xml)}")
            # Blue ("Kanal verschieben") asks "Möchtest du fortfahren?"; "Weiter" is one down. The TV
            # then needs about ten seconds before the list answers again.
            tv.keys("PROG_BLUE", 1.0, DOWN, OK, 10.0, *goto(position), 1.0)
            page = move_rows(tv.dump())
            model.insert(position - 1, model.pop(source - 1))
            if dict(row[:2] for row in page).get(position) != name:
                # Now and then the channel lands one place off: take the screen and try again.
                resync(model, page, f"{position} {name} (was channel {source}) did not arrive")
                continue
            if [row[1] for row in page] != model[page[0][0] - 1:page[-1][0]]:
                resync(model, page, f"after moving {name} the list is not as expected")
            print(position, name, "<-", source, flush=True)
            break
        else:
            raise Stop(f"{position} {name}: not in place after three tries")
    tv.keys(BACK, BACK, BACK)
    return 0


def main(args):
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))   # -I leaves the script's folder off the path
    import tvtarget  # noqa: E402
    args = tvtarget.take_flag(args)
    if not args or args[0] in ("-h", "--help"):
        print((__doc__ or "").strip())
        return 0
    if args[0] not in ("check", "sort", "favourites"):
        sys.stderr.write("usage: channels.py [--tv <name>] check|sort|favourites [<template>] (--help for more)\n")
        return 2
    try:
        rest = args[1:]
        if rest and not rest[0].startswith("--"):   # a template file instead of the TV's `channels`
            try:
                with open(rest[0], encoding="utf-8") as f:
                    template = read_template(f.read())
            except (OSError, UnicodeDecodeError) as e:
                raise Stop(f"cannot read the template: {e}")
            rest = rest[1:]
        else:
            name = os.environ.get("TV")
            if not name:
                raise Stop("name the TV (--tv <name>) or give a template file: the favourites are its `channels`")
            template = names_of_tv(name)
        if rest and args[0] != "sort":
            raise Stop(f"unknown argument: {rest[0]!r}")
        picks = parse_picks(rest)
        tv = Tv()
    except Stop as e:
        sys.stderr.write(f"stopped: {e}\n")
        return 2
    try:
        if args[0] == "check":
            return check(tv, template)
        if args[0] == "favourites":
            return favourites(tv, template)
        return sort(tv, template, picks)
    except Exception as e:  # a lost ADB link raises adb_shell's own errors
        sys.stderr.write(f"stopped: {e}\nThe TV may still show a menu; close it with Back.\n")
        return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
