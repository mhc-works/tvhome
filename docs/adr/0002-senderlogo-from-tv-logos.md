# Senderlogo from tv-logo/tv-logos, on by default

A live station has no Backdrop, so its card showed only a colour gradient in the Hero. We now fetch the station's **Senderlogo** (GLOSSARY.md) from the `tv-logo/tv-logos` repository, German folder, files named `<name>-de.png`, over `raw.githubusercontent.com`. This is a new host: `Artwork` (the existing lookup path and disk cache) is the only class that asks, a station tile asks only when it takes focus, in Recent TV and in the channel overview, never in the background, never for Inputs. The tiles themselves are cache-only: a tile shows a logo only when it is already on disk (`Artwork.cachedLogoForStation`, read off the main thread by `TvLogos`) and never triggers a request; when the focused station's logo arrives, its tiles update. The Hero does not show the Senderlogo. Nothing from the source is committed; the pictures are only displayed and cached on the viewer's own TVs. The source states no licence and the logos are trademarks of the stations.

Decisions:
- The station name is matched by a pure function (`SenderLogo.candidates`): lower case, umlauts folded, quality marks (`HD`, `UHD`, `FHD`, `4K`, `SD`, a trailing `+` except "RTL+", trailing brackets) dropped, a trailing regional word tried second ("WDR Köln" asks `wdr-koln`, then `wdr`), `-alt` and `-hz` variants never picked. A small alias table covers names whose file differs; it grows only when a real miss shows up.
- Hits are kept 90 days, misses 7 (`ArtworkIndex.hitTtl` for `logo2:` keys, tested; the digit is the matching version, raised when the name rules change so misses found with older rules lapse). A miss is every candidate answering 404 or 403. Any other failure (no network, timeout, HTTP 429 or 5xx) throws in `Artwork.download`, and `fetch` then returns without writing the index, so it is asked again at the next focus.
- Shown centred on a half-transparent light plaque on the station's tile (the name stays, the TV icon makes way), decoded at the plaque's size with transparency; no colour is taken from the logo.
  Note 2026-11-08: the owner dropped the plaque; the logo now sits straight on the dark graphite card, in the same box.
- The switch `senderlogo` is on by default (`config.xml`) and can be turned off in config, a theme or Settings. Note 2026-11-27: the Play Store spec planned to turn it off by default; the owner decided it stays on. The hint at the switch names the host and what is sent, and the privacy policy (`PRIVACY.md`) must list the host before a release. It has its own switch and does not need `online_artwork`.
- The Settings hint names `raw.githubusercontent.com` and says the focused station's name is sent.

Open items:
- The alias table and the regional-word list come from the source's folder listing, not yet from the TV's channel list.
- The new strings exist in English only; the English fallback in the other locales is deliberate.

Not done: the TMDB networks fallback the issue mentions. TMDB v3 has no search for networks, so it would need a hand-kept table of network ids; it waits for an observed miss that needs it.
