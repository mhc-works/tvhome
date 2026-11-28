# The profile names the one channel list the launcher offers

On the PEAQ (Android 14, build UKNV.260504.001) the MediaTek Live TV app keeps two satellite channel lists, one per "Kanalinstallationsmodus", each with its own channel numbers and favourites. Android's TV provider holds the rows of both. Opening a station of the list not in use from the launcher made Live TV switch lists: the viewer's sorted list and favourites seemed gone until the mode was set back by hand.

What was found:
- In the Live TV app's code, the handler for `ACTION_VIEW` on a channel URI compares the row's `internal_provider_flag1` with the list in use and, when they differ, sets the tuner mode to the row's list (`tuneChannelByTIFChannelInfoForAssistant` → `setTunerModeFromSvlId`).
- The launcher can read `internal_provider_flag1`. On this TV 1075 rows carry `3` ("Allgemeiner Satellit") and 545 carry `4` ("Bevorzugter Satellit"), all browsable; 282 station names are in both.
- The launcher cannot read which list is in use: the value lives in the vendor's configuration (`g_bs__bs_svl_id`), not in Android's settings. No column of the provider was found that names it; the table was read in one mode only.

Decisions:
- The key `live_tv_channel_list` names the list by its `internal_provider_flag1`. With it set, the TV tab, Recent TV and the banner match (ADR 0006) see only that list's stations, and a card is opened only when its row belongs to that list. Empty, the default, changes nothing. The PEAQ profile sets `3`.
- Only with the key set: a Recent TV entry on a row of another list moves to the only station of the same name in the named list; with no such station, or several, it is dropped. Channel numbers differ between the lists, so the name alone decides.
- The list is named, not detected. When someone sets the other mode by hand, the next station opened from the launcher brings the named list back. For this household that is the wanted list; a household that changes lists on purpose leaves the key empty.

Rejected:
- Learning the list in use from the Live TV banner: needs the accessibility helper, knows nothing before the first banner, and guesses for the 282 names both lists share.
- Opening by channel number (`channel_num` in the URI), which the vendor's code tunes without touching the mode: with the other list in use it opens a different station, and it was not tried on the TV.
