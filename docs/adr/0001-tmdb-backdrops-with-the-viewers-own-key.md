# TMDB backdrops, with the viewer's own key

Online artwork was keyless (TVmaze, Steam). TVmaze lacks most German public-broadcaster content and every film: on 14 real titles it gave a backdrop for 7, TMDB for 10. We added TMDB as a second source behind TVmaze, used only when the theme carries the viewer's `tmdb_api_key`; without it no request ever goes to TMDB. A TMDB result counts only when its name in the TV's language equals the title searched for (and, for a film, its year is within one), never as the first search result on trust: TMDB's first answer for "Mayday" was an older documentary series. The original name does not count either, since an older show can share it.

Consequences:
- The key lives in the theme beside `omdb_api_key`, never in the repo; the focused title is sent to TMDB, so the Settings hint says so and carries TMDB's attribution notice.
- Without a key, three things still differ from before, on purpose: TVmaze is asked for a cleaned title as well (without "Folge 1 |", "(S01/E01)" and so on, and the part before and after a " - ", " · " or ": "; each part at least 6 letters, because "Natur" alone finds the wrong show), a picture fetched online may be stretched 1.5 times at 1080p instead of 1.25, and every cached answer was asked for again once because the cache key now holds kind, year and the sources asked.
- A recommended film or title of unknown kind is not sent to TVmaze (it knows series only): without a key it is not looked up at all and nothing is remembered.
- A TVmaze picture narrower than 1280 px only stands in when TMDB has nothing better; when TMDB cannot be reached the lookup is not remembered and asked again later.

## Addendum: the key may come from the app

The viewer can now also enter the TMDB key, and the OMDb key, in Launcher-Einstellungen > Darstellung (the TV's on-screen keyboard, or a paste from the Android TV remote app). A key entered there wins over the same key in the theme; the theme's key still works when none was entered. The key is kept in the app's own settings file, shown masked (last four characters), and is never written to the settings backup, nor accepted from one. Each source (Online-Bilder, Senderlogos, Bewertungen) has its own switch on that page, beside the other Darstellung rows; a source that is off is asked nothing, with or without a key. Senderlogos no longer depend on the Online-Bilder switch (both are on by default, so no TV changes).

Superseded in part: the Games feature is removed, and with it the Steam source and the Sunshine/GameStream host (`GameStreamClient`). `Artwork` now asks TVmaze, and TMDB with the viewer's key; it never contacts Steam.
