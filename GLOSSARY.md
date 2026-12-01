# Home screen

The private TV home screen: what it shows from the apps installed on the TV, and in which rows.

## Rows

**Reihenfolge** (Row order):
The order, top to bottom under the Hero, of all rows on the Home tab, including those switched off, which keep their place for when they come back. The viewer sets it in the Launcher-Einstellungen; until then it is the TV's default, the **Standardreihenfolge** (from `config.xml` or the theme), which the viewer can return to.
_Avoid_: Sortierung, Anordnung, Layout

**Weiterschauen** (Continue watching):
A title the viewer started in an app and has not finished, as that app reports it on the TV.
_Avoid_: Verlauf, history, recently watched

**Merkliste** (Watchlist):
The home screen's own list of titles the viewer wants to watch later, a row on the Home tab shown only while it has entries, newest first and without a limit. The viewer adds a title from an Empfehlung card and removes it again; it also leaves by itself once the same title appears in Weiterschauen. The Apps' own lists (such as Netflix's "Meine Liste") are never read. It is independent of Ausgeblendet in the other rows and is part of the settings backup.
_Avoid_: Favoriten, Watchlist (the Apps' own), Wunschliste, Später ansehen

**Gemerkt** (Remembered):
A title on the Merkliste: a title of one App with the link into it, or the App alone when it gives none. The same title in two Apps is two entries; two cards are the same title when they come from the same App with the same id, else the same title text.
_Avoid_: Favorit, Lesezeichen

**Nicht verfügbar** (Unavailable):
A gemerkt title whose App is no longer installed or no longer opens its link. The card stays in the Merkliste, dimmed and marked, and can only be removed. A title that has expired inside a working App is not recognised.
_Avoid_: tot, defekt, gelöscht

**Zuletzt verwendet** (Recent apps):
An installed app, ordered by when the viewer last opened it.
_Avoid_: Favoriten, recent

**Empfehlung** (Recommendation):
A title an installed app itself puts on the TV as a suggestion; the home screen only shows it and never chooses or ranks titles on its own. The Apps supply the pool; the home screen only turns the shown window and the order of the Apps once a day (from 4:00), without rating titles. The Apps take turns, and hiding one Empfehlung never moves another: the row only closes the gap and fills from the end.
_Avoid_: Vorschlag, personalised pick, Google recommendation

**Empfehlungskanal** (Recommendation channel):
An app's own named group of Empfehlungen, such as arte's "Highlights" or ARD's "Filmtipps".
_Avoid_: Kategorie, row

**Bewertung** (Score):
A published rating of a title from IMDb, Rotten Tomatoes or Metacritic, shown only when the title is matched without doubt.
_Avoid_: Rating, Sterne, Wertung

**Ausgeblendet** (Hidden):
A title, or every title of one App, that the viewer chose not to see in one row; it stays hidden in that row only and can always be brought back.
_Avoid_: gelöscht, blockiert, entfernt

## Sources

**App** (in this glossary):
An app installed on the TV that publishes Weiterschauen titles or Empfehlungen; Google's account-wide suggestions are not an App's and never appear.
_Avoid_: Anbieter, service

## Inputs

**Eingang** (Input):
A connection of the TV that a picture comes in through, such as HDMI 1 or AV. Home shows no Eingang as a card, neither on the TV tab nor in Recent TV; the viewer reaches every Eingang through the inputs menu behind the top bar, the quick settings or a remote button.
_Avoid_: Quelle, Source

## Devices

**Geräteprofil** (Device profile):
The settings one TV model needs that the home screen cannot find out by itself, such as its Live TV app or the buttons of its remote. It is a `config.json` with the keys a theme uses, shipped in the app (`assets/profiles/`) and picked by the TV's model name. It is the second of the four Schichten: `config.xml`, the Geräteprofil, a pushed theme, the viewer's own choices on the TV. What the app detects itself (such as a Live TV app when none is set) is no Schicht: the feature falls back to it only when the Schichten leave a value empty. (`tvs/<name>/config.json` on the computer is a theme-style file the tools push, not this.)
_Avoid_: Gerätekonfiguration, Vorlage, per-TV build

**Schicht** (Layer):
One of the four places a setting comes from, lowest first: `config.xml`, the Geräteprofil, a pushed theme, the viewer's own choices in the Launcher-Einstellungen. A higher Schicht wins; a Schicht without the key, or with a value that does not fit, lets the one below stand. In the code: `ConfigKeys.resolve`.
_Avoid_: Ebene, overlay

**Schlüssel** (Key):
One setting a Schicht can set, such as `columns` or `ratings`, with its type and bounds, the Schichten it is allowed in, and whether it is backed up and whether it sends online (Decline in the Online-Zustimmung turns those off). Every Schlüssel is one entry in `ConfigKeys`; read with `cfg.get(ConfigKeys.COLUMNS)`. Internet API keys and internal state are no Schlüssel.
_Avoid_: Option, Einstellungsname, setting string

## Setup

**Zugriffshinweis** (Access hint):
A note on Home that an access a switched-on function needs is missing, such as the Home choice, the key services, notification access, usage access or the channel list. It says what does not work without it, and a press leads to the TV's settings page for it, or says that this TV has none. The home screen checks on start and on return to Home, never in the background, and never changes the setting itself. "Nicht mehr fragen" holds for that access until it is granted; lost again, its hint comes back. Before the key services' page, a consent names what they read (the presses, and the Live TV banner when the profile turns it on); only "Agree" opens the page, "Decline" acts as "Nicht mehr fragen". In the code it is `Zugriffshinweis`, the consent `KeyConsent`.
_Avoid_: Warnung, Fehlermeldung, Onboarding

**Online-Zustimmung** (Online consent):
The note at the home screen's first start, before any Zugriffshinweis, that names per host what would leave the TV (the title of the card in focus, the name of the station in focus, and the TV's IP address) and asks "Agree" or "Decline". Until "Agree", the home screen opens no connection, whatever the switches, the theme or a profile say; card pictures already on the TV may still be shown, backdrops and Senderlogos not. "Decline" is kept and the note does not come back by itself; it comes back when the viewer turns on online pictures, Bewertungen or Senderlogos, or enters a key, in the Launcher-Einstellungen. In the code it is `OnlineConsent`.
_Avoid_: Cookie-Banner, Datenschutzhinweis, Opt-in

## Menus

**Schnelleinstellungen** (Quick settings):
The home screen's own panel of tiles for the TV's most used settings, such as Bild, Ton, WLAN and Eingänge, plus a tile for the Launcher-Einstellungen; Google TV's panel is the model for it, not its source.
_Avoid_: Dashboard, Kontrollzentrum, Google-Panel

**Launcher-Einstellungen** (Launcher settings):
The settings of the home screen itself, such as which rows and Apps it shows; distinct from the TV's settings.
_Avoid_: Einstellungen (alone), Home-Einstellungen

## Position

**Startposition** (Start position):
The first card of the top row shown on the Home tab, whichever row the Reihenfolge puts there. Pressing Home while the home screen is already in front returns to it, and so does waking the TV from standby.
_Avoid_: Anfang, Top

**Reihenanfang** (Row start):
The first card of the row, or of the grid line, the viewer has focused. Back moves focus there from any other card of that row; on the Reihenanfang itself it goes on to the previous screen, and on the Home tab it does nothing.
_Avoid_: Startposition (that is only the top row's first card), Anfang

**Merkposition** (Remembered position):
The tab, row and card the viewer had focused when they left the home screen for an app. Every way back to the home screen, the Home key included, returns to it, unless the home screen was in front when Home was pressed. A viewer who left from the top row with cards stays at the top: when a row above it has cards by now, they land on that row's first card.
_Avoid_: Letzte Position, Fokus-Stand

## Hero

**Hero**:
The large area at the top of the home screen that shows the focused card's title, app and Bewertung over its Backdrop.
_Avoid_: Header, banner

**Backdrop**:
The full-screen landscape picture behind the Hero. It comes from the card's own artwork when that is large enough, else from an online source; with neither, the Hero shows only a colour gradient.
_Avoid_: Wallpaper, thumbnail, cover

**Senderlogo** (Station logo):
The logo of a live TV station, shown centred straight on the dark card of a station, in the Recent TV row and the channel overview. The Hero does not show it.
_Avoid_: Backdrop (a Backdrop is a picture of a title), icon, Kanalbild

**Raumlicht** (Ambient light):
The soft light behind the Apps and TV tabs in the colours of the focused tile (its banner, icon or Senderlogo), as the Backdrop lights the Home. It fades towards the far corner and shows only a hint for a white or grey tile. In the code it is `Ambient`.
_Avoid_: Glow, Hintergrundfarbe, ambient (alone)

## Remote buttons

**Fest belegte Taste** (Built-in button):
A remote button that config.xml ships with an action, such as the App-Taste (Apps tab), the Netflix-, YouTube- and Prime-Video-Taste (their app) and the Einstellung-Taste. Fernbedienung lists it in its own section, it can be given another action, and "Zurücksetzen" brings the shipped one back; it is never removed. In code: shipped.
_Avoid_: fixed, built-in (in code), unlöschbar

**Aktion** (Button action):
What a remote button does when pressed: open an app, the inputs menu, one input, the quick settings, the TV's settings, the Launcher settings, or one of the system actions (back, home, recents, mute, sleep, screensaver). A button has exactly one; the viewer picks it from one list, the same for the App-Taste, the Einstellung-Taste and learned buttons.
_Avoid_: function, command

**Angelernte Taste** (Learned button):
A remote button the viewer added with "Taste hinzufügen", or changed away from config.xml. It can be removed, which gives back the button's own function, none for a button config.xml does not ship.
_Avoid_: custom, user key

**Letzte Apps** (Last apps):
A row of cards over whatever is on screen, one per app the viewer used last, the app in front first; the viewer picks one to switch to it. It is an Aktion, not a part of the home screen.
_Avoid_: Übersicht, Recents, Zuletzt verwendet (that is the home screen's row)

**Vorherige App** (Previous app):
An Aktion that switches straight to the app used just before the one in front, and from the home screen to the last one used; pressed again it switches back. The app is brought back as it was, not started anew.
_Avoid_: Alt-Tab, Zurück zur App

**Doppelklick** (Double press):
Two presses of the App-Taste in quick succession. It has its own Aktion beside the tap and the long press, and exists only on the App-Taste.
_Avoid_: Doppeltipp, double tap
