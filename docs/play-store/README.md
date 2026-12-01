# Play Store listing

What the main store listing in the Play Console needs (step 6 of the one-time setup in [`docs/release-signing.md`](../release-signing.md#one-time-play-console-setup)). The texts are German, the listing's default language. Every claim comes from the repository's [`README.md`](../../README.md) and [`PRIVACY.md`](../../PRIVACY.md); change them together.

## Texts

**App name** (30 characters at most): `MHC TV-Home`

**Short description** (80 characters at most):

```text
Schneller, schlichter Startbildschirm für Android TV. Ohne Konto, ohne Werbung.
```

**Full description** (4000 characters at most):

```text
MHC TV-Home ersetzt den Startbildschirm deines Android-TV- oder Google-TV-Fernsehers durch einen ruhigen, dunklen Home-Bildschirm. Er ist dafür gebaut, auch auf Fernsehern mit 1 GB Arbeitsspeicher schnell zu bleiben.

Was du auf dem Home-Bildschirm siehst:
• Weiterschauen: Titel, die du in deinen Apps angefangen hast
• Merkliste: deine eigene Liste zum Später-Ansehen
• Empfehlungen: was deine Apps vorschlagen, ohne eigene Rangfolge des Launchers
• Zuletzt genutzte Apps
Die Reihenfolge der Zeilen legst du selbst fest.

Außerdem:
• Apps: alle installierten Apps in einem Raster mit 4 bis 7 Kacheln pro Zeile; Apps lassen sich ausblenden
• TV: Live-TV und die Eingänge des Fernsehers; Eingänge lassen sich ausblenden
• Schnelleinstellungen für die meistgenutzten Einstellungen des Fernsehers, über die Zahnrad-Taste der Fernbedienung
• Launcher-Einstellungen für Zeilen, Apps, Tasten der Fernbedienung, Aussehen, Berechtigungen, Sicherung und Zurücksetzen, ganz mit der Fernbedienung
• Tasten der Fernbedienung: Eingangs-, Zahnrad- und App-Tasten funktionieren weiter, auch ohne den ursprünglichen Launcher, über einen optionalen Bedienungshilfen-Dienst, den du selbst einschaltest
• Uhr-Bildschirmschoner, der wandert, damit sich nichts einbrennt
• Deutsch und Englisch

Datenschutz:
• Kein Konto, keine Werbung, keine Analyse, keine Hintergrunddienste
• Bilder und Bewertungen aus dem Internet sind freiwillig: Sie werden erst nach deiner Zustimmung geladen, nur für die Karte im Fokus, und Bewertungen nur mit deinem eigenen Schlüssel
• Nichts geht an den Entwickler; die App hat keinen eigenen Server

Der ursprüngliche Launcher deines Fernsehers bleibt installiert. Welcher Startbildschirm gilt, wählst du jederzeit in den Einstellungen.
```

## Graphics

All without transparency, as Play asks. The screenshots come from a Philips TA5 (Android 14), in German like the listing; they show pages of Launcher settings, so no other company's app, no station and no private data is in them.

| Field in the console | File | Size |
|---|---|---|
| App icon | [`app-icon-512.png`](app-icon-512.png) | 512 x 512 |
| Feature graphic | [`feature-graphic-1024x500.png`](feature-graphic-1024x500.png) | 1024 x 500 |
| Phone screenshots (at least 2) | [`android-tv-screenshot-settings-home.png`](android-tv-screenshot-settings-home.png), [`android-tv-screenshot-settings-permissions.png`](android-tv-screenshot-settings-permissions.png), [`android-tv-screenshot-settings-backup.png`](android-tv-screenshot-settings-backup.png) | 1920 x 1080 |
| Android TV banner | [`android-tv-banner.png`](android-tv-banner.png) | 1280 x 720 |
| Android TV screenshots (at least 1) | the same three screenshots | 1920 x 1080 |

The main listing asks for phone screenshots even for a TV-only app; a 16:9 picture of 1920 x 1080 meets the phone rules, so the TV screenshots serve both. The graphics are one family, drawn from plain shapes with the name in Noto Sans Bold. The Android TV banner (here at 1280 x 720, in the APK as `drawable-nodpi/banner.jpg` at 320 x 180) and the feature graphic show the name over a row of five muted tiles with the middle one in focus; the icon (here at 512 x 512, in the APK as `mipmap-xhdpi/ic_launcher.jpg` at 192 x 192) shows that focused tile alone.
