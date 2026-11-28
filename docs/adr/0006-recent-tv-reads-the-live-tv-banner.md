# Recent TV reads the Live TV app's channel banner

Recent TV (the row "Zuletzt gesehen") only knew stations and inputs opened from a card in the launcher. A station picked inside the Live TV app never reached it, so the row stayed empty for a viewer who zaps there. Android's own list of watched programmes needs `ACCESS_WATCHED_PROGRAMS`, which is `signature|privileged`; on the PEAQ (Android 14, build UKNV.260504.001) no setting and no media session names the current station either. The Live TV app does name it, in the banner it shows after every channel change.

With the key `live_tv_banner` set, `InputKeyService` now reads that banner. This is the first time a helper of the launcher looks into another app's window; until now both helpers were keys only.

Decisions:
- Off by default. `live_tv_banner` is empty in `config.xml`; a theme or profile sets it to the banner's two view ids, `number_id,name_id`. Unset, the helper asks for no accessibility event and reads nothing. Set, it still reads nothing until the viewer agreed to the consent that names the banner (ADR 0008). The PEAQ profile (`examples/peaq-ai-pont-de`) turns it on.
- `input_key_service.xml` declares `canRetrieveWindowContent` for every install, because a capability cannot be added at runtime. Without the key it is never used.
- Only the Live TV app (`live_tv_package`) is watched: the event filter names that one package, and only the two configured views are read. Nothing leaves the TV; the result is one entry in `recent_tv.json`.
- A station counts once 5 seconds passed without another channel change, so zapping through the list does not push out the stations really watched. It also counts when the viewer leaves Live TV within those 5 seconds: the TV stays tuned to it.
- The same station counts again once its banner was off screen for a minute, so a station the viewer comes back to moves to the front of the row.
- The helper takes at most one event per half second (`notificationTimeout`); a channel change sends several.
- When the key is taken out while the helper runs, it stops asking for events and drops a station still waiting.
- The banner's number and name are matched against the launcher's own channel list by a pure function (`LiveTvBanner.match`, tested): name and number, else the only station with that name, else nothing.
- The view ids belong to the vendor's app (PEAQ, MediaTek Live TV: `banner_simple_first_line,banner_simple_channel_name`). A firmware update can rename them; the row then stops learning from Live TV and nothing else breaks.

Open items:
- The helper's description in Android's accessibility settings (`input_key_service_description`) names the banner in every launcher language.
- The banner is read from the active window. A Live TV app that draws its banner in a separate overlay window would not be read; the PEAQ's does not.
- Not tried on the Philips TA5, whose Live TV app is a different one.
- A station is learned only while its banner is on screen: at a channel change, or when the viewer calls the banner up.
