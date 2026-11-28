# The Merkliste row is on by default

The Merkliste row (`watchlist` in `home_rows`, `config.xml`) is on for every TV. This departs from "off means identical" (CODING_STANDARDS.md), because the row has nothing to show until the viewer chooses "Merken" on an Empfehlung card: it is hidden while the list is empty, so a TV that never uses it looks and costs the same as before. An off-by-default switch would mean the viewer finds "Merken" in the menu, uses it, and sees no row until they find the switch in Settings, Home.

Decisions:
- A TV that never gemerkt a title gets no `"watchlist"` key in `user_settings.json`: the file is only written when the first title is saved.
- With the row switched off in Settings, Home, the loader does not read the list and does not clean it up.
- The Apps' own lists are never read, and nothing new goes over the network.
