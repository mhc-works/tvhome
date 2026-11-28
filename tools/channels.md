# tools/channels.py

Keep the Live TV channel list of the PEAQ "AI PONT DE" in the order of your favourites. Live TV has no
list import on this firmware and its settings are closed without root, so the script presses the remote's
keys over ADB and reads each screen back with `uiautomator dump`.

```bash
tools/venv/bin/python tools/channels.py --tv peaq check
```

The favourites are the key `channels` in `tvs/<name>/config.json` (see `tvs/README.md`): a list of names, spelled
as the TV shows them. Your order stays on your computer. `examples/peaq-ai-pont-de/channels.txt` is a template
file with a few example lines; put its path after the command (`check <file>`) to use a file instead of the key.

| Command | What it does | Time |
|---|---|---|
| `check` | Reads the channel list the TV shows and prints each place where it leaves the favourites. Changes no list. | 1 minute |
| `sort` | Moves the favourites to numbers 1..n of "Alle Sender", through Kanalverwaltung → Sender verschieben. | 2 to 3 hours after a new scan |
| `favourites` | Adds channels 1..n of "Alle Sender" to Favoriten1, in order. | 10 minutes |

| Exit status | Meaning |
|---|---|
| 0 | Done, or `check` printed `identical` |
| 1 | `check` found a difference |
| 2 | Stopped or could not start: a wrong argument, favourites that cannot be read (no `channels` in the file, or an unreadable template file), no connection, or the TV showed something unexpected. The message says what. After a stop mid-run the TV may still show a menu: close it with Back. |
| 3 | Live TV is not in front |

## Before any command

- Nobody is watching: every command presses keys in Live TV, and `check` and `favourites` tune channel 1. The script cannot see whether someone watches; it only refuses when Live TV is not in front.
- Live TV shows the picture, with no menu open.
- Do not use the remote while a command runs.
- When the work is done, switch ADB off again and check with `tools/adb-closed.py`.

## The favourites

One channel name per entry of `channels`, spelled exactly as the TV shows it (in a template file: one per line,
`#` starts a comment). Entry n becomes
channel number n and favourite n. To add, drop or move a channel, edit `channels` in your file, then follow
"After a change to the favourites".

## Check

`check` opens the channel list (OK in the picture), reads it and closes it. `identical` means: the list
in front is Favoriten1, and its entries are the template's channels in order, with the channel numbers
1..n, so "Alle Sender" starts in the same order. Another list in front is reported as a difference.

## When the list in front is "Alle Sender" with other channel numbers

The TV keeps two channel lists, one per Kanalinstallationsmodus, each with its own favourites. When
`check` reports "Alle Sender" and numbers that follow neither the template nor the alphabet (VOX on 6,
RTL2 on 8), the mode is back on "Bevorzugter Satellit". Menu → Sender → Satellit →
Kanalinstallationsmodus → "Allgemeiner Satellit" brings the sorted list and Favoriten1 back at once,
with no scan. Seen on 2026-11-22 right after a station was opened from the launcher's Recent TV row.

## After a factory reset or a new scan

1. On the TV, in Live TV: Menu → Sender → Satellit. Set Kanalinstallationsmodus to "Allgemeiner
   Satellit" and Satellitenauswahl to Astra 19.2E, then scan with Suchmodus "vollständig". Under Menu →
   Sender, keep "Automatische Kanalaktualisierung" and "Meldung zur Kanalaktualisierung" off.
2. `channels.py --tv <name> sort`. It first reads the whole list (about six minutes), then moves one
   channel at a time and checks the screen after each move.
3. When it stops with `channels [...] carry this name`: several channels share the name. Type each number
   on the remote, read the frequency in the banner that appears, compare with the comment in the
   template, then start again with `--pick 'NAME=N'` (N counts the listed numbers from 1). A channel
   already in place is skipped, so starting again is cheap.
4. In the channel list, press yellow and choose "Alle Sender".
5. `channels.py --tv <name> favourites`. Favoriten1 must be empty: the key it presses toggles, so a
   channel already in Favoriten1 would be taken out.
6. In the channel list, press yellow and choose Favoriten → Favoriten1.
7. `channels.py --tv <name> check`. Neither `sort` nor `favourites` reads the result back; this does.

## After a change to the favourites

Run `sort`, then empty Favoriten1 on the TV by hand (blue button on each entry), then steps 4 to 7 above.
Favoriten1 keeps the order in which channels were added, so it cannot be re-ordered in place.

## Limits

- Tried on one TV: PEAQ AI PONT DE, Android 14, build UKNV.260504.001, Live TV in German. The script
  finds its way by this firmware's menu order and German titles.
- `check` ran on the TV, before the review added its test that no menu is open. `sort` and
  `favourites` are the key sequences that sorted this TV on 2026-11-22, rewritten as one script with
  more read-backs; the rewritten two have not run on the TV yet. Expect a stop at a read-back on the
  first real run, and fix the script there.
- `check` reads the favourites' length plus ten rows, so a longer "Alle Sender" is not read to its end.
- `favourites` does not read Favoriten1 first or afterwards; `check` does.
- The script cannot switch the list type, start a scan or empty Favoriten1.
