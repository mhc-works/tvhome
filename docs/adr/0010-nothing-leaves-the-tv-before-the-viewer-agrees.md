# Nothing leaves the TV before the viewer agrees

Online pictures (TVmaze, TMDB with a key) and Senderlogos (`raw.githubusercontent.com`) are on by default, Bewertungen (OMDb) with a key. Each sends the title of the card in focus or the name of the station in focus, and every host sees the TV's IP address. Google Play's "User Data" policy asks for an in-app notice and consent before personal or sensitive data leaves the device, and says nothing on whether a programme title or a station name counts. The owner chose the safe side: the home screen asks at first start and sends nothing before.

Decisions:
- The **Online-Zustimmung** (GLOSSARY.md, `OnlineConsent`) names per host what is sent, that nothing goes to the developer, and where the privacy policy is named. Its buttons are "Agree" and "Decline"; it has the shape of the key services' consent (`KeyConsent.ask`), Agree focused first.
- One pure decision gates every request: `OnlineConsent.maySend(agreed, switchOn)`. `Artwork` (backdrops and Senderlogos), `Scores` and `ImageCache` (card pictures, which have no switch of their own) check it before they open a connection. Card pictures already in the disk cache may still be shown; backdrops and Senderlogos are not shown until "Agree" (Decline stores their switches off) and while their switch is off.
- The answer is kept in Home's state (`home_state`), not in `config.xml`, a theme, `user_settings.json` or the settings backup. The profile provider writes only files in the app's external files folder, so a profile pushed over ADB cannot set it; a default, a theme or a profile can turn a switch on, never the consent.
- The switch defaults stay as they are; they act only after "Agree". Launcher settings show a switch as on only when it would send. "Decline" stores online pictures, Bewertungen and Senderlogos as off in the viewer's settings (`user_settings.json`, where Launcher settings writes them), so the screen and the stored state agree and a later "Agree" unlocks only the switch the viewer turned on since.
- It is asked at first start over Home with window focus, before the Zugriffshinweise, never in the background. Back answers nothing: it is asked again at the next start, not when Home is built again in the same process. "Decline" is kept across restarts and it does not come back by itself; turning on online pictures, Bewertungen or Senderlogos, or entering a TMDB or OMDb key, in Launcher settings shows it again. Only "Agree" unlocks. After "Agree" Home is built again, so what it held back is asked for.

Consequences:
- An install that updates from a version without the consent has no answer stored and is asked once, like a fresh install. Until then it shows only pictures already on disk.
- After "Decline", cards whose app links a picture on the internet show no picture unless it is cached.
- A new host or a new kind of request must be named in the consent's text and in the privacy policy before it ships.
