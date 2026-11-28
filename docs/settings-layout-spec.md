# Launcher-Einstellungen: measured layout of the TV's own Einstellungen

Measured on a Philips TA5 (1920 × 1080 px, 1 dp = 2 px) from full-size screenshots of its Settings, all ten
categories. The Launcher-Einstellungen copy these values. Positions are from the left edge or the top of the screen.

Note 2026-11-08: the owner moved the Launcher-Einstellungen from the TV's measured blue-grey to the launcher's warm
graphite. The colour table below now holds those values; the sizes, positions and motion are still the measured ones.

## Colours
The page is `ambient_page`, the right panel `tv_card_surface`; text takes the roles of `values/design_scale.xml`
(primary, secondary, muted, on focus), made opaque on the page or on the focus bar. The launcher names each of these
once, in `launcher/app/src/main/res/values/colors_settings.xml`; the settings layouts and drawables use the names,
never a hex value (`tests/test_settings_colours.py`).

| What | Value | Resource |
|---|---|---|
| Background | `#121110` | `@color/settings_background` |
| Right panel, hub state (starts at x = 562 dp) | `#1F1E1C` | `@color/settings_panel_hub` |
| Right panel, page state | `#1F1E1C` | `@color/settings_panel_page` |
| Focus bar | `#E8E6E2` | `@color/settings_focus_bar` |
| Row title, unfocused / focused | `#FFFFFF` / `#111111` | `@color/settings_row_title` / `@color/settings_row_title_focused` |
| Row subtitle, unfocused / focused | `#DCDCDB` / `#676665` | `@color/settings_row_subtitle` / `@color/settings_row_subtitle_focused` |
| Icon circle, unfocused / focused | `#2A2826` / `#D6D3CE` | `@color/settings_icon_circle` / `@color/settings_icon_circle_focused` |
| Picked-up row on the Reihenfolge page (amber, value `▲ ▼`) | `#E2B26A` | `@color/settings_row_picked` |
| Hub title, section label | `#FFFFFF`, `#A0A09F` | `@color/settings_title`, `@color/settings_hub_label` |

## On the launcher's design scale
The launcher rounds the measured sizes to its design scale (`values/design_scale.xml`, checked by `DesignScaleTest`):
text sizes to its steps, corner radii to its set, every other dp to a multiple of 4. So the column starts at 100 dp (not 101.5) and is 356 dp wide (not 357), the text origin is 128 dp (not 130), the
title is 34 sp (not 32), subtitles and summaries are 12 sp (not 13), the text sits 12 dp after the icon circle (not
13.5), and the focus bar fills the 64 dp row with 8 dp corners (not 63 dp with 10 dp). The focus movements in
`SettingsActivity` (the steps left and the 504 dp preview shift) keep their measured values. The sections below give
the sizes **as measured** on the TA5 (the reference the launcher was rounded from); where they differ from the
rounded values above, the launcher implements the rounded ones (the preview then reaches 128 to 632 dp).

## Column 1 (the list), as measured
- Title: origin x = 130 dp, cap top y = 71 dp, 32 sp (cap height 23 dp).
- Focus bar: x = 101.5 to 458 dp (357 dp wide), 63 dp high (64 dp pitch), corner radius 10 dp, soft shadow below.
- Row pitch: 64 dp, rows and bar share one centre line.
- Icon circle: unfocused 40 dp at x = 130 to 170 dp; focused 42 dp at x = 122.5 to 164.5 dp, i.e. 21 dp inside the bar.
- Text origin: unfocused x = 183 dp, focused x = 177.5 dp (13.5 dp right of the circle).
- Text right limit: bar right less the icon's inset in the bar: 458 - 21 = 437 dp.
- Title 16 sp, cap height 11 dp; subtitle 13 sp. With a subtitle: title baseline 4.75 dp above the row centre, subtitle
  baseline 16.75 dp below it. Without: the title is centred.

## Column 2 (preview and page), as measured
- Panel starts at x = 562 dp. The preview is the page itself, moved right by 504 dp (page text origin 130 dp,
  preview text origin 634 dp), at 60 % opacity: same sizes, same line positions, same wrapping.
- Page rows: unfocused text origin 130 dp, focused 122.5 dp; the bar is 101.5 to 458 dp as in column 1.
- Entry title 14 sp, summary 12 sp, 64 dp pitch, a second summary line adds 14 dp.
- Right margin: the widest content over all ten categories (a switch) ends at x = 930 dp, so 30 dp from the screen edge;
  in page coordinates 426 dp, i.e. 32 dp inside the bar.

## Animation (TA5, animator scale 0.6)
- Open: content moves 504 dp left, 99.5 % of the way in 400 ms, each frame closing about a fifth of what is left;
  the list steps 32 dp left and is gone in 50 ms.
- Back: the same in reverse; the list returns 32 dp from the left after 66 ms.
- No element changes size or wrapping between the preview and the page, so no text jumps.

## Column 1 scrolling (measured, 10 entries, 10 frames/s)

The focused bar keeps one anchor and the list scrolls beneath it:

- Anchor: bar top edge at y = 301 dp (bottom 363, centre ≈ 332 dp), bar height 62 to 63 dp, row pitch 64 dp.
- Entries 1, 2, 3 stand where the unscrolled list puts them (bar top 160, 224, 288 dp); the list cannot scroll further up.
- From entry 4 on the bar stays at 301 dp and the list moves by 64 dp per press.
- At the end the list stops: the last three entries stand at 314, 378 and 442 dp (last bar bottom edge ≈ 505 dp).
- Going up is the mirror image. A move takes 2 to 3 frames (about 250 ms): the bar and the list ease together.
